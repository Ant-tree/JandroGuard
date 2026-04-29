package com.jandroguard.core.dex;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.Adler32;

/**
 * Parses the header_item of a DEX file.
 * The header is always 112 (0x70) bytes.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#header-item
 */
public class HeaderItem {

    private static final Logger logger = LoggerFactory.getLogger(HeaderItem.class);
    public static final int HEADER_LENGTH = 112;

    private int offset;

    // Header fields
    private byte[] magic;        // 8 bytes
    private int checksum;        // uint32 - Adler32
    private byte[] signature;    // 20 bytes - SHA-1
    private int fileSize;
    private int headerSize;
    private int endianTag;
    private int linkSize;
    private int linkOff;
    private int mapOff;
    private int stringIdsSize;
    private int stringIdsOff;
    private int typeIdsSize;
    private int typeIdsOff;
    private int protoIdsSize;
    private int protoIdsOff;
    private int fieldIdsSize;
    private int fieldIdsOff;
    private int methodIdsSize;
    private int methodIdsOff;
    private int classDefsSize;
    private int classDefsOff;
    private int dataSize;
    private int dataOff;

    // Parsed version
    private int dexVersion;

    /**
     * Parse the DEX header from the given reader.
     *
     * @param reader the DexReader positioned at the header
     * @throws IllegalArgumentException if the header is invalid
     */
    public HeaderItem(DexReader reader) {
        this.offset = reader.position();

        if (offset != 0) {
            logger.warn("Unusual DEX file, header not at offset 0");
        }

        if (reader.size() < HEADER_LENGTH) {
            throw new IllegalArgumentException("Not a DEX file, header too small.");
        }

        // Peek at endian tag first (at offset 40) to set byte order
        byte[] endianBytes = reader.readAt(offset + 40, 4);
        this.endianTag = ByteBuffer.wrap(endianBytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
        reader.setByteOrder(endianTag);

        // Now read the full header
        reader.seek(offset);

        this.magic = reader.readBytes(8);
        this.checksum = reader.readInt();
        this.signature = reader.readBytes(20);
        this.fileSize = reader.readInt();
        this.headerSize = reader.readInt();
        /* endianTag already read */ reader.readInt();
        this.linkSize = reader.readInt();
        this.linkOff = reader.readInt();
        this.mapOff = reader.readInt();
        this.stringIdsSize = reader.readInt();
        this.stringIdsOff = reader.readInt();
        this.typeIdsSize = reader.readInt();
        this.typeIdsOff = reader.readInt();
        this.protoIdsSize = reader.readInt();
        this.protoIdsOff = reader.readInt();
        this.fieldIdsSize = reader.readInt();
        this.fieldIdsOff = reader.readInt();
        this.methodIdsSize = reader.readInt();
        this.methodIdsOff = reader.readInt();
        this.classDefsSize = reader.readInt();
        this.classDefsOff = reader.readInt();
        this.dataSize = reader.readInt();
        this.dataOff = reader.readInt();

        // Validate magic: must be "dex\n" or "dey\n"
        if (magic[0] != 'd' || magic[1] != 'e'
                || (magic[2] != 'x' && magic[2] != 'y')
                || magic[3] != '\n'
                || magic[7] != 0x00) {
            throw new IllegalArgumentException(
                    "Not a DEX file! Wrong magic: " + Arrays.toString(magic));
        }

        // Parse version number
        try {
            String versionStr = new String(magic, 4, 3, java.nio.charset.StandardCharsets.US_ASCII);
            this.dexVersion = Integer.parseInt(versionStr);
        } catch (NumberFormatException e) {
            logger.warn("Wrong DEX version in magic, trying to parse anyway");
            this.dexVersion = 35;
        }

        // Verify Adler32 checksum (computed over everything after checksum field)
        byte[] checksumData = reader.readAt(offset + 12, reader.size() - (offset + 12));
        Adler32 adler32 = new Adler32();
        adler32.update(checksumData);
        if ((int) adler32.getValue() != this.checksum) {
            throw new IllegalArgumentException("Wrong Adler32 checksum for DEX file!");
        }

        // Validate file size
        if (this.fileSize != reader.size()) {
            logger.warn("DEX file size ({}) differs from buffer size ({}). Trying to parse anyway.",
                    this.fileSize, reader.size());
        }

        // Validate header size
        if (this.headerSize != DexConstants.HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Not a DEX file! Wrong header size: 0x" + Integer.toHexString(this.headerSize));
        }

        // Validate limits
        if (this.typeIdsSize > 65535) {
            throw new IllegalArgumentException(
                    "DEX contains too many TYPE_IDs: " + this.typeIdsSize);
        }
        if (this.protoIdsSize > 65535) {
            throw new IllegalArgumentException(
                    "DEX contains too many PROTO_IDs: " + this.protoIdsSize);
        }
        if (this.dataSize % 4 != 0) {
            logger.warn("data_size is not a multiple of 4, trying to parse anyway.");
        }
    }

    // --- Getters ---

    public byte[] getMagic() { return magic; }
    public int getChecksum() { return checksum; }
    public byte[] getSignature() { return signature; }
    public int getFileSize() { return fileSize; }
    public int getHeaderSize() { return headerSize; }
    public int getEndianTag() { return endianTag; }
    public int getLinkSize() { return linkSize; }
    public int getLinkOff() { return linkOff; }
    public int getMapOff() { return mapOff; }
    public int getStringIdsSize() { return stringIdsSize; }
    public int getStringIdsOff() { return stringIdsOff; }
    public int getTypeIdsSize() { return typeIdsSize; }
    public int getTypeIdsOff() { return typeIdsOff; }
    public int getProtoIdsSize() { return protoIdsSize; }
    public int getProtoIdsOff() { return protoIdsOff; }
    public int getFieldIdsSize() { return fieldIdsSize; }
    public int getFieldIdsOff() { return fieldIdsOff; }
    public int getMethodIdsSize() { return methodIdsSize; }
    public int getMethodIdsOff() { return methodIdsOff; }
    public int getClassDefsSize() { return classDefsSize; }
    public int getClassDefsOff() { return classDefsOff; }
    public int getDataSize() { return dataSize; }
    public int getDataOff() { return dataOff; }
    public int getDexVersion() { return dexVersion; }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public int getLength() { return HEADER_LENGTH; }

    public boolean isOdex() {
        return magic[2] == 'y';
    }

    @Override
    public String toString() {
        return String.format(
                "HeaderItem[magic=%s, version=%d, fileSize=0x%X, " +
                        "strings=%d, types=%d, protos=%d, fields=%d, methods=%d, classes=%d]",
                new String(magic, 0, 7, java.nio.charset.StandardCharsets.US_ASCII).trim(),
                dexVersion, fileSize,
                stringIdsSize, typeIdsSize, protoIdsSize,
                fieldIdsSize, methodIdsSize, classDefsSize);
    }
}
