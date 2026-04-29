package com.jandroguard.core.mutf8;

import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the MUTF-8 encoder/decoder class.
 *
 * Tests the static methods decode() and encode() which handle Modified UTF-8 encoding
 * as used in DEX files. MUTF-8 differs from standard UTF-8 in:
 * - Null character (U+0000) is encoded as 0xC0, 0x80 (not 0x00)
 * - Supplementary characters use surrogate pairs, each encoded as 3 bytes
 */
class Mutf8Test {

    // ===== Decode Tests =====

    @Test
    void testDecode_ascii() {
        byte[] input = {0x68, 0x65, 0x6c, 0x6c, 0x6f, 0x20, 0x77, 0x6f, 0x72, 0x6c, 0x64};
        String result = Mutf8.decode(input);
        assertEquals("hello world", result);
    }

    @Test
    void testDecode_singleAscii() {
        byte[] input = {0x67};
        String result = Mutf8.decode(input);
        assertEquals("g", result);
    }

    @Test
    void testDecode_nullByte() {
        // MUTF-8 encodes null character as 0xC0, 0x80 (2-byte sequence)
        byte[] input = {(byte) 0xC0, (byte) 0x80};
        String result = Mutf8.decode(input);
        // Should decode to null character
        assertEquals("\0", result);
    }

    @Test
    void testDecode_threeByteUtf8() {
        // Korean character 곰 (U+ACF0)
        // UTF-8: 0xEA, 0xB3, 0xB0
        byte[] input = {(byte) 0xEA, (byte) 0xB3, (byte) 0xB0};
        String result = Mutf8.decode(input);
        assertEquals("곰", result);
    }

    @Test
    void testDecode_surrogatePair_emoji() {
        // Surrogate pair for U+1F64F (🙏)
        // High surrogate: U+D83D (0xED, 0xA0, 0xBD)
        // Low surrogate: U+DE4F (0xED, 0xB9, 0x8F)
        byte[] input = {
            (byte) 0xED, (byte) 0xA0, (byte) 0xBD,
            (byte) 0xED, (byte) 0xB9, (byte) 0x8F
        };
        String result = Mutf8.decode(input);
        // MUTF-8 decoder produces a string with the two surrogate chars
        assertEquals(2, result.length());
        assertEquals('\uD83D', result.charAt(0));
        assertEquals('\uDE4F', result.charAt(1));
    }

    @Test
    void testDecode_surrogatePair_cjk() {
        // Surrogate pair for U+14F5C
        // High surrogate: U+D853 (0xED, 0xA1, 0x93)
        // Low surrogate: U+DF5C (0xED, 0xBD, 0x9C)
        byte[] input = {
            (byte) 0xED, (byte) 0xA1, (byte) 0x93,
            (byte) 0xED, (byte) 0xBD, (byte) 0x9C
        };
        String result = Mutf8.decode(input);
        assertEquals(2, result.length());
        assertEquals('\uD853', result.charAt(0));
        assertEquals('\uDF5C', result.charAt(1));
    }

    @Test
    void testDecode_emptyByteArray() {
        byte[] input = {};
        String result = Mutf8.decode(input);
        assertEquals("", result);
    }

    @Test
    void testDecode_multipleCharacters() {
        // Mix of ASCII, 2-byte, and 3-byte sequences
        byte[] input = {
            0x61,                           // 'a' (ASCII)
            (byte) 0xC3, (byte) 0xA9,      // 'é' (2 bytes)
            (byte) 0xEA, (byte) 0xB3, (byte) 0xB0  // '곰' (3 bytes)
        };
        String result = Mutf8.decode(input);
        assertEquals("aé곰", result);
    }

    @Test
    void testDecode_withOffset() {
        // Test decode with offset and length parameters
        byte[] input = {0x00, 0x00, 0x68, 0x65, 0x6c, 0x6c, 0x6f, 0x00};
        String result = Mutf8.decode(input, 2, 5);
        assertEquals("hello", result);
    }

    // ===== Encode Tests =====

    @Test
    void testEncode_ascii() {
        String input = "hello world";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {0x68, 0x65, 0x6c, 0x6c, 0x6f, 0x20, 0x77, 0x6f, 0x72, 0x6c, 0x64};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_singleAscii() {
        String input = "g";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {0x67};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_nullChar() {
        String input = "\0";
        byte[] result = Mutf8.encode(input);
        // Null character should be encoded as 0xC0, 0x80
        byte[] expected = {(byte) 0xC0, (byte) 0x80};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_threeByteChar() {
        String input = "곰";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {(byte) 0xEA, (byte) 0xB3, (byte) 0xB0};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_surrogatePair_emoji() {
        // 🙏 represented as surrogate pair in Java string
        String input = "🙏";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {
            (byte) 0xED, (byte) 0xA0, (byte) 0xBD,
            (byte) 0xED, (byte) 0xB9, (byte) 0x8F
        };
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_surrogatePair_cjk() {
        // U+14F5C represented as surrogate pair
        String input = "𤽜";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {
            (byte) 0xED, (byte) 0xA1, (byte) 0x93,
            (byte) 0xED, (byte) 0xBD, (byte) 0x9C
        };
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_emptyString() {
        String input = "";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_multipleCharacters() {
        String input = "aé곰";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {
            0x61,                           // 'a' (ASCII)
            (byte) 0xC3, (byte) 0xA9,      // 'é' (2 bytes)
            (byte) 0xEA, (byte) 0xB3, (byte) 0xB0  // '곰' (3 bytes)
        };
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_latinExtended() {
        // Latin characters that require 2 bytes: é (U+00E9)
        String input = "café";
        byte[] result = Mutf8.encode(input);
        // 'c' = 0x63, 'a' = 0x61, 'f' = 0x66, 'é' = 0xC3 0xA9
        byte[] expected = {0x63, 0x61, 0x66, (byte) 0xC3, (byte) 0xA9};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_chineseMandarin() {
        // Chinese character 中 (U+4E2D)
        String input = "中";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {(byte) 0xE4, (byte) 0xB8, (byte) 0xAD};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_twoByteSequence() {
        // Test character that uses 2-byte encoding
        // Ñ (U+00D1) = 0xC3 0x91
        String input = "Ñ";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {(byte) 0xC3, (byte) 0x91};
        assertArrayEquals(expected, result);
    }

    // ===== Round-Trip Tests =====

    @Test
    void testRoundTrip_ascii() {
        String original = "hello world";
        byte[] encoded = Mutf8.encode(original);
        String decoded = Mutf8.decode(encoded);
        assertEquals(original, decoded);
    }

    @Test
    void testRoundTrip_unicode() {
        String original = "곰✓￿";
        byte[] encoded = Mutf8.encode(original);
        String decoded = Mutf8.decode(encoded);
        assertEquals(original, decoded);
    }

    @Test
    void testRoundTrip_withNull() {
        String original = "abc\0def";
        byte[] encoded = Mutf8.encode(original);
        String decoded = Mutf8.decode(encoded);
        assertEquals(original, decoded);
    }

    @Test
    void testRoundTrip_mixedContent() {
        String original = "Hello123世界🌍";
        byte[] encoded = Mutf8.encode(original);
        String decoded = Mutf8.decode(encoded);
        assertEquals(original, decoded);
    }

    @Test
    void testRoundTrip_surrogatePair() {
        // Test with surrogate pair: 🙏
        String original = "🙏";
        byte[] encoded = Mutf8.encode(original);
        String decoded = Mutf8.decode(encoded);
        assertEquals(original, decoded);
    }

    // ===== Edge Cases and Special Tests =====

    @Test
    void testDecode_allAsciiRange() {
        // Test all printable ASCII characters (0x20 to 0x7E)
        StringBuilder sb = new StringBuilder();
        for (int i = 0x20; i <= 0x7E; i++) {
            sb.append((char) i);
        }
        String expected = sb.toString();
        byte[] input = Mutf8.encode(expected);
        String result = Mutf8.decode(input);
        assertEquals(expected, result);
    }

    @Test
    void testEncode_nullCharacterInMiddle() {
        String input = "hello\0world";
        byte[] result = Mutf8.encode(input);
        // Verify null is encoded as 0xC0 0x80
        assertTrue(result.length > 11);
        // Find the null encoding
        boolean foundNull = false;
        for (int i = 0; i < result.length - 1; i++) {
            if ((result[i] & 0xFF) == 0xC0 && (result[i + 1] & 0xFF) == 0x80) {
                foundNull = true;
                break;
            }
        }
        assertTrue(foundNull, "Null character should be encoded as 0xC0 0x80");
    }

    @Test
    void testEncode_multipleNullCharacters() {
        String input = "\0\0\0";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {
            (byte) 0xC0, (byte) 0x80,
            (byte) 0xC0, (byte) 0x80,
            (byte) 0xC0, (byte) 0x80
        };
        assertArrayEquals(expected, result);
    }

    @Test
    void testDecode_incompleteTwoByteSequence() {
        // Two-byte sequence marker (0xC0) without continuation byte
        byte[] input = {0x61, (byte) 0xC0};
        String result = Mutf8.decode(input);
        // Should handle gracefully - the decoder breaks on incomplete sequences
        assertEquals("a", result);
    }

    @Test
    void testDecode_incompleteThreeByteSequence() {
        // Three-byte sequence marker without full data
        byte[] input = {0x61, (byte) 0xE0, 0x62};
        String result = Mutf8.decode(input);
        // Should handle gracefully
        assertTrue(result.contains("a"));
    }

    @Test
    void testEncode_longString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            sb.append("a");
        }
        String input = sb.toString();
        byte[] result = Mutf8.encode(input);
        assertEquals(1000, result.length);
        String decoded = Mutf8.decode(result);
        assertEquals(input, decoded);
    }

    @Test
    void testDecode_offsetAndLength() {
        // Create a larger byte array with MUTF-8 data in the middle
        byte[] input = {
            0x00, 0x00,  // padding
            0x68, 0x65, 0x6c, 0x6c, 0x6f,  // "hello"
            0x00, 0x00   // padding
        };
        String result = Mutf8.decode(input, 2, 5);
        assertEquals("hello", result);
    }

    @Test
    void testEncode_and_Decode_consistency() {
        // Test that encoding and decoding are consistent across various inputs
        String[] testStrings = {
            "ASCII",
            "αβγδ",  // Greek letters
            "日本語",  // Japanese
            "🎉🎊",   // Emojis (as surrogate pairs in Java)
            "Mix123ABC",
            "",  // Empty
            "a",  // Single character
        };

        for (String testString : testStrings) {
            byte[] encoded = Mutf8.encode(testString);
            String decoded = Mutf8.decode(encoded);
            assertEquals(testString, decoded,
                "Round-trip failed for: " + testString);
        }
    }

    @Test
    void testDecode_maxUnicodeValue() {
        // Test decoding of a character near the maximum valid Unicode
        // U+FFFD (replacement character) = 0xEF, 0xBF, 0xBD
        byte[] input = {(byte) 0xEF, (byte) 0xBF, (byte) 0xBD};
        String result = Mutf8.decode(input);
        assertEquals("�", result);
    }

    @Test
    void testEncode_maxUnicodeValue() {
        // Encoding the replacement character
        String input = "�";
        byte[] result = Mutf8.encode(input);
        byte[] expected = {(byte) 0xEF, (byte) 0xBF, (byte) 0xBD};
        assertArrayEquals(expected, result);
    }

    @Test
    void testEncode_nullStringParameter() {
        // Null input handling
        assertThrows(NullPointerException.class, () -> Mutf8.encode(null));
    }

    @Test
    void testDecode_nullByteArrayParameter() {
        // Null input handling
        assertThrows(NullPointerException.class, () -> Mutf8.decode(null));
    }

    @Test
    void testDecode_nullByteArrayParameterWithOffset() {
        // Null input handling with offset and length
        assertThrows(NullPointerException.class, () -> Mutf8.decode(null, 0, 5));
    }
}
