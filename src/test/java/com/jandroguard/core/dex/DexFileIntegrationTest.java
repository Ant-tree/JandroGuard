package com.jandroguard.core.dex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for DEX file parsing.
 * Uses real DEX files from the test resources directory.
 *
 * These tests verify functional equivalence with the Python AndroGuard library
 * by checking that the Java parser produces the same structural output for
 * identical DEX file inputs.
 */
@DisplayName("DEX File Integration Tests")
class DexFileIntegrationTest {

    private static final String TEST_DATA_PATH = "/data/APK/";

    /**
     * Load a test resource file as a byte array.
     */
    private static byte[] loadTestResource(String filename) throws IOException {
        try (InputStream is = DexFileIntegrationTest.class.getResourceAsStream(TEST_DATA_PATH + filename)) {
            if (is == null) {
                throw new IOException("Test resource not found: " + TEST_DATA_PATH + filename);
            }
            return is.readAllBytes();
        }
    }

    @Nested
    @DisplayName("StringTests.dex - Multi-language String Parsing")
    class StringTestsDex {

        /**
         * Python equivalent (test_strings.py :: testDex):
         * Verifies that all expected strings are present in the DEX file's string pool.
         * This tests MUTF-8 decoding of diverse Unicode content end-to-end.
         */
        @Test
        @DisplayName("Parse StringTests.dex and verify multilingual strings")
        void testMultilingualStrings() throws IOException {
            byte[] data = loadTestResource("StringTests.dex");
            DEX dex = new DEX(data);

            List<String> allStrings = dex.getStrings();
            Set<String> stringSet = new HashSet<>(allStrings);

            // Python test_strings.py expected strings:
            assertTrue(stringSet.contains("this is a quite normal string"),
                "Should contain normal ASCII string");

            // Korean
            assertTrue(allStrings.stream().anyMatch(s -> s.contains("온라인 도구를 사용하여")),
                "Should contain Korean string");

            // Japanese
            assertTrue(allStrings.stream().anyMatch(s -> s.contains("オンラインツールを使用して")),
                "Should contain Japanese string");

            // Chinese
            assertTrue(allStrings.stream().anyMatch(s -> s.contains("使用在線工具將字符串翻譯為中文")),
                "Should contain Chinese string");

            // Russian
            assertTrue(allStrings.stream().anyMatch(s -> s.contains("перевод строки на русский")),
                "Should contain Russian string");

            // Check mark character
            assertTrue(allStrings.stream().anyMatch(s -> s.contains("✓")),
                "Should contain check mark character (U+2713)");
        }
    }

    @Nested
    @DisplayName("Test.dex - Basic Structure")
    class TestDex {

        @Test
        @DisplayName("Parse Test.dex and verify DEX magic number in raw bytes")
        void testDexMagicNumber() throws IOException {
            byte[] data = loadTestResource("Test.dex");

            // DEX magic: "dex\n035\0"
            assertEquals('d', (char) data[0]);
            assertEquals('e', (char) data[1]);
            assertEquals('x', (char) data[2]);
            assertEquals('\n', (char) data[3]);
        }

        @Test
        @DisplayName("Parse Test.dex and verify class definitions exist")
        void testClassDefinitionsPresent() throws IOException {
            byte[] data = loadTestResource("Test.dex");
            DEX dex = new DEX(data);

            assertTrue(dex.getClassCount() > 0,
                "Test.dex should contain at least one class definition");
            assertNotNull(dex.getClasses(), "getClasses() should not return null");
        }

        @Test
        @DisplayName("Parse Test.dex and verify header fields are valid")
        void testHeaderFields() throws IOException {
            byte[] data = loadTestResource("Test.dex");
            DEX dex = new DEX(data);

            HeaderItem header = dex.getHeader();
            assertNotNull(header, "Header should not be null");
            assertTrue(header.getStringIdsSize() > 0, "Should have string IDs");
            assertTrue(header.getTypeIdsSize() > 0, "Should have type IDs");
            assertEquals(data.length, header.getFileSize(), "File size in header should match data length");
        }
    }

    @Nested
    @DisplayName("AnalysisTest.dex - Analysis Structure")
    class AnalysisTestDex {

        @Test
        @DisplayName("Parse AnalysisTest.dex and verify string/method counts")
        void testParsingCounts() throws IOException {
            byte[] data = loadTestResource("AnalysisTest.dex");
            DEX dex = new DEX(data);

            HeaderItem header = dex.getHeader();
            assertTrue(header.getMethodIdsSize() > 0,
                "AnalysisTest.dex should contain method IDs");
            assertTrue(header.getStringIdsSize() > 0,
                "AnalysisTest.dex should contain strings");
            assertTrue(dex.getClassCount() > 0,
                "AnalysisTest.dex should contain classes");
        }

        @Test
        @DisplayName("Verify all class names are valid descriptors")
        void testClassNameFormat() throws IOException {
            byte[] data = loadTestResource("AnalysisTest.dex");
            DEX dex = new DEX(data);

            for (String name : dex.getClassNames()) {
                assertTrue(name.startsWith("L") && name.endsWith(";"),
                    "Class name should be in Dalvik descriptor format: " + name);
            }
        }
    }

    @Nested
    @DisplayName("classes.dex - Large File Parsing")
    class ClassesDex {

        @Test
        @DisplayName("Parse classes.dex and verify it handles larger files")
        void testLargeFileParsing() throws IOException {
            byte[] data = loadTestResource("classes.dex");
            DEX dex = new DEX(data);

            // classes.dex from Python tests should have substantial content
            assertTrue(dex.getClassCount() > 10,
                "classes.dex should contain many class definitions");
            assertTrue(dex.getStrings().size() > 100,
                "classes.dex should contain many strings");
        }
    }

    @Nested
    @DisplayName("Instruction Linear Sweep Tests")
    class LinearSweepTests {

        /**
         * Python equivalent (test_dex.py :: testLinearSweep):
         * Input: b"\x00\x00\x00\x00\x00\x00\x0e\x00"
         * Expected: nop, nop, nop, return-void - all F10x format, 2 bytes each
         */
        @Test
        @DisplayName("Linear sweep: nop nop nop return-void")
        void testLinearSweep_NopSequence() {
            byte[] bytecode = {0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x0E, 0x00};
            ClassManager cm = new ClassManager(null);

            List<Instruction> instructions = new ArrayList<>();
            int offset = 0;
            while (offset < bytecode.length) {
                Instruction insn = Instruction.decode(cm, bytecode, offset);
                instructions.add(insn);
                offset += insn.getLength();
            }

            assertEquals(4, instructions.size(), "Should decode 4 instructions");
            assertEquals("nop", instructions.get(0).getName());
            assertEquals("nop", instructions.get(1).getName());
            assertEquals("nop", instructions.get(2).getName());
            assertEquals("return-void", instructions.get(3).getName());

            for (Instruction insn : instructions) {
                assertEquals(2, insn.getLength(), "All F10x instructions should be 2 bytes");
            }
            assertEquals(bytecode.length, offset, "Should consume all bytecode");
        }

        /**
         * Python equivalent (test_dex.py :: testLinearSweepStrings):
         * Tests sequential decoding of const-string instructions.
         */
        @Test
        @DisplayName("Linear sweep: const-string sequence")
        void testLinearSweep_ConstStringSequence() {
            // Two const-string instructions: 0x1A = const-string (F21c, 4 bytes)
            // const-string v0, string@15 → [0x1A, 0x00, 0x0F, 0x00]
            // const-string v1, string@0  → [0x1A, 0x01, 0x00, 0x00]
            // return-void               → [0x0E, 0x00]
            byte[] bytecode = {
                0x1A, 0x00, 0x0F, 0x00,
                0x1A, 0x01, 0x00, 0x00,
                0x0E, 0x00
            };
            ClassManager cm = new ClassManager(null);

            List<Instruction> instructions = new ArrayList<>();
            int offset = 0;
            while (offset < bytecode.length) {
                Instruction insn = Instruction.decode(cm, bytecode, offset);
                instructions.add(insn);
                offset += insn.getLength();
            }

            assertEquals(3, instructions.size(), "Should decode 3 instructions");
            assertEquals("const-string", instructions.get(0).getName());
            assertEquals("const-string", instructions.get(1).getName());
            assertEquals("return-void", instructions.get(2).getName());

            assertEquals(4, instructions.get(0).getLength());
            assertEquals(4, instructions.get(1).getLength());
            assertEquals(2, instructions.get(2).getLength());
            assertEquals(bytecode.length, offset, "Should consume all bytecode");
        }
    }

    @Nested
    @DisplayName("DEX Header Validation Tests")
    class HeaderValidationTests {

        /**
         * Python equivalent (test_dex.py :: testBrokenDex):
         * Verifies that invalid/broken DEX files throw appropriate exceptions.
         */
        @Test
        @DisplayName("Too small file throws exception")
        void testTooSmallFile() {
            byte[] tooSmall = new byte[8];
            assertThrows(Exception.class, () -> new DEX(tooSmall),
                "Should throw exception for files smaller than DEX header size");
        }

        @Test
        @DisplayName("Wrong magic number throws exception")
        void testWrongMagic() {
            byte[] wrongMagic = new byte[112];
            wrongMagic[0] = 'P';
            wrongMagic[1] = 'K';
            assertThrows(Exception.class, () -> new DEX(wrongMagic),
                "Should throw exception for non-DEX file (wrong magic)");
        }
    }
}
