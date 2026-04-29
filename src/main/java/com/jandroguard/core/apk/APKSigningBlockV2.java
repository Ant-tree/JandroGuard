package com.jandroguard.core.apk;

/**
 * Represents an individual key-value block within the APK Signing Block.
 *
 * The APK Signing Block contains multiple pairs of (id, value). This class
 * stores one such pair, along with a flag indicating whether this ID appeared
 * more than once (which could be a sign of tampering).
 */
public class APKSigningBlockV2 {

    private final int id;
    private final boolean duplicateId;
    private final byte[] data;

    public APKSigningBlockV2(int id, boolean duplicateId, byte[] data) {
        this.id = id;
        this.duplicateId = duplicateId;
        this.data = data;
    }

    public int getId() {
        return id;
    }

    public boolean isDuplicateId() {
        return duplicateId;
    }

    public byte[] getData() {
        return data;
    }

    @Override
    public String toString() {
        return String.format("<APKSigningBlockV2 id=0x%08x duplicate=%b len=%d>",
                id, duplicateId, data != null ? data.length : 0);
    }
}
