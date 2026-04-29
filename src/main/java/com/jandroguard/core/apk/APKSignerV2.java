package com.jandroguard.core.apk;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds all data associated with an APK V2 Signing Block signer.
 *
 * @see <a href="https://source.android.com/security/apksigning/v2">APK Signature Scheme v2</a>
 */
public class APKSignerV2 {

    private byte[] rawBytes;
    private APKSignedDataV2 signedData;
    private List<SignatureInfo> signatures;
    private byte[] publicKey;

    public APKSignerV2() {
        this.signatures = new ArrayList<>();
    }

    public byte[] getRawBytes() {
        return rawBytes;
    }

    public void setRawBytes(byte[] rawBytes) {
        this.rawBytes = rawBytes;
    }

    public APKSignedDataV2 getSignedData() {
        return signedData;
    }

    public void setSignedData(APKSignedDataV2 signedData) {
        this.signedData = signedData;
    }

    public List<SignatureInfo> getSignatures() {
        return signatures;
    }

    public void setSignatures(List<SignatureInfo> signatures) {
        this.signatures = signatures;
    }

    public byte[] getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(byte[] publicKey) {
        this.publicKey = publicKey;
    }

    /**
     * A single signature entry: algorithm ID + signature bytes.
     */
    public static class SignatureInfo {
        private final int algorithmId;
        private final byte[] signature;

        public SignatureInfo(int algorithmId, byte[] signature) {
            this.algorithmId = algorithmId;
            this.signature = signature;
        }

        public int getAlgorithmId() {
            return algorithmId;
        }

        public byte[] getSignature() {
            return signature;
        }
    }

    @Override
    public String toString() {
        return String.format("<APKSignerV2 signatures=%d>", signatures.size());
    }
}
