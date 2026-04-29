package com.jandroguard.core.apk;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds all data associated with an APK V2 Signing Block signed data.
 *
 * @see <a href="https://source.android.com/security/apksigning/v2">APK Signature Scheme v2</a>
 */
public class APKSignedDataV2 {

    private byte[] rawBytes;
    private List<int[]> digests;         // Each: [algorithmId, ...]
    private List<byte[]> digestValues;   // Corresponding digest bytes
    private List<byte[]> certificates;   // DER-encoded X.509 certificates
    private byte[] additionalAttributes;

    public APKSignedDataV2() {
        this.digests = new ArrayList<>();
        this.digestValues = new ArrayList<>();
        this.certificates = new ArrayList<>();
        this.additionalAttributes = new byte[0];
    }

    public byte[] getRawBytes() {
        return rawBytes;
    }

    public void setRawBytes(byte[] rawBytes) {
        this.rawBytes = rawBytes;
    }

    public List<int[]> getDigests() {
        return digests;
    }

    public void setDigests(List<int[]> digests) {
        this.digests = digests;
    }

    public List<byte[]> getDigestValues() {
        return digestValues;
    }

    public void setDigestValues(List<byte[]> digestValues) {
        this.digestValues = digestValues;
    }

    public List<byte[]> getCertificates() {
        return certificates;
    }

    public void setCertificates(List<byte[]> certificates) {
        this.certificates = certificates;
    }

    public byte[] getAdditionalAttributes() {
        return additionalAttributes;
    }

    public void setAdditionalAttributes(byte[] additionalAttributes) {
        this.additionalAttributes = additionalAttributes;
    }

    @Override
    public String toString() {
        return String.format("<APKSignedDataV2 certs=%d digests=%d>",
                certificates.size(), digests.size());
    }
}
