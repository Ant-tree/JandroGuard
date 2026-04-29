package com.jandroguard.core.dex;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.ClassAnalysis;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for DEX parsing: VMClass counts, access flags, broken DEX headers.
 * Ported from AndroGuard test_dex.py (VMClassTest and parts of InstructionTest).
 */
@DisplayName("DEX Parsing Tests")
class DexParsingTest {

    private static JandroGuard jg;
    private static Analysis dx;

    @BeforeAll
    static void setUpClass() throws IOException {
        jg = JandroGuard.fromAPK(Path.of("src/test/resources/data/APK/TestActivity.apk"));
        dx = jg.getAnalysis();
    }

    @Nested
    @DisplayName("VMClass Item Counts")
    class VMClassTests {

        @Test
        @DisplayName("Single DEX file in APK")
        void testSingleDex() {
            assertEquals(1, jg.getDexFiles().size());
        }

        @Test
        @DisplayName("ClassDefItem count = 340")
        void testClassDefItems() {
            int count = 0;
            for (DEX vm : jg.getDexFiles()) {
                count += vm.getClassCount();
            }
            assertEquals(340, count);
        }

        @Test
        @DisplayName("StringDataItem count = 4329")
        void testStringDataItems() {
            int count = 0;
            for (DEX vm : jg.getDexFiles()) {
                count += vm.getClassManager().getStringCount();
            }
            assertEquals(4329, count);
        }

        @Test
        @DisplayName("FieldIdItem count = 865")
        void testFieldIdItems() {
            int count = 0;
            for (DEX vm : jg.getDexFiles()) {
                count += vm.getClassManager().getFieldCount();
            }
            assertEquals(865, count);
        }

        @Test
        @DisplayName("MethodIdItem count = 3602")
        void testMethodIdItems() {
            int count = 0;
            for (DEX vm : jg.getDexFiles()) {
                count += vm.getClassManager().getMethodCount();
            }
            assertEquals(3602, count);
        }
    }

    @Nested
    @DisplayName("Access Flags")
    class AccessFlagsTests {

        @Test
        @DisplayName("TestLoops class is public")
        void testLoopsClassFlags() {
            assertTrue(dx.isClassPresent("Ltests/androguard/TestLoops;"));
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestLoops;");
            assertEquals(0x1, ca.getVmClass().getAccessFlags()); // public
        }

        @Test
        @DisplayName("TestIfs class is public")
        void testIfsClassFlags() {
            assertTrue(dx.isClassPresent("Ltests/androguard/TestIfs;"));
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestIfs;");
            assertEquals(0x1, ca.getVmClass().getAccessFlags()); // public
        }

        @Test
        @DisplayName("TestLoops methods have correct access flags")
        void testLoopsMethodFlags() {
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestLoops;");
            assertNotNull(ca);

            Map<String, Integer> expectedMethodFlags = new LinkedHashMap<>();
            expectedMethodFlags.put("<init>", 0x1 | 0x10000); // public | constructor
            expectedMethodFlags.put("testBreak", 0x1);
            expectedMethodFlags.put("testFor", 0x1);
            expectedMethodFlags.put("testWhile", 0x1);
            expectedMethodFlags.put("testDoWhile", 0x1);

            List<EncodedMethod> methods = ca.getVmClass().getMethods();
            for (Map.Entry<String, Integer> entry : expectedMethodFlags.entrySet()) {
                String methodName = entry.getKey();
                int expectedFlags = entry.getValue();

                Optional<EncodedMethod> found = methods.stream()
                        .filter(m -> m.getName().equals(methodName))
                        .findFirst();
                assertTrue(found.isPresent(), "Method " + methodName + " not found");
                assertEquals(expectedFlags, found.get().getAccessFlags(),
                        "Wrong access flags for " + methodName);
            }
        }

        @Test
        @DisplayName("TestLoops$Loop fields have correct access flags")
        void testLoopFieldFlags() {
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestLoops$Loop;");
            assertNotNull(ca);

            Map<String, Integer> expectedFieldFlags = new LinkedHashMap<>();
            expectedFieldFlags.put("i", 0x1 | 0x8); // public | static
            expectedFieldFlags.put("j", 0x1 | 0x8);

            List<EncodedField> fields = ca.getVmClass().getFields();
            for (Map.Entry<String, Integer> entry : expectedFieldFlags.entrySet()) {
                String fieldName = entry.getKey();
                int expectedFlags = entry.getValue();

                Optional<EncodedField> found = fields.stream()
                        .filter(f -> f.getName().equals(fieldName))
                        .findFirst();
                assertTrue(found.isPresent(), "Field " + fieldName + " not found");
                assertEquals(expectedFlags, found.get().getAccessFlags(),
                        "Wrong access flags for field " + fieldName);
            }
        }

        @Test
        @DisplayName("TestIfs methods have correct access flags")
        void testIfsMethodFlags() {
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestIfs;");
            assertNotNull(ca);

            // testIF should be public | static = 0x9
            List<EncodedMethod> methods = ca.getVmClass().getMethods();
            Optional<EncodedMethod> testIF = methods.stream()
                    .filter(m -> m.getName().equals("testIF"))
                    .findFirst();
            assertTrue(testIF.isPresent());
            assertEquals(0x1 | 0x8, testIF.get().getAccessFlags()); // public | static
        }

        @Test
        @DisplayName("TestIfs fields are private")
        void testIfsFieldFlags() {
            ClassAnalysis ca = dx.getClassAnalysis("Ltests/androguard/TestIfs;");
            assertNotNull(ca);

            List<EncodedField> fields = ca.getVmClass().getFields();
            for (String fieldName : new String[]{"P", "Q", "R", "S"}) {
                Optional<EncodedField> found = fields.stream()
                        .filter(f -> f.getName().equals(fieldName))
                        .findFirst();
                assertTrue(found.isPresent(), "Field " + fieldName + " not found");
                assertEquals(0x2, found.get().getAccessFlags(),
                        "Field " + fieldName + " should be private");
            }
        }
    }

    @Nested
    @DisplayName("Broken DEX Headers")
    class BrokenDexTests {

        @Test
        @DisplayName("Reject too-small header")
        void testTooSmallHeader() {
            assertThrows(Exception.class, () ->
                    new DEX(new byte[]{0, 0, 0, 0, 0, 0, 0, 0}));
        }

        @Test
        @DisplayName("Parse minimal valid DEX")
        void testMinimalDex() {
            byte[] data = hexToBytes(
                    "6465780A30333500460A4882696E76616C6964696E76616C6964696E76616C69" +
                    "7000000070000000785634120000000000000000000000000000000000000000" +
                    "0000000000000000000000000000000000000000000000000000000000000000" +
                    "00000000000000000000000000000000");
            assertDoesNotThrow(() -> new DEX(data));
        }
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return data;
    }
}
