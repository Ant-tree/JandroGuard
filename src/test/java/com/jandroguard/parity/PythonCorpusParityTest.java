package com.jandroguard.parity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Parity test for the large external "TestAPK" corpus.  This suite is
 * <em>not</em> wired into the default {@code test} task – it lives behind
 * its own Gradle task ({@code testParityCorpus}) because it walks every
 * APK on disk, often hundreds of megabytes each, and a single run can
 * take significantly longer than the standard fixture suite.
 *
 * <p>Both the corpus directory and the ground-truth root can be overridden
 * with system properties:</p>
 *
 * <ul>
 *   <li>{@code -DparityCorpusApkDir=...} – directory holding the APKs</li>
 *   <li>{@code -DparityCorpusJsonDir=...} – directory holding the JSONs</li>
 * </ul>
 *
 * <p>Defaults assume the workspace layout the user picked:
 * {@code ../TestAPK} for APKs and
 * {@code src/test/resources/parity-corpus} for the JSON ground truth.</p>
 */
@DisplayName("Python AndroGuard parity (TestAPK corpus)")
class PythonCorpusParityTest extends AbstractParityTest {

    private static final Path APK_DIR = resolvePath(
            "parityCorpusApkDir", Path.of("..", "TestAPK"));
    private static final Path JSON_DIR = resolvePath(
            "parityCorpusJsonDir", Path.of("src/test/resources/parity-corpus"));
    private static final String JSON_RESOURCE_PREFIX = "parity-corpus/";

    /**
     * Optional fixture-count cap.  Sorts the parity JSONs and keeps only
     * the first {@code N}.  Matches the same-named knob the decompile
     * corpus tests advertise (see {@link
     * com.jandroguard.parity.decompile.CorpusFixtures#APK_LIMIT}); the
     * primary use case is "quickly verify a refactor on the first two
     * fixtures without paying for the full corpus run".  Defaults to
     * {@link Integer#MAX_VALUE} (no cap).
     */
    private static final int APK_LIMIT = parseLimit("parityCorpusApkLimit");

    private static int parseLimit(String prop) {
        String v = System.getProperty(prop);
        if (v == null || v.isEmpty()) return Integer.MAX_VALUE;
        try { return Integer.parseInt(v); }
        catch (NumberFormatException e) { return Integer.MAX_VALUE; }
    }

    private static Path resolvePath(String prop, Path fallback) {
        String v = System.getProperty(prop);
        if (v == null || v.isEmpty()) return fallback;
        return Path.of(v);
    }

    @Override
    protected Path getApkDir() {
        return APK_DIR;
    }

    static Stream<Fixture> fixtures() {
        Stream<Fixture> all = loadFixtures(JSON_DIR, JSON_RESOURCE_PREFIX);
        return APK_LIMIT == Integer.MAX_VALUE ? all : all.limit(APK_LIMIT);
    }

    @Override
    protected Stream<Fixture> provideFixtures() {
        return fixtures();
    }

    @Test
    @DisplayName("Every TestAPK input has matching parity ground truth")
    void everyInputHasGroundTruth() throws IOException {
        guardEveryInputHasGroundTruth(APK_DIR, fixtures(),
                "    python3 scripts/parity/generate_ground_truth.py \\\n"
                        + "        --inputs " + APK_DIR + " \\\n"
                        + "        --outputs " + JSON_DIR);
    }
}
