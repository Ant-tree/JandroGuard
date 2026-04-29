package com.jandroguard.core.apk;

import java.util.Map;

/**
 * Constants for APK Signature Scheme parsing.
 */
public final class APKSignatureScheme {

    private APKSignatureScheme() {}

    // APK Signing Block magic
    public static final byte[] APK_SIG_MAGIC = "APK Sig Block 42".getBytes();

    // Signing block key IDs
    public static final int APK_SIG_KEY_V2_SIGNATURE = 0x7109871A;
    public static final int APK_SIG_KEY_V3_SIGNATURE = 0xF05368C0;
    public static final int APK_SIG_KEY_V31_SIGNATURE = 0x1B93AD61;
    public static final int APK_SIG_ATTR_V2_STRIPPING_PROTECTION = 0xBEEFF00D;

    // ZIP constants
    public static final byte[] PK_END_OF_CENTRAL_DIR = {0x50, 0x4b, 0x05, 0x06};
    public static final byte[] PK_CENTRAL_DIR = {0x50, 0x4b, 0x01, 0x02};

    /**
     * APK Signature Algorithm IDs and their descriptions.
     */
    public static final Map<Integer, String> APK_SIG_ALGO_IDS = Map.of(
        0x0101, "RSASSA-PSS with SHA2-256 digest, SHA2-256 MGF1, 32 bytes of salt, trailer: 0xbc",
        0x0102, "RSASSA-PSS with SHA2-512 digest, SHA2-512 MGF1, 64 bytes of salt, trailer: 0xbc",
        0x0103, "RSASSA-PKCS1-v1_5 with SHA2-256 digest",
        0x0104, "RSASSA-PKCS1-v1_5 with SHA2-512 digest",
        0x0201, "ECDSA with SHA2-256 digest",
        0x0202, "ECDSA with SHA2-512 digest",
        0x0301, "DSA with SHA2-256 digest"
    );

    /**
     * Protection level flags to attribute names.
     */
    public static final Map<String, String> PROTECTION_FLAGS_TO_ATTRIBUTES = Map.ofEntries(
        Map.entry("0x00000000", "normal"),
        Map.entry("0x00000001", "dangerous"),
        Map.entry("0x00000002", "signature"),
        Map.entry("0x00000003", "signature or system"),
        Map.entry("0x00000004", "internal"),
        Map.entry("0x00000010", "privileged"),
        Map.entry("0x00000020", "development"),
        Map.entry("0x00000040", "appop"),
        Map.entry("0x00000080", "pre23"),
        Map.entry("0x00000100", "installer"),
        Map.entry("0x00000200", "verifier"),
        Map.entry("0x00000400", "preinstalled"),
        Map.entry("0x00000800", "setup"),
        Map.entry("0x00001000", "instant"),
        Map.entry("0x00002000", "runtime only"),
        Map.entry("0x00004000", "oem"),
        Map.entry("0x00008000", "vendor privileged"),
        Map.entry("0x00010000", "system text classifier"),
        Map.entry("0x00020000", "wellbeing"),
        Map.entry("0x00040000", "documenter"),
        Map.entry("0x00080000", "configurator"),
        Map.entry("0x00100000", "incident report approver"),
        Map.entry("0x00200000", "app predictor"),
        Map.entry("0x00400000", "module"),
        Map.entry("0x00800000", "companion"),
        Map.entry("0x01000000", "retail demo"),
        Map.entry("0x02000000", "recents"),
        Map.entry("0x04000000", "role"),
        Map.entry("0x08000000", "known signer")
    );

    /**
     * Get the algorithm name for a given algorithm ID.
     */
    public static String getAlgorithmName(int algorithmId) {
        return APK_SIG_ALGO_IDS.getOrDefault(algorithmId, String.format("0x%04x", algorithmId));
    }
}
