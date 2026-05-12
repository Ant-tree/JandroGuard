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
     * Fixture source for the per-subclass {@code everyInputHasGroundTruth}
     * {@code @Test} <em>and</em> the abstract {@code @TestFactory} (via
     * {@link #provideFixtures()}).  Kept as a {@code static} so the
     * {@code @Test} can call it without instantiating, and the override
     * below trivially delegates so the {@code @TestFactory} can resolve it
     * through {@link AbstractParityTest#provideFixtures()}.
     */
    static Stream<Fixture> fixtures() {
        return loadFixtures(Path.of("src/test/resources/parity"), "parity/");
    }

    @Override
    protected Stream<Fixture> provideFixtures() {
        return fixtures();
    }

    @Test
    @DisplayName("Every input has matching parity ground truth")
    void everyInputHasGroundTruth() throws IOException {
        guardEveryInputHasGroundTruth(APK_DIR, fixtures(),
                "    python3 scripts/parity/generate_ground_truth.py");
    }
}
