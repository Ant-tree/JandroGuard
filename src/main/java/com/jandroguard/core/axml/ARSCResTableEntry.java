package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Represents a ResTable_entry.
 *
 * See ResourceTypes.h#1522
 *
 * Flags:
 *   FLAG_COMPLEX (1) - complex entry with ResTable_map array
 *   FLAG_PUBLIC  (2) - declared public
 *   FLAG_WEAK    (4) - weak resource, may be overridden
 *   FLAG_COMPACT (8) - compact entry with inline data
 */
public class ARSCResTableEntry {

    private static final Logger logger = LoggerFactory.getLogger(ARSCResTableEntry.class);

    public static final int FLAG_COMPLEX = 1;
    public static final int FLAG_PUBLIC = 2;
    public static final int FLAG_WEAK = 4;
    public static final int FLAG_COMPACT = 8;

    private final int start;
    private final int mResId;
    private final PackageContext parent;
    private final int size;
    private final int flags;
    private final int index; // ResStringPool_ref

    // For complex entries
    private ARSCComplex item;

    // For simple entries (non-compact)
    private ARSCResStringPoolRef key;

    // For compact entries
    private int compactKey;   // size field reused as key
    private int compactData;  // index field reused as data
    private int compactDataType;

    public ARSCResTableEntry(ByteBuffer buf, int entryOffset, int expectedEndOfChunk,
                             int mResId, PackageContext parent) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        buf.position(entryOffset);

        this.start = entryOffset;
        this.mResId = mResId;
        this.parent = parent;

        this.size = buf.getShort() & 0xFFFF;
        this.flags = buf.getShort() & 0xFFFF;
        this.index = buf.getInt();

        if (isComplex()) {
            this.item = new ARSCComplex(buf, expectedEndOfChunk, parent);
        } else if (isCompact()) {
            this.compactKey = this.size;
            this.compactData = this.index;
            this.compactDataType = (this.flags >> 8) & 0xFF;
        } else {
            this.key = new ARSCResStringPoolRef(buf, parent);
        }

        if (isWeak()) {
            logger.debug("Parsed weak entry {}", this);
        }
    }

    /**
     * Get the string index (key name in mKeyStrings).
     */
    public int getIndex() { return index; }

    /**
     * Get the resource name (from the key string pool).
     */
    public String getValue() {
        if (isCompact()) {
            return parent.mKeyStrings.getString(compactKey);
        }
        return parent.mKeyStrings.getString(index);
    }

    /**
     * Get the data value as a string.
     */
    public String getKeyData() {
        if (isCompact()) {
            return parent.stringpoolMain.getString(compactData);
        }
        return key.getDataValue();
    }

    public boolean isPublic() { return (flags & FLAG_PUBLIC) != 0; }
    public boolean isComplex() { return (flags & FLAG_COMPLEX) != 0; }
    public boolean isCompact() { return (flags & FLAG_COMPACT) != 0; }
    public boolean isWeak() { return (flags & FLAG_WEAK) != 0; }

    public int getMResId() { return mResId; }
    public int getStart() { return start; }
    public ARSCComplex getItem() { return item; }
    public ARSCResStringPoolRef getKey() { return key; }
    public int getCompactData() { return compactData; }
    public PackageContext getParent() { return parent; }

    @Override
    public String toString() {
        return String.format("<ARSCResTableEntry idx=0x%08x mResId=0x%08x flags=0x%04x>",
                start, mResId, flags);
    }
}
