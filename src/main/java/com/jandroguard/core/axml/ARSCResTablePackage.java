package com.jandroguard.core.axml;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Represents a ResTable_package in the ARSC file.
 *
 * See ResourceTypes.h#861
 */
public class ARSCResTablePackage {

    private final ARSCHeader header;
    private final int start;
    private final int id;
    private final byte[] nameBytes;
    private final int typeStrings;
    private final int lastPublicType;
    private final int keyStrings;
    private final int lastPublicKey;
    public int mResId;

    public ARSCResTablePackage(ByteBuffer buf, ARSCHeader header) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.header = header;
        this.start = buf.position();

        this.id = buf.getInt();
        this.nameBytes = new byte[256];
        buf.get(nameBytes);
        this.typeStrings = buf.getInt();
        this.lastPublicType = buf.getInt();
        this.keyStrings = buf.getInt();
        this.lastPublicKey = buf.getInt();
        this.mResId = id << 24;
    }

    /**
     * Get the package name (decoded from UTF-16LE, trimmed at first null).
     */
    public String getName() {
        String raw = new String(nameBytes, StandardCharsets.UTF_16LE);
        int nullIdx = raw.indexOf('\0');
        return nullIdx >= 0 ? raw.substring(0, nullIdx) : raw;
    }

    public ARSCHeader getHeader() { return header; }
    public int getId() { return id; }
    public int getTypeStrings() { return typeStrings; }
    public int getLastPublicType() { return lastPublicType; }
    public int getKeyStrings() { return keyStrings; }
    public int getLastPublicKey() { return lastPublicKey; }

    @Override
    public String toString() {
        return String.format("<ARSCResTablePackage id=0x%02x name='%s'>", id, getName());
    }
}
