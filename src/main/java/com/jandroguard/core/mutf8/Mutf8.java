package com.jandroguard.core.mutf8;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Modified UTF-8 (MUTF-8) encoder/decoder for DEX files.
 *
 * MUTF-8 differs from standard UTF-8:
 * - The null character (U+0000) is encoded as two bytes: 0xC0, 0x80
 * - Supplementary characters (U+10000+) use a surrogate pair, each encoded as 3 bytes
 * - Standard UTF-8 encodes them as 4 bytes
 */
public final class Mutf8 {

    private Mutf8() {}

    /**
     * Decode a MUTF-8 encoded byte array into a Java String.
     *
     * @param data the MUTF-8 encoded bytes
     * @return the decoded string
     */
    public static String decode(byte[] data) {
        return decode(data, 0, data.length);
    }

    /**
     * Decode a MUTF-8 encoded byte array into a Java String.
     *
     * @param data   the byte array containing MUTF-8 data
     * @param offset start offset
     * @param length number of bytes to decode
     * @return the decoded string
     */
    public static String decode(byte[] data, int offset, int length) {
        StringBuilder sb = new StringBuilder(length);
        int end = offset + length;
        int i = offset;

        while (i < end) {
            int b0 = data[i++] & 0xFF;

            if (b0 == 0) {
                // Should not happen in valid MUTF-8, but handle gracefully
                break;
            } else if (b0 < 0x80) {
                // Single byte (ASCII): 0xxxxxxx
                sb.append((char) b0);
            } else if ((b0 & 0xE0) == 0xC0) {
                // Two bytes: 110xxxxx 10xxxxxx
                if (i >= end) break;
                int b1 = data[i++] & 0xFF;
                sb.append((char) (((b0 & 0x1F) << 6) | (b1 & 0x3F)));
            } else if ((b0 & 0xF0) == 0xE0) {
                // Three bytes: 1110xxxx 10xxxxxx 10xxxxxx
                if (i + 1 >= end) break;
                int b1 = data[i++] & 0xFF;
                int b2 = data[i++] & 0xFF;
                char c = (char) (((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F));
                sb.append(c);
            } else {
                // Invalid byte, skip
                sb.append('�');
            }
        }

        return sb.toString();
    }

    /**
     * Encode a Java String into MUTF-8 bytes.
     *
     * @param str the string to encode
     * @return the MUTF-8 encoded bytes
     */
    public static byte[] encode(String str) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(str.length() * 2);

        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);

            if (c == '\0') {
                // Null character: encode as 0xC0, 0x80
                out.write(0xC0);
                out.write(0x80);
            } else if (c < 0x80) {
                // ASCII: single byte
                out.write(c);
            } else if (c < 0x800) {
                // Two bytes
                out.write(0xC0 | (c >> 6));
                out.write(0x80 | (c & 0x3F));
            } else {
                // Three bytes (including surrogates - MUTF-8 encodes surrogates as-is)
                out.write(0xE0 | (c >> 12));
                out.write(0x80 | ((c >> 6) & 0x3F));
                out.write(0x80 | (c & 0x3F));
            }
        }

        return out.toByteArray();
    }
}
