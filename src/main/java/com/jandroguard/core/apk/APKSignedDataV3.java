package com.jandroguard.core.apk;

/**
 * Holds all data associated with an APK V3 Signing Block signed data.
 * Extends V2 with SDK version range.
 *
 * @see <a href="https://source.android.com/security/apksigning/v3">APK Signature Scheme v3</a>
 */
public class APKSignedDataV3 extends APKSignedDataV2 {

    private int minSDK;
    private int maxSDK;

    public APKSignedDataV3() {
        super();
    }

    public int getMinSDK() {
        return minSDK;
    }

    public void setMinSDK(int minSDK) {
        this.minSDK = minSDK;
    }

    public int getMaxSDK() {
        return maxSDK;
    }

    public void setMaxSDK(int maxSDK) {
        this.maxSDK = maxSDK;
    }

    @Override
    public String toString() {
        String maxSdkStr = maxSDK >= 0x7FFFFFFF ? String.format("0x%x", maxSDK) : String.valueOf(maxSDK);
        return String.format("<APKSignedDataV3 minSDK=%d maxSDK=%s certs=%d>",
                minSDK, maxSdkStr, getCertificates().size());
    }
}
