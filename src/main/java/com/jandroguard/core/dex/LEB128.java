package com.jandroguard.core.dex;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * LEB128 (Little Endian Base 128) encoder/decoder for DEX files.
 * Supports unsigned LEB128, signed LEB128, and unsigned LEB128p1.
 */
public final class LEB128 {

    private LEB128() {}

    /**
     * Read an unsigned LEB128 value from the buffer.
     */
    public static int readULEB128(ByteBuffer buf) {
        int result = buf.get() & 0xFF;
        if (result > 0x7F) {
            int cur = buf.get() & 0xFF;
            result = (result & 0x7F) | ((cur & 0x7F) << 7);
            if (cur > 0x7F) {
                cur = buf.get() & 0xFF;
                result |= (cur & 0x7F) << 14;
                if (cur > 0x7F) {
                    cur = buf.get() & 0xFF;
                    result |= (cur & 0x7F) << 21;
                    if (cur > 0x7F) {
                        cur = buf.get() & 0xFF;
                        result |= cur << 28;
                    }
                }
            }
        }
        return result;
    }

    /**
     * Read an unsigned LEB128p1 value from the buffer.
     * This format can encode the value -1 (as 0 in ULEB128).
     */
    public static int readULEB128P1(ByteBuffer buf) {
        return readULEB128(buf) - 1;
    }

    /**
     * Read a signed LEB128 value from the buffer.
     */
    public static int readSLEB128(ByteBuffer buf) {
        int result = 0;
        int shift = 0;

        for (int x = 0; x < 5; x++) {
            int cur = buf.get() & 0xFF;
            result |= (cur & 0x7F) << shift;
            shift += 7;

            if ((cur & 0x80) == 0) {
                // Sign extend
                int bitLeft = Math.max(32 - shift, 0);
                result = (result << bitLeft) >> bitLeft;
                break;
            }
        }

        return result;
    }

    /**
     * Encode a non-negative integer as unsigned LEB128.
     *
     * @throws IllegalArgumentException if value is negative
     */
    public static byte[] writeULEB128(int value) {
        if (value < 0) {
            throw new IllegalArgumentException("value must be non-negative: " + value);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(5);
        int remaining = value >>> 7;

        while (remaining > 0) {
            out.write((value & 0x7F) | 0x80);
            value = remaining;
            remaining >>>= 7;
        }

        out.write(value & 0x7F);
        return out.toByteArray();
    }

    /**
     * Encode an integer as signed LEB128.
     */
    public static byte[] writeSLEB128(int value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(5);
        boolean hasMore = true;

        while (hasMore) {
            int b = value & 0x7F;
            value >>= 7;

            // Check if more bytes needed
            if ((value == 0 && (b & 0x40) == 0) || (value == -1 && (b & 0x40) != 0)) {
                hasMore = false;
            } else {
                b |= 0x80;
            }

            out.write(b);
        }

        return out.toByteArray();
    }
}
