package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Parses the string pool from Android binary XML or resource table files.
 *
 * The string pool header is defined as ResStringPool_header in ResourceTypes.h.
 * After the header, there is an array of uint32 offsets (one per string),
 * followed by the actual string data.
 */
public class StringBlock {

    private static final Logger logger = LoggerFactory.getLogger(StringBlock.class);

    private final int stringCount;
    private final int styleCount;
    private final int flags;
    private final boolean isUTF8;

    private final int[] stringOffsets;
    private final byte[] stringData;
    private final String[] cache;

    /**
     * Parse a string pool from raw data.
     *
     * @param data      the full chunk data (positioned right after the 8-byte ResChunk_header)
     * @param headerSize the header_size from the ResChunk_header
     * @param chunkSize  the total size from the ResChunk_header
     * @param chunkStart the absolute start offset of the chunk in the file
     */
    public StringBlock(ByteBuffer data, int headerSize, int chunkSize, int chunkStart) {
        data.order(ByteOrder.LITTLE_ENDIAN);

        this.stringCount = data.getInt();
        this.styleCount = data.getInt();
        this.flags = data.getInt();
        int stringsOffset = data.getInt();
        int stylesOffset = data.getInt();

        this.isUTF8 = (flags & AXMLConstants.UTF8_FLAG) != 0;
        this.cache = new String[stringCount];

        // Read string offsets
        stringOffsets = new int[stringCount];
        for (int i = 0; i < stringCount; i++) {
            stringOffsets[i] = data.getInt();
        }

        // Skip style offsets (we don't use them but need to advance past them)
        for (int i = 0; i < styleCount; i++) {
            data.getInt();
        }

        // Calculate string data region
        // stringsOffset is relative to the chunk start, and includes the header
        int dataStart = chunkStart + stringsOffset;
        int dataEnd;
        if (stylesOffset != 0) {
            dataEnd = chunkStart + stylesOffset;
        } else {
            dataEnd = chunkStart + chunkSize;
        }

        int dataSize = dataEnd - dataStart;
        if (dataSize < 0) {
            logger.error("Invalid string data size: {}", dataSize);
            stringData = new byte[0];
            return;
        }

        // Position to string data start
        data.position(dataStart);
        stringData = new byte[dataSize];
        data.get(stringData);

        // Seek to end of chunk
        data.position(chunkStart + chunkSize);
    }

    /**
     * Get the number of strings in the pool.
     */
    public int getStringCount() {
        return stringCount;
    }

    /**
     * Get a string by index.
     *
     * @param idx the string index
     * @return the decoded string, or empty string if out of bounds
     */
    public String getString(int idx) {
        if (idx < 0 || idx >= stringCount) {
            return "";
        }
        if (cache[idx] == null) {
            try {
                cache[idx] = decodeString(idx);
            } catch (Exception e) {
                logger.warn("Failed to decode string at index {}: {}", idx, e.getMessage());
                cache[idx] = "";
            }
        }
        return cache[idx];
    }

    private String decodeString(int idx) {
        int offset = stringOffsets[idx];
        if (offset >= stringData.length) {
            return "";
        }

        ByteBuffer buf = ByteBuffer.wrap(stringData, offset, stringData.length - offset);
        buf.order(ByteOrder.LITTLE_ENDIAN);

        if (isUTF8) {
            return decode8(buf);
        } else {
            return decode16(buf);
        }
    }

    /**
     * Decode a UTF-8 encoded string.
     * Format: [utf16_size] [byte_size] [utf8_data] [null]
     * Each size field is 1 or 2 bytes depending on high bit.
     *
     * <p>The bytes use Android's modified UTF-8 (a.k.a. MUTF-8 / CESU-8):
     * supplementary code points are encoded as a UTF-16 surrogate pair
     * with each surrogate half written as a 3-byte sequence, and NUL is
     * encoded as the overlong {@code 0xC0 0x80}.  {@link
     * StandardCharsets#UTF_8} rejects both forms with {@code U+FFFD}
     * which is why labels with emoji / supplementary characters were
     * coming back as garbled question marks.  We hand-roll the
     * decoder so MUTF-8 input round-trips correctly.</p>
     */
    private String decode8(ByteBuffer buf) {
        // Read utf16 char count (not used directly, but must be consumed)
        decodeLength8(buf);
        // Read byte count
        int byteSize = decodeLength8(buf);

        if (byteSize > buf.remaining()) {
            byteSize = buf.remaining();
        }

        byte[] strBytes = new byte[byteSize];
        buf.get(strBytes);
        return decodeAndroidUtf8(strBytes);
    }

    /**
     * MUTF-8 (Modified UTF-8 / CESU-8) decoder.
     *
     * <p>Recognises four sequence shapes:</p>
     * <ul>
     *   <li>1-byte ASCII ({@code 0xxxxxxx}).</li>
     *   <li>2-byte BMP ({@code 110xxxxx 10xxxxxx}), including the
     *       {@code 0xC0 0x80} overlong encoding of {@code U+0000}.</li>
     *   <li>3-byte BMP ({@code 1110xxxx 10xxxxxx 10xxxxxx}).  When the
     *       decoded value is a UTF-16 high surrogate ({@code U+D800-U+DBFF})
     *       the next 3 bytes are probed; if they decode to a low surrogate,
     *       the pair is combined into a single Java surrogate pair (i.e.
     *       2 {@code char}s representing one supplementary code point).</li>
     *   <li>4-byte standard UTF-8 supplementary
     *       ({@code 11110xxx 10xxxxxx 10xxxxxx 10xxxxxx}) – emitted as a
     *       Java surrogate pair via {@link StringBuilder#appendCodePoint}.</li>
     * </ul>
     *
     * <p>Malformed leading bytes or truncated continuations are replaced
     * with {@code U+FFFD}, mirroring python's
     * {@code data.decode('utf-8', 'replace')} fallback.</p>
     */
    private static String decodeAndroidUtf8(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length);
        int i = 0;
        while (i < bytes.length) {
            int b0 = bytes[i] & 0xFF;
            if (b0 < 0x80) {
                out.append((char) b0);
                i++;
            } else if ((b0 & 0xE0) == 0xC0) {
                if (i + 1 >= bytes.length) { out.append('\uFFFD'); break; }
                int b1 = bytes[i + 1] & 0xFF;
                if ((b1 & 0xC0) != 0x80) {
                    out.append('\uFFFD');
                    i++;
                    continue;
                }
                int cp = ((b0 & 0x1F) << 6) | (b1 & 0x3F);
                // 0xC0 0x80 is MUTF-8's overlong NUL.
                out.append((char) cp);
                i += 2;
            } else if ((b0 & 0xF0) == 0xE0) {
                if (i + 2 >= bytes.length) { out.append('\uFFFD'); break; }
                int b1 = bytes[i + 1] & 0xFF;
                int b2 = bytes[i + 2] & 0xFF;
                if ((b1 & 0xC0) != 0x80 || (b2 & 0xC0) != 0x80) {
                    out.append('\uFFFD');
                    i++;
                    continue;
                }
                int cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F);
                if (cp >= 0xD800 && cp <= 0xDBFF && i + 5 < bytes.length) {
                    // Possible CESU-8 surrogate pair.  Look ahead three bytes.
                    int c0 = bytes[i + 3] & 0xFF;
                    int c1 = bytes[i + 4] & 0xFF;
                    int c2 = bytes[i + 5] & 0xFF;
                    if ((c0 & 0xF0) == 0xE0
                            && (c1 & 0xC0) == 0x80
                            && (c2 & 0xC0) == 0x80) {
                        int low = ((c0 & 0x0F) << 12) | ((c1 & 0x3F) << 6) | (c2 & 0x3F);
                        if (low >= 0xDC00 && low <= 0xDFFF) {
                            out.append((char) cp);
                            out.append((char) low);
                            i += 6;
                            continue;
                        }
                    }
                }
                // Lone surrogate or normal BMP – java strings tolerate
                // both shapes, so we emit the raw char.
                out.append((char) cp);
                i += 3;
            } else if ((b0 & 0xF8) == 0xF0) {
                if (i + 3 >= bytes.length) { out.append('\uFFFD'); break; }
                int b1 = bytes[i + 1] & 0xFF;
                int b2 = bytes[i + 2] & 0xFF;
                int b3 = bytes[i + 3] & 0xFF;
                if ((b1 & 0xC0) != 0x80
                        || (b2 & 0xC0) != 0x80
                        || (b3 & 0xC0) != 0x80) {
                    out.append('\uFFFD');
                    i++;
                    continue;
                }
                int cp = ((b0 & 0x07) << 18)
                        | ((b1 & 0x3F) << 12)
                        | ((b2 & 0x3F) << 6)
                        | (b3 & 0x3F);
                if (cp >= 0x10000 && cp <= 0x10FFFF) {
                    out.appendCodePoint(cp);
                } else {
                    out.append('\uFFFD');
                }
                i += 4;
            } else {
                out.append('\uFFFD');
                i++;
            }
        }
        return out.toString();
    }

    /**
     * Decode a UTF-16LE encoded string.
     * Format: [char_count] [utf16le_data] [null_term]
     * char_count is 2 or 4 bytes depending on high bit.
     */
    private String decode16(ByteBuffer buf) {
        int charCount = decodeLength16(buf);
        int byteCount = charCount * 2;

        if (byteCount > buf.remaining()) {
            byteCount = buf.remaining();
        }

        byte[] strBytes = new byte[byteCount];
        buf.get(strBytes);
        return new String(strBytes, StandardCharsets.UTF_16LE);
    }

    /**
     * Decode a variable-length size for UTF-8 strings (1 or 2 bytes).
     */
    private int decodeLength8(ByteBuffer buf) {
        int val = buf.get() & 0xFF;
        if ((val & 0x80) != 0) {
            int val2 = buf.get() & 0xFF;
            return ((val & 0x7F) << 8) | val2;
        }
        return val;
    }

    /**
     * Decode a variable-length size for UTF-16 strings (2 or 4 bytes).
     */
    private int decodeLength16(ByteBuffer buf) {
        int val = buf.getShort() & 0xFFFF;
        if ((val & 0x8000) != 0) {
            int val2 = buf.getShort() & 0xFFFF;
            return ((val & 0x7FFF) << 16) | val2;
        }
        return val;
    }

    @Override
    public String toString() {
        return String.format("StringBlock[count=%d, utf8=%b]", stringCount, isUTF8);
    }
}
