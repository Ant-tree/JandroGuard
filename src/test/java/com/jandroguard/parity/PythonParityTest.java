package com.jandroguard.parity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Parity test for the small in-tree fixture set under
 * {@code src/test/resources/data/APK/}.  These are the APKs / DEXes that
 * the rest of the JUnit suite already depends on, so this class always
 * runs as part of {@code ./gradlew test} and is the first place a
 * regression shows up.
 */
@DisplayName("Python AndroGuard parity")
class PythonParityTest extends AbstractParityTest {

    private static final Path APK_DIR =
            Path.of("src/test/resources/data/APK");

    @Override
    protected Path getApkDir() {
        return APK_DIR;
    }

    /**
     * Static feed for {@link org.junit.jupiter.params.provider.MethodSource}.
     * JUnit Jupiter resolves {@code @MethodSource("fixtures")} declared on
     * {@link AbstractParityTest} against the concrete subclass, so each
     * subclass exposes its own static method here.
     */
    static Stream<Fixture> fixtures() {
        return loadFixtures(Path.of("src/test/resources/parity"), "parity/");
    }

    @Test
    @DisplayName("Every input has matching parity ground truth")
    void everyInputHasGroundTruth() throws IOException {
        guardEveryInputHasGroundTruth(APK_DIR, fixtures(),
                "    python3 scripts/parity/generate_ground_truth.py");
    }
}
