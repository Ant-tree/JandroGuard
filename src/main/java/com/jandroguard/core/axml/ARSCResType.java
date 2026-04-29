package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Represents a ResTable_type (without ResChunk_header).
 * Contains a ResTable_config for resource configuration matching.
 *
 * See ResourceTypes.h#1364
 */
public class ARSCResType {

    private static final Logger logger = LoggerFactory.getLogger(ARSCResType.class);

    private final int start;
    private final PackageContext parent;
    private final int id;
    private final int flags;
    private final int reserved;
    private final int entryCount;
    private final int entriesStart;
    private final int mResId;
    private final ARSCResTableConfig config;

    public ARSCResType(ByteBuffer buf, PackageContext parent) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.start = buf.position();
        this.parent = parent;

        this.id = buf.get() & 0xFF;
        this.flags = buf.get() & 0xFF;
        this.reserved = buf.getShort() & 0xFFFF;

        if (reserved != 0) {
            logger.warn("Reserved must be zero!");
        }

        this.entryCount = buf.getInt();
        this.entriesStart = buf.getInt();

        this.mResId = (0xFF000000 & parent.getMResId()) | (id << 16);
        parent.setMResId(this.mResId);

        this.config = new ARSCResTableConfig(buf);

        logger.debug("Parsed {}", this);
    }

    /**
     * Get the resource type name from the type string pool.
     */
    public String getType() {
        return parent.mTableStrings.getString(id - 1);
    }

    public String getPackageName() {
        return parent.getPackageName();
    }

    public int getStart() { return start; }
    public int getId() { return id; }
    public int getFlags() { return flags; }
    public int getEntryCount() { return entryCount; }
    public int getEntriesStart() { return entriesStart; }
    public int getMResId() { return mResId; }
    public ARSCResTableConfig getConfig() { return config; }

    @Override
    public String toString() {
        return String.format("<ARSCResType start=0x%x id=0x%x flags=0x%x entryCount=%d entriesStart=0x%x table:%s>",
                start, id, flags, entryCount, entriesStart, parent.mTableStrings.getString(id - 1));
    }
}
