package com.jandroguard.core.config;

import com.jandroguard.core.resources.PermissionLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Global configuration for JandroGuard.
 * Converted from androguard/core/androconf.py.
 *
 * Color/print-related configuration is omitted as this is a library JAR.
 */
public final class AndroConf {
    private static final Logger logger = LoggerFactory.getLogger(AndroConf.class);

    public static final String VERSION = "0.1.0";

    /** Default API level for permission lookups */
    private static int defaultApiLevel = 16;

    private AndroConf() {}

    public static int getDefaultApiLevel() {
        return defaultApiLevel;
    }

    public static void setDefaultApiLevel(int level) {
        defaultApiLevel = level;
    }

    /**
     * Detect the type of an Android file from its raw bytes.
     *
     * @param raw the file content bytes
     * @return "APK", "DEX", "DEY", "AXML", "ARSC", or null
     */
    public static String detectAndroidType(byte[] raw) {
        if (raw == null || raw.length < 4) {
            return null;
        }

        // APK: ZIP with AndroidManifest.xml
        if (raw[0] == 'P' && raw[1] == 'K') {
            String content = new String(raw, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (content.contains("AndroidManifest.xml")) {
                return "APK";
            }
        }

        // DEX
        if (raw[0] == 'd' && raw[1] == 'e' && raw[2] == 'x') {
            return "DEX";
        }

        // ODEX (dey)
        if (raw[0] == 'd' && raw[1] == 'e' && raw[2] == 'y') {
            return "DEY";
        }

        // AXML
        if ((raw[0] == 0x03 || raw[0] == 0x00) && raw[1] == 0x00
                && raw[2] == 0x08 && raw[3] == 0x00) {
            return "AXML";
        }

        // ARSC
        if (raw[0] == 0x02 && raw[1] == 0x00
                && raw[2] == 0x0C && raw[3] == 0x00) {
            return "ARSC";
        }

        return null;
    }

    /**
     * Check if a string contains non-ASCII characters.
     */
    public static boolean isAsciiProblem(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 127) {
                return true;
            }
        }
        return false;
    }

    /**
     * Load an API-specific resource by name.
     *
     * @param resourceName "aosp_permissions" or "api_permission_mappings"
     * @param apiLevel     API level (uses default if null)
     * @return the loaded resource map
     */
    @SuppressWarnings("unchecked")
    public static Map<String, ?> loadApiSpecificResource(String resourceName, Integer apiLevel) {
        if (apiLevel == null) {
            apiLevel = defaultApiLevel;
        }

        Map<String, ?> result;
        switch (resourceName) {
            case "aosp_permissions":
                result = PermissionLoader.loadPermissions(apiLevel);
                break;
            case "api_permission_mappings":
                result = PermissionLoader.loadPermissionMappings(apiLevel);
                break;
            default:
                throw new InvalidResourceException(
                        "Invalid Resource '" + resourceName + "', not in [aosp_permissions, api_permission_mappings]");
        }

        if (result.isEmpty()) {
            logger.warn("API mapping for API level {} was not found! Returning default (API level {})",
                    apiLevel, defaultApiLevel);
            Map<String, ?> fallback;
            switch (resourceName) {
                case "aosp_permissions":
                    fallback = PermissionLoader.loadPermissions(defaultApiLevel);
                    break;
                case "api_permission_mappings":
                    fallback = PermissionLoader.loadPermissionMappings(defaultApiLevel);
                    break;
                default:
                    fallback = result;
                    break;
            }
            return fallback;
        }

        return result;
    }
}
