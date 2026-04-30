package com.jandroguard.core.apk;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single source of truth for the python-side ↔ java-side accessor
 * mapping on the {@link APK} class.
 *
 * <p>Keys are the snake_case names used by androguard in python.
 * Values are the camelCase JandroGuard names.  Two consumers depend on
 * this table:</p>
 *
 * <ul>
 *   <li>{@code APKApiParityTest} — asserts JandroGuard's output matches
 *       python's for every entry, using the python ground-truth JSON
 *       captured by {@code _collect_apk_api} in
 *       {@code scripts/parity/generate_ground_truth.py}.</li>
 *   <li>{@code com.jandroguard.cli.ApkCommand} — dumps every entry
 *       as JSON over {@code java -jar JandroGuard apk &lt;path&gt;} so a
 *       user can reach the entire APK surface from the command line
 *       without writing any Java.</li>
 * </ul>
 *
 * <p>Methods that take arguments, return live parser objects (AXML /
 * ARSC / X509 instances), or are side-effecting (the
 * {@code parse_v2_*_signing_block} family) are deliberately omitted –
 * the comparison contract only fits methods whose JSON-serialisable
 * value is deterministic for a given APK.</p>
 *
 * <p>Suffixes ending in {@code _sha256} signal that the underlying Java
 * accessor returns a {@code byte[]} or {@code List&lt;byte[]&gt;}; the
 * consumer is expected to hash before serialising / comparing.</p>
 */
public final class APKApiRegistry {

    private APKApiRegistry() {}

    /** snake_case python method name → camelCase Java method name. */
    public static final Map<String, String> METHODS;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        // scalar / boolean
        m.put("is_valid_APK",                       "isValidAPK");
        m.put("get_filename",                       "getFilename");
        m.put("get_package",                        "getPackage");
        m.put("get_androidversion_code",            "getAndroidVersionCode");
        m.put("get_androidversion_name",            "getAndroidVersionName");
        m.put("get_min_sdk_version",                "getMinSdkVersion");
        m.put("get_max_sdk_version",                "getMaxSdkVersion");
        m.put("get_target_sdk_version",             "getTargetSdkVersion");
        m.put("get_effective_target_sdk_version",   "getEffectiveTargetSdkVersion");
        m.put("get_main_activity",                  "getMainActivity");
        m.put("is_wearable",                        "isWearable");
        m.put("is_leanback",                        "isLeanback");
        m.put("is_signed",                          "isSigned");
        m.put("is_signed_v1",                       "isSignedV1");
        m.put("is_signed_v2",                       "isSignedV2");
        m.put("is_signed_v3",                       "isSignedV3");
        m.put("is_signed_v31",                      "isSignedV31");
        m.put("has_duplicate_apk_signature_ids",    "hasDuplicateApkSignatureIds");
        m.put("is_multidex",                        "isMultidex");
        m.put("get_signature_name",                 "getSignatureName");
        m.put("get_app_name",                       "getAppName");
        // list
        m.put("get_files",                          "getFiles");
        m.put("get_dex_names",                      "getDexNames");
        m.put("get_activities",                     "getActivities");
        m.put("get_services",                       "getServices");
        m.put("get_receivers",                      "getReceivers");
        m.put("get_providers",                      "getProviders");
        m.put("get_libraries",                      "getLibraries");
        m.put("get_features",                       "getFeatures");
        m.put("get_permissions",                    "getPermissions");
        m.put("get_declared_permissions",           "getDeclaredPermissions");
        m.put("get_signature_names",                "getSignatureNames");
        // set
        m.put("get_main_activities",                "getMainActivities");
        // bytes (compared / displayed by SHA-256 hex)
        m.put("get_raw_sha256",                     "getRaw");
        m.put("get_dex_sha256",                     "getDex");
        m.put("get_signature_sha256",               "getSignature");
        // bytes-list
        m.put("get_all_dex_sha256",                 "getAllDex");
        m.put("get_signatures_sha256",              "getSignatures");
        m.put("get_certificates_der_v2_sha256",     "getCertificatesDerV2");
        m.put("get_certificates_der_v3_sha256",     "getCertificatesDerV3");
        m.put("get_certificates_der_v31_sha256",    "getCertificatesDerV31");
        m.put("get_public_keys_der_v2_sha256",      "getPublicKeysDerV2");
        m.put("get_public_keys_der_v3_sha256",      "getPublicKeysDerV3");
        m.put("get_public_keys_der_v31_sha256",     "getPublicKeysDerV31");
        // map
        m.put("get_files_crc32",                    "getFilesCrc32");
        METHODS = Collections.unmodifiableMap(m);
    }
}
