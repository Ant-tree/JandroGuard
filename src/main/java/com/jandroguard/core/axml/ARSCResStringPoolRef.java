package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Represents a Res_value structure.
 * Holds information about a stored resource value.
 *
 * Structure:
 *   uint16 size
 *   uint8  res0 (always 0)
 *   uint8  dataType
 *   uint32 data
 *
 * See ResourceTypes.h#262
 */
public class ARSCResStringPoolRef {

    private static final Logger logger = LoggerFactory.getLogger(ARSCResStringPoolRef.class);

    private final int start;
    private final PackageContext parent;
    private int size;
    private int res0;
    private int dataType;
    private int data;

    public ARSCResStringPoolRef(ByteBuffer buf, PackageContext parent) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.start = buf.position();
        this.parent = parent;

        try {
            this.size = buf.getShort() & 0xFFFF;
            this.res0 = buf.get() & 0xFF;
            if (res0 != 0) {
                logger.warn("res0 must be always zero!");
            }
            this.dataType = buf.get() & 0xFF;
            this.data = buf.getInt();
        } catch (Exception e) {
            logger.error("Error parsing Res_value: {}", e.getMessage());
        }
    }

    /**
     * Get the data value resolved as a string from the main string pool.
     */
    public String getDataValue() {
        return parent.stringpoolMain.getString(data);
    }

    public int getData() { return data; }
    public int getDataType() { return dataType; }

    public String getDataTypeString() {
        return AXMLConstants.getTypeName(dataType);
    }

    /**
     * Format the value according to its data type.
     */
    public String formatValue() {
        return ValueFormatter.formatValue(dataType, data, parent.stringpoolMain::getString);
    }

    /**
     * Check if this is a reference to another resource.
     */
    public boolean isReference() {
        return dataType == TYPE_REFERENCE;
    }

    @Override
    public String toString() {
        return String.format("<ARSCResStringPoolRef idx=0x%08x size=%d type='%s' data=0x%08x>",
                start, size, AXMLConstants.getTypeName(dataType), data);
    }
}
