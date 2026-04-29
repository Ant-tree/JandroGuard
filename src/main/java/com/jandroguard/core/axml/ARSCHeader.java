package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Represents a ResChunk_header in Android resource files.
 *
 * Every chunk in AXML/ARSC files starts with this 8-byte header:
 *   uint16 type
 *   uint16 headerSize
 *   uint32 size (total chunk size including header)
 *
 * See ResourceTypes.h#196
 */
public class ARSCHeader {

    private static final Logger logger = LoggerFactory.getLogger(ARSCHeader.class);

    /** Minimum size of a ResChunk_header */
    public static final int SIZE = 8;

    private final int start;
    private final int type;
    private final int headerSize;
    private final int size;

    /**
     * Parse a ResChunk_header from the buffer at the current position.
     *
     * @param buf          the buffer positioned at the header start
     * @param expectedType if non-negative, asserts that the type matches
     * @throws ResParserError if the header is malformed or type doesn't match
     */
    public ARSCHeader(ByteBuffer buf, int expectedType) {
        buf.order(ByteOrder.LITTLE_ENDIAN);

        if (buf.remaining() < SIZE) {
            throw new ResParserError(
                    String.format("Cannot read header, only %d bytes remaining at offset 0x%x",
                            buf.remaining(), buf.position()));
        }

        int startCandidate = buf.position();

        // Handle dummy data between elements (packer tricks)
        while (true) {
            int curPos = buf.position();
            int t = buf.getShort() & 0xFFFF;
            int hs = buf.getShort() & 0xFFFF;
            int s = buf.getInt();

            // Edge case: EndNamespace with zero size at end of file
            if (s < SIZE && (buf.limit() == curPos + hs + 4 + 4)) {
                s = 24;
            }

            boolean headerOk = hs >= SIZE && s >= hs;
            if ((t < RES_XML_FIRST_CHUNK_TYPE || t > RES_XML_LAST_CHUNK_TYPE) && headerOk) {
                startCandidate = curPos;
                this.start = curPos;
                this.type = t;
                this.headerSize = hs;
                this.size = s;
                break;
            }
            if (curPos == 0 || headerOk) {
                startCandidate = curPos;
                this.start = curPos;
                this.type = t;
                this.headerSize = hs;
                this.size = s;
                break;
            }

            // Skip 1 byte and try again
            buf.position(curPos + 1);
            logger.warn("Appears that dummy data are found between elements!");

            if (buf.remaining() < SIZE) {
                throw new ResParserError("Cannot find valid header, ran out of data");
            }
        }

        if (expectedType >= 0 && this.type != expectedType) {
            throw new ResParserError(
                    String.format("Header type 0x%04x does not match expected 0x%04x", this.type, expectedType));
        }

        if (this.headerSize < SIZE) {
            throw new ResParserError(
                    String.format("Declared header size %d is smaller than minimum %d at offset 0x%x",
                            this.headerSize, SIZE, this.start));
        }
        if (this.size < SIZE) {
            throw new ResParserError(
                    String.format("Declared chunk size %d is smaller than minimum %d at offset 0x%x",
                            this.size, SIZE, this.start));
        }
        if (this.size < this.headerSize) {
            throw new ResParserError(
                    String.format("Declared chunk size %d is smaller than header size %d at offset 0x%x",
                            this.size, this.headerSize, this.start));
        }
    }

    /**
     * Parse without type assertion.
     */
    public ARSCHeader(ByteBuffer buf) {
        this(buf, -1);
    }

    public int getStart() { return start; }
    public int getType() { return type; }
    public int getHeaderSize() { return headerSize; }
    public int getSize() { return size; }

    /** Get the absolute end position of this chunk. */
    public int getEnd() { return start + size; }

    @Override
    public String toString() {
        return String.format("<ARSCHeader start=0x%08x type=0x%04x headerSize=%d size=%d>",
                start, type, headerSize, size);
    }
}
