package com.jandroguard.parity.decompile;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tier-2.B baseline.  For every APK in the TestAPK corpus, walks the
 * pre-generated androguard goldens and computes a line-level match
 * ratio against {@link JandroGuard#decompileClass}.  Where Tier 2.A
 * answered "did dad/ emit anything?" using only the Java side, this
 * one answers "is what it emitted byte-similar to androguard?" by
 * doing the same multiset line-overlap diff
 * {@code DecompileGoldenParityTest} already uses on small fixtures –
 * just scaled to the whole corpus.
 *
 * <p>The golden files are too large to commit (≈ multi-GB across the
 * corpus) so they are generated on demand into
 * {@code .parity-corpus-goldens/} (top-level, gitignored, survives
 * {@code ./gradlew clean}).  Run the generator once per androguard
 * upgrade or corpus change:</p>
 *
 * <pre>{@code
 * ./gradlew regenerateCorpusGoldens     # ~30 min, one-off
 * ./gradlew testDecompileLineParity     # ~10-15 min, every dad/ change
 * }</pre>
 *
 * <p>Reported metrics (in {@code @AfterAll}):</p>
 * <ul>
 *   <li><b>matched / expected</b> – global ratio of golden lines that
 *       JandroGuard's output also contains (multiset overlap).  This
 *       is the headline parity-percentage for #35.</li>
 *   <li><b>classes at 100% match</b> – count of classes where every
 *       golden line was reproduced.  Trends up as port progresses.</li>
 *   <li><b>classes &lt; 50% match</b> – worst-offender count; useful
 *       for narrowing down regressions.</li>
 *   <li><b>goldens with no JG class</b> – sanity counter; non-zero
 *       means our class enumeration disagrees with androguard's, which
 *       is itself a parity issue worth flagging.</li>
 * </ul>
 *
 * <p>Excluded from the default {@code ./gradlew test} – run via
 * {@code ./gradlew testDecompileLineParity}.  Knobs:</p>
 * <ul>
 *   <li>{@code -DcorpusApkDir=/path}     override corpus location
 *       (default: {@code ../TestAPK}).</li>
 *   <li>{@code -DcorpusGoldenDir=/path}  override golden location
 *       (default: {@code .parity-corpus-goldens}).</li>
 *   <li>{@code -DcorpusApkLimit=N}       only run on the first N APKs
 *       in sorted order – useful for quick iteration.</li>
 *   <li>{@code -DcorpusApkTimeoutMin=N}  per-APK timeout in minutes
 *       (default: 15).</li>
 * </ul>
 */
@DisplayName("Decompile line-parity baseline (TestAPK corpus)")
class DecompileLineParityCorpusTest {

    private static final Path APK_DIR = resolveCorpusDir();
    private static final Path GOLDEN_DIR = resolveGoldenDir();
    private static final int APK_LIMIT = parseIntProperty("corpusApkLimit", Integer.MAX_VALUE);
    private static final int APK_TIMEOUT_MIN = parseIntProperty("corpusApkTimeoutMin", 15);

    private static Path resolveCorpusDir() {
        String prop = System.getProperty("corpusApkDir");
        if (prop != null && !prop.isEmpty()) return Path.of(prop);
        String env = System.getenv("CORPUS_APK_DIR");
        if (env != null && !env.isEmpty()) return Path.of(env);
        return Path.of("../TestAPK");
    }

    private static Path resolveGoldenDir() {
        String prop = System.getProperty("corpusGoldenDir");
        if (prop != null && !prop.isEmpty()) return Path.of(prop);
        return Path.of(".parity-corpus-goldens");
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
    private static int classesAt100 = 0;
    private static int classesBelow50 = 0;
    private static int classesNotFound = 0;
    private static long totalExpectedLines = 0;
    private static long totalMatchedLines = 0;
    private static int caseIndex = 0;

    // ----- Fixture stream -----------------------------------------------------

    static Stream<Path> corpusApks() {
        if (!Files.isDirectory(APK_DIR)) return Stream.empty();
        try (Stream<Path> entries = Files.list(APK_DIR)) {
            List<Path> out = entries
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".apk"))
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
    @DisplayName("Per-class line match against androguard golden")
    @Timeout(value = 60, unit = TimeUnit.MINUTES)
    void measure(Path apk) throws IOException {
        int caseNumber;
        synchronized (DecompileLineParityCorpusTest.class) {
            caseNumber = ++caseIndex;
        }

        String stem = stripExt(apk.getFileName().toString());
        Path apkGoldenDir = GOLDEN_DIR.resolve(stem);
        if (!Files.isDirectory(apkGoldenDir)) {
            // Don't fail the build – the test is opt-in, and the user
            // running it for the first time should be told what to run
            // rather than handed a stack trace.
            Assumptions.abort(String.format(Locale.ROOT,
                    "[line-parity] goldens missing for %s (expected at %s).%n"
                            + "Generate once via:%n"
                            + "    ./gradlew regenerateCorpusGoldens%n"
                            + "or directly:%n"
                            + "    python3 scripts/parity/generate_decompile_goldens.py "
                            + "--inputs %s --outputs %s",
                    stem, apkGoldenDir, APK_DIR, GOLDEN_DIR));
            return;
        }

        long perApkDeadline = System.currentTimeMillis()
                + (long) APK_TIMEOUT_MIN * 60_000L;

        // Single JandroGuard live at a time – mirrors the corpus crash /
        // body-density tests so 4 GB heap is sufficient regardless of
        // corpus size.  The decompileClass cache inside dad/ is per
        // invocation; nothing leaks between APKs.
        JandroGuard jg = JandroGuard.fromAPK(apk);

        // Index internal classes by their DEX descriptor so the golden's
        // path-derived descriptor (see pathToDescriptor below) maps
        // straight to its ClassAnalysis – no simple-name collisions.
        Map<String, ClassAnalysis> byDescriptor = new HashMap<>();
        for (ClassAnalysis ca : jg.getClasses()) {
            if (ca.isExternal()) continue;
            byDescriptor.put(ca.getName(), ca);
        }

        int classesCompared = 0;
        int at100 = 0;
        int below50 = 0;
        int notFound = 0;
        long expected = 0;
        long matched = 0;
        boolean timedOut = false;

        try (Stream<Path> walk = Files.walk(apkGoldenDir)) {
            List<Path> javas = walk
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .collect(Collectors.toList());

            for (Path golden : javas) {
                if (System.currentTimeMillis() > perApkDeadline) {
                    timedOut = true;
                    break;
                }

                String descriptor = pathToDescriptor(apkGoldenDir.relativize(golden));
                ClassAnalysis ca = byDescriptor.get(descriptor);
                if (ca == null) {
                    notFound++;
                    continue;
                }

                String exp;
                try {
                    exp = Files.readString(golden, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    // Skip unreadable golden but don't crash the suite.
                    continue;
                }

                String act;
                try {
                    act = jg.decompileClass(ca);
                } catch (Throwable t) {
                    // dad/ catches its own throws and returns
                    // "// Decompilation failed: ..." – anything that
                    // escapes is StackOverflowError-class.  Treat as
                    // empty for line-diff purposes.
                    act = "";
                }

                DiffStats st = lineDiff(exp, act);
                classesCompared++;
                expected += st.expectedLines;
                matched += st.matchedLines;
                if (st.expectedLines > 0 && st.matchedLines == st.expectedLines) {
                    at100++;
                } else if (st.expectedLines > 0
                        && 2L * st.matchedLines < st.expectedLines) {
                    below50++;
                }
            }
        }

        synchronized (DecompileLineParityCorpusTest.class) {
            totalApks++;
            totalClasses += classesCompared;
            classesAt100 += at100;
            classesBelow50 += below50;
            classesNotFound += notFound;
            totalExpectedLines += expected;
            totalMatchedLines += matched;
        }

        long denom = Math.max(1, expected);
        double pct = 100.0 * matched / denom;
        System.out.printf(Locale.ROOT,
                "[line-parity %3d] %-50s  classes=%-6d  matched/expected=%d/%d (%.2f%%)  "
                        + "100%%=%-5d  <50%%=%-5d  noClass=%-3d%s%n",
                caseNumber, apk.getFileName(), classesCompared, matched, expected, pct,
                at100, below50, notFound,
                timedOut ? "  [TIMED-OUT]" : "");
    }

    // ----- Helpers ------------------------------------------------------------

    private static String stripExt(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? filename : filename.substring(0, dot);
    }

    /**
     * Reconstruct the DEX descriptor from a golden's relative path under
     * its APK directory.  {@code "Foo.java"} → {@code "LFoo;"};
     * {@code "com/foo/Bar.java"} → {@code "Lcom/foo/Bar;"}.  Tolerates
     * Windows path separators just in case.
     */
    private static String pathToDescriptor(Path rel) {
        String s = rel.toString().replace('\\', '/');
        if (s.endsWith(".java")) s = s.substring(0, s.length() - ".java".length());
        return "L" + s + ";";
    }

    /** Line-overlap stats between an expected and an actual source. */
    static final class DiffStats {
        int expectedLines;
        int matchedLines;
    }

    /**
     * Order-insensitive line-overlap metric (multi-set).  Same primitive
     * {@link com.jandroguard.parity.decompile.DecompileGoldenParityTest}
     * uses on small fixtures: cheap to compute, robust against trivial
     * re-ordering, and sensitive enough to catch real regressions.
     */
    private static DiffStats lineDiff(String expected, String actual) {
        DiffStats s = new DiffStats();
        Map<String, Integer> bag = new HashMap<>();
        for (String line : actual.split("\\R", -1)) {
            bag.merge(line, 1, Integer::sum);
        }
        for (String line : expected.split("\\R", -1)) {
            s.expectedLines++;
            Integer cnt = bag.get(line);
            if (cnt != null && cnt > 0) {
                s.matchedLines++;
                bag.put(line, cnt - 1);
            }
        }
        return s;
    }

    // ----- Baseline summary ---------------------------------------------------

    @AfterAll
    static void summary() {
        if (totalApks == 0) {
            System.out.println("[line-parity] no APKs found under " + APK_DIR
                    + " – set -DcorpusApkDir=/path or CORPUS_APK_DIR env var.");
            return;
        }

        long denom = Math.max(1, totalExpectedLines);
        double pct = 100.0 * totalMatchedLines / denom;

        System.out.printf(Locale.ROOT,
                "%n[line-parity] BASELINE — %d APK(s), %d class(es) compared%n",
                totalApks, totalClasses);
        System.out.printf(Locale.ROOT,
                "[line-parity]   total expected lines      : %d%n", totalExpectedLines);
        System.out.printf(Locale.ROOT,
                "[line-parity]   total matched lines       : %d (%.2f%%)%n",
                totalMatchedLines, pct);
        System.out.printf(Locale.ROOT,
                "[line-parity]   classes at 100%% match     : %d", classesAt100);
        if (totalClasses > 0) {
            System.out.printf(Locale.ROOT, "  (%.2f%% of compared)",
                    100.0 * classesAt100 / totalClasses);
        }
        System.out.println();
        System.out.printf(Locale.ROOT,
                "[line-parity]   classes < 50%% match       : %d%n", classesBelow50);
        if (classesNotFound > 0) {
            System.out.printf(Locale.ROOT,
                    "[line-parity]   goldens with no JG class  : %d  "
                            + "(class-enumeration parity issue – worth investigating)%n",
                    classesNotFound);
        }
        System.out.println("[line-parity] (baseline – aim for matched/expected and "
                + "100%-class-count to trend up.)");
    }
}
