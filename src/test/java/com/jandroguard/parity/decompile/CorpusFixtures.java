package com.jandroguard.parity.decompile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Shared scaffolding for the three corpus-walking decompile tests
 * ({@link DecompileCrashCorpusTest} – Tier 1, {@link DecompileBodyDensityCorpusTest}
 * – Tier 2.A, {@link DecompileLineParityCorpusTest} – Tier 2.B).
 *
 * <p>Centralises the corpus-directory resolution, the system-property
 * knob plumbing, and the {@code .apk} stream so all three tests stay
 * in lock-step on what "the corpus" means.  Per-test state (counters,
 * timeouts) lives in the test classes themselves.</p>
 *
 * <p>Knobs (system properties / env vars):</p>
 * <ul>
 *   <li>{@code -DcorpusApkDir=/path}   override the corpus location</li>
 *   <li>{@code CORPUS_APK_DIR=/path}   env-var fallback</li>
 *   <li>{@code -DcorpusApkLimit=N}     only run on the first N APKs (sorted)</li>
 * </ul>
 *
 * <p>Each individual test reads its own {@code -DcorpusApkTimeoutMin}
 * default since the right per-APK ceiling differs per Tier (crash gate
 * is fast, line-parity reads goldens and is slower).</p>
 */
final class CorpusFixtures {

    private CorpusFixtures() {}  // utility class

    /** Default corpus location relative to the JandroGuard project root. */
    private static final Path DEFAULT_CORPUS_DIR = Path.of("..", "TestAPK");

    /** Resolved corpus directory.  Constant per JVM run. */
    static final Path APK_DIR = resolveCorpusDir();

    /** Cap on how many APKs to walk; defaults to {@link Integer#MAX_VALUE}. */
    static final int APK_LIMIT = parseIntProperty("corpusApkLimit", Integer.MAX_VALUE);

    /**
     * Sorted stream of {@code .apk} paths under the corpus directory,
     * capped by {@link #APK_LIMIT}.  Empty if the directory does not
     * exist (caller is expected to {@code Assumptions.abort} or fall
     * through gracefully).
     */
    static Stream<Path> corpusApks() {
        if (!Files.isDirectory(APK_DIR)) return Stream.empty();
        try (Stream<Path> entries = Files.list(APK_DIR)) {
            List<Path> out = entries
                    .filter(p -> p.getFileName().toString()
                                  .toLowerCase(Locale.ROOT).endsWith(".apk"))
                    .sorted()
                    .limit(APK_LIMIT)
                    .collect(Collectors.toList());
            return out.stream();
        } catch (IOException e) {
            throw new AssertionError("Failed to enumerate corpus dir " + APK_DIR, e);
        }
    }

    /**
     * {@code -DcorpusApkDir=...} → {@code CORPUS_APK_DIR} env var →
     * {@link #DEFAULT_CORPUS_DIR}, in that priority order.
     */
    private static Path resolveCorpusDir() {
        String prop = System.getProperty("corpusApkDir");
        if (prop != null && !prop.isEmpty()) return Path.of(prop);
        String env = System.getenv("CORPUS_APK_DIR");
        if (env != null && !env.isEmpty()) return Path.of(env);
        return DEFAULT_CORPUS_DIR;
    }

    /**
     * {@code Integer.parseInt(System.getProperty(key))} with a fallback
     * that also catches malformed values.  Shared by the three corpus
     * tests so the knob plumbing stays uniform.
     */
    static int parseIntProperty(String key, int fallback) {
        String v = System.getProperty(key);
        if (v == null || v.isEmpty()) return fallback;
        try { return Integer.parseInt(v); }
        catch (NumberFormatException e) { return fallback; }
    }
}
