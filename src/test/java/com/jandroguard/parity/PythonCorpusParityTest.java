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
        return loadFixtures(JSON_DIR, JSON_RESOURCE_PREFIX);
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
