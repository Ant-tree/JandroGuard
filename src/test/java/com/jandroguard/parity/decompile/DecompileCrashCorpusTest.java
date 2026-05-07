package com.jandroguard.parity.decompile;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tier-1 safety net.  Walks every APK in the TestAPK corpus, attempts
 * to decompile every internal class on the Java side, and reports two
 * kinds of failure that bench / golden tests don't surface:
 *
 * <ol>
 *   <li><b>Top-level Throwables</b> raised by {@link JandroGuard#decompileClass}
 *       (would mean the entire class output is garbage).</li>
 *   <li><b>Method-level WARN logs</b> the {@code DvClass.process} catch
 *       block silently swallows – every one of those is a method whose
 *       body did not get emitted in Java's output, even when Python's
 *       androguard decompiled it cleanly.</li>
 * </ol>
 *
 * <p>This is intentionally <strong>not a hard-fail gate</strong>.  The
 * dad pipeline still has known holes; this test prints a baseline so
 * progress is visible across runs.  Gate it on the build (= make any
 * new exception fail) only after the baseline is at zero.</p>
 *
 * <p>Excluded from the default {@code ./gradlew test} suite – run via
 * {@code ./gradlew testDecompileCrashCorpus}.  Tunable knobs:</p>
 * <ul>
 *   <li>{@code -DcorpusApkDir=/path}  override the corpus location
 *       (default: {@code ../TestAPK}).</li>
 *   <li>{@code -DcorpusApkLimit=N}    only run on the first N APKs in
 *       sorted order – useful for quick iteration after a fix.</li>
 *   <li>{@code -DcorpusApkTimeoutMin=N} per-APK timeout in minutes
 *       (default: 5).  An APK that takes longer is aborted; baseline
 *       still gets the partial counts up to that point.</li>
 * </ul>
 */
@DisplayName("Decompile crash baseline (TestAPK corpus)")
class DecompileCrashCorpusTest {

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

    /** Aggregated counters across all APKs (descending-sorted at the end). */
    private static final Map<String, Integer> EXCEPTION_COUNTS = new TreeMap<>();
    private static int totalApks = 0;
    private static int totalClasses = 0;
    private static int classCrashes = 0;
    private static int methodWarns = 0;
    private static int caseIndex = 0;

    /**
     * Keep the first {@value #SAMPLE_TRACE_LIMIT} class-level Throwables'
     * stack traces so the baseline output makes the actual recursion site
     * (or whichever frame keeps blowing) visible without flooding stdout.
     */
    private static final int SAMPLE_TRACE_LIMIT = 3;
    private static final java.util.List<String> SAMPLE_TRACES =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());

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

    /**
     * Streaming logback appender that increments per-exception counters
     * as WARN events arrive, instead of holding every {@link ILoggingEvent}
     * in a list (which on a buggy real-world APK with thousands of
     * method failures grew large enough to GC-thrash).
     */
    private static final class CountingAppender extends AppenderBase<ILoggingEvent> {
        private final Map<String, Integer> counts = new LinkedHashMap<>();
        int totalWarns = 0;

        @Override protected void append(ILoggingEvent ev) {
            if (ev.getMessage() == null
                    || !ev.getMessage().contains("Error decompiling method")) return;
            totalWarns++;
            String key;
            if (ev.getThrowableProxy() != null) {
                String fq = ev.getThrowableProxy().getClassName();
                int dot = fq.lastIndexOf('.');
                key = (dot > 0) ? fq.substring(dot + 1) : fq;
            } else {
                key = "UnknownException";
            }
            counts.merge(key, 1, Integer::sum);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("corpusApks")
    @DisplayName("Every internal class decompiles without throwing")
    @Timeout(value = 30, unit = TimeUnit.MINUTES)  // hard ceiling; per-APK enforced below
    void decompileEveryClass(Path apk) throws IOException {
        int caseNumber;
        synchronized (DecompileCrashCorpusTest.class) {
            caseNumber = ++caseIndex;
        }
        long perApkDeadline = System.currentTimeMillis()
                + (long) APK_TIMEOUT_MIN * 60_000L;

        Logger dvClassLog = (Logger) LoggerFactory.getLogger(
                "com.jandroguard.decompiler.dad.decompile.DvClass");
        CountingAppender capture = new CountingAppender();
        capture.start();
        dvClassLog.addAppender(capture);

        int classes = 0;
        int crashes = 0;
        Map<String, Integer> localCounts = new LinkedHashMap<>();
        boolean timedOut = false;

        try {
            JandroGuard jg = JandroGuard.fromAPK(apk);
            for (ClassAnalysis ca : jg.getClasses()) {
                if (ca.isExternal()) continue;
                if (System.currentTimeMillis() > perApkDeadline) {
                    timedOut = true;
                    break;
                }
                classes++;
                try {
                    jg.decompileClass(ca);
                } catch (Throwable t) {
                    crashes++;
                    record(localCounts, t.getClass().getSimpleName());
                    if (SAMPLE_TRACES.size() < SAMPLE_TRACE_LIMIT) {
                        java.io.StringWriter sw = new java.io.StringWriter();
                        t.printStackTrace(new java.io.PrintWriter(sw));
                        // The frames closest to the bug live near the top; keep
                        // the first ~25 lines so deeply recursive traces don't
                        // explode stdout.
                        String[] lines = sw.toString().split("\\R");
                        StringBuilder sb = new StringBuilder();
                        sb.append("[crash-sample] ").append(apk.getFileName())
                          .append(" :: ").append(ca.getName()).append('\n');
                        for (int i = 0; i < Math.min(lines.length, 25); i++) {
                            sb.append("  ").append(lines[i]).append('\n');
                        }
                        if (lines.length > 25) sb.append("  ... ")
                                .append(lines.length - 25).append(" more frames\n");
                        SAMPLE_TRACES.add(sb.toString());
                    }
                }
            }
        } finally {
            dvClassLog.detachAppender(capture);
            capture.stop();
        }

        int warnsHere = capture.totalWarns;
        for (Map.Entry<String, Integer> e : capture.counts.entrySet()) {
            localCounts.merge(e.getKey(), e.getValue(), Integer::sum);
        }

        synchronized (DecompileCrashCorpusTest.class) {
            totalApks++;
            totalClasses += classes;
            classCrashes += crashes;
            methodWarns  += warnsHere;
            for (Map.Entry<String, Integer> e : localCounts.entrySet()) {
                EXCEPTION_COUNTS.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }

        System.out.printf(
                "[crash %3d] %-50s  classes=%-6d  class-crashes=%-3d  method-warns=%-5d  exns=%s%s%n",
                caseNumber, apk.getFileName(), classes, crashes, warnsHere, localCounts,
                timedOut ? "  [TIMED-OUT]" : "");
    }

    private static void record(Map<String, Integer> m, String key) {
        m.merge(key, 1, Integer::sum);
    }

    @AfterAll
    static void summary() {
        if (totalApks == 0) {
            System.out.println("[crash] no APKs found under " + APK_DIR
                    + " – set -DcorpusApkDir=/path or CORPUS_APK_DIR env var.");
            return;
        }
        System.out.printf("%n[crash] BASELINE — %d APK(s), %d class(es)%n",
                totalApks, totalClasses);
        System.out.printf("[crash]   class-level top-level crashes : %d%n", classCrashes);
        System.out.printf("[crash]   method-level swallowed WARNs  : %d%n", methodWarns);
        System.out.printf("[crash]   total failed methods          : %d%n",
                classCrashes + methodWarns);

        if (!EXCEPTION_COUNTS.isEmpty()) {
            System.out.println("[crash] exception breakdown (descending):");
            EXCEPTION_COUNTS.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .forEach(e -> System.out.printf("  %-40s %d%n", e.getKey(), e.getValue()));
        }
        if (!SAMPLE_TRACES.isEmpty()) {
            System.out.printf("%n[crash] sample traces (first %d class-level crashes):%n",
                    SAMPLE_TRACES.size());
            for (String trace : SAMPLE_TRACES) {
                System.out.println(trace);
            }
        }
        System.out.println("[crash] (baseline – aim is for these numbers to trend downwards.)");
    }
}
