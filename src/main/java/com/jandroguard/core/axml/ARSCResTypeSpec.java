package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Represents a ResTable_typeSpec chunk.
 *
 * See ResourceTypes.h#1327
 */
public class ARSCResTypeSpec {

    private static final Logger logger = LoggerFactory.getLogger(ARSCResTypeSpec.class);

    private final int start;
    private final PackageContext parent;
    private final int id;
    private final int res0;
    private final int res1;
    private int entryCount;
    private int[] typespecEntries;

    public ARSCResTypeSpec(ByteBuffer buf, PackageContext parent) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.start = buf.position();
        this.parent = parent;

        this.id = buf.get() & 0xFF;
        this.res0 = buf.get() & 0xFF;
        this.res1 = buf.getShort() & 0xFFFF;

        if (res0 != 0) {
            logger.warn("res0 must be zero!");
        }
        if (res1 != 0) {
            logger.warn("res1 must be zero!");
        }

        try {
            this.entryCount = buf.getInt();
            this.typespecEntries = new int[entryCount];
            for (int i = 0; i < entryCount; i++) {
                typespecEntries[i] = buf.getInt();
            }
        } catch (Exception e) {
            logger.error("Error parsing ARSCResTypeSpec: {}", e.getMessage());
            if (typespecEntries == null) {
                typespecEntries = new int[0];
            }
        }
    }

    public int getId() { return id; }
    public int getEntryCount() { return entryCount; }
    public int[] getTypespecEntries() { return typespecEntries; }
}
