package com.jandroguard.core.apk;

import com.jandroguard.JandroGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Regression test for the {@code APK.getAppName()} resource-reference
 * resolution bug.
 *
 * <p>Manifest attributes like {@code <application android:label="@string/app_name">}
 * are stored in AXML as {@code TYPE_REFERENCE} entries holding a
 * resource id; resolving the id needs to walk the ARSC table and
 * pull the actual string from the main string pool, NOT the key
 * string pool.  An earlier version of {@code APK.getAppName} called
 * {@code ARSCResTableEntry.getValue()} (the key name, e.g.
 * {@code "app_name"}) instead of {@code getKeyData()} (the resolved
 * string, e.g. {@code "TestActivity"}).  This test pins the
 * post-fix behaviour.</p>
 */
class AppNameResolutionTest {

    private static final Path APK_PATH =
            Path.of("src/test/resources/data/APK/TestActivity.apk");

    @Test
    @DisplayName("getAppName resolves @string/app_name to the actual label")
    void getAppNameResolvesResourceReference() throws IOException {
        assumeTrue(Files.exists(APK_PATH),
                "TestActivity.apk fixture missing – skipping");

        JandroGuard jg = JandroGuard.fromAPK(APK_PATH);
        String label = jg.getAPK().getAppName();

        // After fix: a non-empty, fully-resolved label.
        assertNotNull(label, "getAppName() must not return null");
        assertNotEquals("", label,
                "getAppName() returned empty string – resource resolution failed");
        // The bug-state value: the key-string-pool entry name.  If we
        // ever see this again it means we've regressed back to
        // ARSCResTableEntry.getValue() instead of getKeyData().
        assertNotEquals("app_name", label,
                "getAppName() returned the key identifier – resolution path "
                        + "fell back to ARSCResTableEntry.getValue()");
        assertFalse(label.startsWith("@"),
                "getAppName() returned an unresolved reference: " + label);
    }
}
