package com.jandroguard.parity.decompile;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.dex.EncodedMethod;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tier-2 silent-failure baseline.  Walks every APK in the TestAPK
 * corpus, calls {@link JandroGuard#decompileMethod} on every concrete
 * (i.e. non-native, non-abstract) internal method, and reports the
 * <em>body density</em> distribution of the produced source text.
 *
 * <p>Tier-1's crash corpus catches the loud failures – Throwables and
 * swallowed-WARN logs.  This test catches the quiet ones: methods
 * where decompile returned without throwing but produced nothing
 * meaningful (empty body, signature-only output).  Together the two
 * tiers cover the "did dad/ actually emit something useful?" question
 * across the whole corpus.</p>
 *
 * <p>Reported metrics:</p>
 * <ul>
 *   <li><b>empty output</b>: decompileMethod returned 0 non-blank lines
 *       (silent failure surface – aim for 0).</li>
 *   <li><b>trivial output</b>: 1–3 non-blank lines (signature + braces
 *       only, no real body emitted).</li>
 *   <li><b>distribution</b>: median / p90 / p99 / max body line count
 *       across all concrete methods – falling median or p90 over time
 *       means the writer is dropping content silently.</li>
 *   <li><b>average lines per concrete method</b>: scalar trend gauge.</li>
 * </ul>
 *
 * <p>This is intentionally <strong>not a hard-fail gate</strong>.  The
 * test always succeeds (no asserts on the numbers); the run output is
 * the baseline you eyeball after a dad/ change.  Promote to a hard
 * gate by committing a baseline JSON and asserting against it once
 * the numbers stabilise.</p>
 *
 * <p>Excluded from the default {@code ./gradlew test} suite – run via
 * {@code ./gradlew testDecompileBodyDensity}.  Knobs:</p>
 * <ul>
 *   <li>{@code -DcorpusApkDir=/path} override the corpus location
 *       (default: {@code ../TestAPK}).</li>
 *   <li>{@code -DcorpusApkLimit=N} only run on the first N APKs in
 *       sorted order – useful for quick iteration after a fix.</li>
 *   <li>{@code -DcorpusApkTimeoutMin=N} per-APK timeout in minutes
 *       (default: 5).  An APK that takes longer is aborted and the
 *       baseline still gets the partial counts up to that point.</li>
 * </ul>
 */
@DisplayName("Decompile body-density baseline (TestAPK corpus)")
class DecompileBodyDensityCorpusTest {

    private static final Path APK_DIR = resolveCorpusDir();
    private static final int APK_LIMIT = parseIntProperty("corpusApkLimit", Integer.MAX_VALUE);
    private static final int APK_TIMEOUT_MIN = parseIntProperty("corpusApkTimeoutMin", 5);

    private static Path resolveCorpusDir() {
        String prop = System.getProperty("corpusApkDir");
        if (prop != null && !prop.isEmpty()) return Path.of(prop);
        String env = System.getenv("CORPUS_APK_DIR");
        if (env != null && !env.isEmpty()) return Path.of(env);
        return Path.of("../TestAPK");
    }

    private static int parseIntProperty(String key, int fallback) {
        String v = System.getProperty(key);
        if (v == null || v.isEmpty()) return fallback;
        try { return Integer.parseInt(v); }
        catch (NumberFormatException e) { return fallback; }
    }

    // ----- Aggregates ---------------------------------------------------------

    private static int totalApks = 0;
    private static int totalClasses = 0;
    private static long totalConcreteMethods = 0;
    private static long totalEmptyOutput = 0;     // 0 non-blank lines
    private static long totalTrivialOutput = 0;   // 1–3 non-blank lines
    private static long totalDecompileThrows = 0; // dad pipeline threw past JG's catch
    private static long totalLinesEmitted = 0;

    /** Per-method body line count, kept across all APKs for percentile maths. */
    private static final List<Integer> ALL_BODY_LINE_COUNTS =
            Collections.synchronizedList(new ArrayList<>(1 << 20));

    private static int caseIndex = 0;

    // ----- Fixture stream -----------------------------------------------------

    static Stream<Path> corpusApks() {
        if (!Files.isDirectory(APK_DIR)) return Stream.empty();
        try (Stream<Path> entries = Files.list(APK_DIR)) {
            List<Path> out = entries
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".apk"))
                    .sorted()
                    .limit(APK_LIMIT)
                    .collect(Collectors.toList());
            return out.stream();
        } catch (IOException e) {
            throw new AssertionError("Failed to enumerate corpus dir " + APK_DIR, e);
        }
    }

    // ----- Per-APK measurement ------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("corpusApks")
    @DisplayName("Per-method body density")
    @Timeout(value = 30, unit = TimeUnit.MINUTES)  // hard ceiling; per-APK enforced below
    void measure(Path apk) throws IOException {
        int caseNumber;
        synchronized (DecompileBodyDensityCorpusTest.class) {
            caseNumber = ++caseIndex;
        }

        long perApkDeadline = System.currentTimeMillis()
                + (long) APK_TIMEOUT_MIN * 60_000L;

        int classes = 0;
        long concrete = 0;
        long emptyOut = 0;
        long trivialOut = 0;
        long throws_ = 0;
        long linesEmitted = 0;
        List<Integer> apkBodyLines = new ArrayList<>();
        boolean timedOut = false;

        // No JG cache across APKs – the JandroGuard goes out of scope
        // when the method returns and the next parameterised invocation
        // starts a fresh one.  Mirrors DecompileCrashCorpusTest so the
        // 4 GB heap stays sufficient regardless of corpus size.
        JandroGuard jg = JandroGuard.fromAPK(apk);
        outer:
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            classes++;
            for (MethodAnalysis ma : ca.getMethods()) {
                if (ma.isExternal()) continue;
                EncodedMethod em = ma.getMethod();
                if (em == null || em.getCode() == null) continue;  // native / abstract
                if (System.currentTimeMillis() > perApkDeadline) {
                    timedOut = true;
                    break outer;
                }
                concrete++;
                String src;
                try {
                    src = jg.decompileMethod(ma);
                } catch (Throwable t) {
                    // decompileMethod itself catches and returns
                    // "// Decompilation failed: ..." in normal flow;
                    // anything that escapes here is something dad/
                    // does not catch (e.g. StackOverflowError).
                    throws_++;
                    src = "";
                }
                int lc = countNonBlankLines(src);
                if (lc == 0) emptyOut++;
                else if (lc <= 3) trivialOut++;
                linesEmitted += lc;
                apkBodyLines.add(lc);
            }
        }

        synchronized (DecompileBodyDensityCorpusTest.class) {
            totalApks++;
            totalClasses += classes;
            totalConcreteMethods += concrete;
            totalEmptyOutput += emptyOut;
            totalTrivialOutput += trivialOut;
            totalDecompileThrows += throws_;
            totalLinesEmitted += linesEmitted;
            ALL_BODY_LINE_COUNTS.addAll(apkBodyLines);
        }

        long denom = Math.max(1, concrete);
        System.out.printf(
                "[body %3d] %-50s  classes=%-6d  methods=%-7d  empty=%-6d (%.2f%%)  trivial=%-6d (%.2f%%)  avgLines=%5.1f%s%s%n",
                caseNumber, apk.getFileName(), classes, concrete,
                emptyOut, 100.0 * emptyOut / denom,
                trivialOut, 100.0 * trivialOut / denom,
                (double) linesEmitted / denom,
                throws_ > 0 ? "  throws=" + throws_ : "",
                timedOut ? "  [TIMED-OUT]" : "");
    }

    // ----- Helpers ------------------------------------------------------------

    /**
     * Count lines that contain at least one non-whitespace character.
     * Trailing-empty included so we do not depend on the writer's exact
     * trailing-newline convention.
     */
    private static int countNonBlankLines(String s) {
        if (s == null || s.isEmpty()) return 0;
        int n = 0;
        for (String line : s.split("\\R", -1)) {
            for (int i = 0; i < line.length(); i++) {
                if (!Character.isWhitespace(line.charAt(i))) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    /** Index of the value at fractional position {@code num/den} (clamped). */
    private static int percentileIndex(int len, long num, long den) {
        if (len <= 0) return 0;
        long idx = (long) (len - 1) * num / den;
        if (idx < 0) idx = 0;
        if (idx > len - 1) idx = len - 1;
        return (int) idx;
    }

    // ----- Baseline summary ---------------------------------------------------

    @AfterAll
    static void summary() {
        if (totalApks == 0) {
            System.out.println("[body] no APKs found under " + APK_DIR
                    + " – set -DcorpusApkDir=/path or CORPUS_APK_DIR env var.");
            return;
        }

        long denom = Math.max(1, totalConcreteMethods);
        double emptyPct = 100.0 * totalEmptyOutput / denom;
        double trivialPct = 100.0 * totalTrivialOutput / denom;

        int[] arr;
        synchronized (ALL_BODY_LINE_COUNTS) {
            arr = ALL_BODY_LINE_COUNTS.stream().mapToInt(Integer::intValue).toArray();
        }
        Arrays.sort(arr);
        int median = arr.length == 0 ? 0 : arr[percentileIndex(arr.length, 1, 2)];
        int p90    = arr.length == 0 ? 0 : arr[percentileIndex(arr.length, 9, 10)];
        int p99    = arr.length == 0 ? 0 : arr[percentileIndex(arr.length, 99, 100)];
        int max    = arr.length == 0 ? 0 : arr[arr.length - 1];

        System.out.printf(
                "%n[body] BASELINE — %d APK(s), %d internal class(es), %d concrete method(s)%n",
                totalApks, totalClasses, totalConcreteMethods);
        System.out.printf("[body]   methods with empty output      : %d (%.2f%%)%n",
                totalEmptyOutput, emptyPct);
        System.out.printf("[body]   methods with trivial output    : %d (%.2f%%)  (1-3 non-blank lines)%n",
                totalTrivialOutput, trivialPct);
        if (totalDecompileThrows > 0) {
            System.out.printf("[body]   uncaught decompile throws      : %d  (Tier-1 territory; investigate)%n",
                    totalDecompileThrows);
        }
        System.out.printf("[body]   total non-blank lines emitted  : %d%n", totalLinesEmitted);
        System.out.printf("[body]   avg lines per concrete method  : %.2f%n",
                (double) totalLinesEmitted / denom);
        System.out.printf("[body]   body line count median/p90/p99/max : %d / %d / %d / %d%n",
                median, p90, p99, max);
        System.out.println("[body] (baseline – aim for empty/trivial ratios to trend down "
                + "and median/avg to trend up.)");
    }
}
