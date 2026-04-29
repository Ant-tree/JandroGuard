package com.jandroguard.core.dex;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JUnit 5 test suite for DEX instruction parsing.
 * Tests the Instruction class's ability to decode and parse various Dalvik bytecode instructions
 * according to their format specifications.
 */
@DisplayName("DEX Instruction Parsing Tests")
class InstructionTest {

    private ClassManager classManager;

    @BeforeEach
    void setUp() {
        // Create a minimal ClassManager mock for testing
        classManager = new ClassManager(null) {
            @Override
            public String getString(int idx) {
                return "test_string_" + idx;
            }

            @Override
            public String getType(int idx) {
                return "Ltest/Type" + idx + ";";
            }
        };
    }

    @Nested
    @DisplayName("F10x Format Tests")
    class F10xFormatTests {

        @Test
        @DisplayName("testNOP: bytecode [0x00, 0x00] → name=nop, opValue=0x00")
        void testNOP() {
            byte[] bytecode = {0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x00, insn.getOpValue(), "Opcode value should be 0x00");
            assertEquals("nop", insn.getName(), "Instruction name should be 'nop'");
            assertEquals(2, insn.getLength(), "Instruction length should be 2 bytes");
            assertEquals(DalvikOpcodes.Format.F10x, insn.getFormat(), "Format should be F10x");
            assertArrayEquals(new int[]{}, insn.getRegisters(), "NOP should have no registers");
        }

        @Test
        @DisplayName("testReturnVoid: bytecode [0x0E, 0x00] → name=return-void")
        void testReturnVoid() {
            byte[] bytecode = {0x0E, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x0E, insn.getOpValue());
            assertEquals("return-void", insn.getName());
            assertTrue(insn.isExit(), "Return-void should be an exit instruction");
        }
    }

    @Nested
    @DisplayName("F11n Format Tests (const/4)")
    class F11nFormatTests {

        @Test
        @DisplayName("testConst4_Register0Literal0: [0x12, 0x00] → register=0, literal=0")
        void testConst4_Register0Literal0() {
            byte[] bytecode = {0x12, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x12, insn.getOpValue());
            assertEquals("const/4", insn.getName());
            assertEquals(DalvikOpcodes.Format.F11n, insn.getFormat());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(0, insn.getLiteral(), "Literal should be 0");
        }

        @Test
        @DisplayName("testConst4_Register3Literal1: [0x12, 0x13] → register=3, literal=1")
        void testConst4_Register3Literal1() {
            byte[] bytecode = {0x12, 0x13};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x12, insn.getOpValue());
            assertEquals("const/4", insn.getName());
            assertArrayEquals(new int[]{3}, insn.getRegisters(), "Register should be 3");
            assertEquals(1, insn.getLiteral(), "Literal should be 1");
        }

        @Test
        @DisplayName("testConst4_Register0LiteralMinus1: [0x12, 0xF0] → register=0, literal=-1")
        void testConst4_Register0LiteralMinus1() {
            byte[] bytecode = {0x12, (byte) 0xF0};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x12, insn.getOpValue());
            assertEquals("const/4", insn.getName());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(-1, insn.getLiteral(), "Literal should be -1 (sign-extended nibble)");
        }

        @Test
        @DisplayName("testConst4_Register7LiteralMinus8: [0x12, 0x87] → register=7, literal=-8")
        void testConst4_Register7LiteralMinus8() {
            byte[] bytecode = {0x12, (byte) 0x87};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x12, insn.getOpValue());
            assertArrayEquals(new int[]{7}, insn.getRegisters(), "Register should be 7");
            assertEquals(-8, insn.getLiteral(), "Literal should be -8");
        }
    }

    @Nested
    @DisplayName("F21h Format Tests (const/high16)")
    class F21hFormatTests {

        @Test
        @DisplayName("testConstHigh16: [0x15, 0x00, 0x42, 0x11] → literal=0x11420000")
        void testConstHigh16() {
            byte[] bytecode = {0x15, 0x00, 0x42, 0x11};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x15, insn.getOpValue());
            assertEquals("const/high16", insn.getName());
            assertEquals(DalvikOpcodes.Format.F21h, insn.getFormat());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(0x11420000L, insn.getLiteral(), "Literal should be 0x11420000");
        }

        @Test
        @DisplayName("testConstHigh16_Register5: [0x15, 0x05, 0xAB, 0xCD] → register=5, literal=0xCDAB0000")
        void testConstHigh16_Register5() {
            byte[] bytecode = {0x15, 0x05, (byte) 0xAB, (byte) 0xCD};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x15, insn.getOpValue());
            assertArrayEquals(new int[]{5}, insn.getRegisters(), "Register should be 5");
            assertEquals(0xCDAB0000L, insn.getLiteral(), "Literal should be 0xCDAB0000");
        }
    }

    @Nested
    @DisplayName("F21s Format Tests (const/16)")
    class F21sFormatTests {

        @Test
        @DisplayName("testConst16_Register1Literal14: [0x13, 0x01, 0x0E, 0x00] → register=1, literal=14")
        void testConst16_Register1Literal14() {
            byte[] bytecode = {0x13, 0x01, 0x0E, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x13, insn.getOpValue());
            assertEquals("const/16", insn.getName());
            assertEquals(DalvikOpcodes.Format.F21s, insn.getFormat());
            assertArrayEquals(new int[]{1}, insn.getRegisters(), "Register should be 1");
            assertEquals(14, insn.getLiteral(), "Literal should be 14");
        }

        @Test
        @DisplayName("testConst16_Register2LiteralMinus1000: [0x13, 0x02, 0x18, 0xFC] → register=2, literal=-1000")
        void testConst16_Register2LiteralMinus1000() {
            byte[] bytecode = {0x13, 0x02, 0x18, (byte) 0xFC};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x13, insn.getOpValue());
            assertEquals("const/16", insn.getName());
            assertArrayEquals(new int[]{2}, insn.getRegisters(), "Register should be 2");
            assertEquals(-1000, insn.getLiteral(), "Literal should be -1000");
        }

        @Test
        @DisplayName("testConst16_Negative: [0x13, 0x03, 0xFF, 0xFF] → register=3, literal=-1")
        void testConst16_Negative() {
            byte[] bytecode = {0x13, 0x03, (byte) 0xFF, (byte) 0xFF};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x13, insn.getOpValue());
            assertArrayEquals(new int[]{3}, insn.getRegisters(), "Register should be 3");
            assertEquals(-1, insn.getLiteral(), "Literal should be -1");
        }
    }

    @Nested
    @DisplayName("F31i Format Tests (const)")
    class F31iFormatTests {

        @Test
        @DisplayName("testConst32Bit: [0x14, 0x00, 0xFF, 0xFF, 0xFF, 0x1F] → literal=0x1FFFFFFF")
        void testConst32Bit() {
            byte[] bytecode = {0x14, 0x00, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x1F};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x14, insn.getOpValue());
            assertEquals("const", insn.getName());
            assertEquals(DalvikOpcodes.Format.F31i, insn.getFormat());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(0x1FFFFFFFL, insn.getLiteral(), "Literal should be 0x1FFFFFFF");
        }

        @Test
        @DisplayName("testConst32Bit_Register10: [0x14, 0x0A, 0x34, 0x12, 0x00, 0x00] → register=10, literal=0x1234")
        void testConst32Bit_Register10() {
            byte[] bytecode = {0x14, 0x0A, 0x34, 0x12, 0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x14, insn.getOpValue());
            assertEquals("const", insn.getName());
            assertArrayEquals(new int[]{10}, insn.getRegisters(), "Register should be 10");
            assertEquals(0x1234L, insn.getLiteral(), "Literal should be 0x1234");
        }

        @Test
        @DisplayName("testConst32Bit_NegativeValue: [0x14, 0x00, 0xFF, 0xFF, 0xFF, 0xFF] → literal=-1")
        void testConst32Bit_NegativeValue() {
            byte[] bytecode = {0x14, 0x00, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x14, insn.getOpValue());
            assertEquals("const", insn.getName());
            assertEquals(-1L, insn.getLiteral(), "Literal should be -1");
        }
    }

    @Nested
    @DisplayName("F51l Format Tests (const-wide)")
    class F51lFormatTests {

        @Test
        @DisplayName("testConstWide_Zero: [0x18, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00] → literal=0")
        void testConstWide_Zero() {
            byte[] bytecode = {0x18, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x18, insn.getOpValue());
            assertEquals("const-wide", insn.getName());
            assertEquals(DalvikOpcodes.Format.F51l, insn.getFormat());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(0L, insn.getLiteral(), "Literal should be 0");
        }

        @Test
        @DisplayName("testConstWide_LargeValue: [0x18, 0x00, 0x12, 0x34, 0x56, 0x78, 0x90, 0x12, 0x34, 0x70] → literal=0x7034129078563412L")
        void testConstWide_LargeValue() {
            byte[] bytecode = {0x18, 0x00, 0x12, 0x34, 0x56, 0x78, (byte) 0x90, 0x12, 0x34, 0x70};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x18, insn.getOpValue());
            assertEquals("const-wide", insn.getName());
            assertArrayEquals(new int[]{0}, insn.getRegisters(), "Register should be 0");
            assertEquals(0x7034129078563412L, insn.getLiteral(), "Literal should be 0x7034129078563412L");
        }

        @Test
        @DisplayName("testConstWide_Register7_AllBits: [0x18, 0x07, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF] → register=7, literal=-1L")
        void testConstWide_Register7_AllBits() {
            byte[] bytecode = {0x18, 0x07, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                    (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x18, insn.getOpValue());
            assertEquals("const-wide", insn.getName());
            assertArrayEquals(new int[]{7}, insn.getRegisters(), "Register should be 7");
            assertEquals(-1L, insn.getLiteral(), "Literal should be -1L");
        }

        @Test
        @DisplayName("testConstWide_Register15_PositiveValue: [0x18, 0x0F, 0x00, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00] → register=15, literal=0x1000L")
        void testConstWide_Register15_PositiveValue() {
            byte[] bytecode = {0x18, 0x0F, 0x00, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            assertEquals(0x18, insn.getOpValue());
            assertEquals("const-wide", insn.getName());
            assertArrayEquals(new int[]{15}, insn.getRegisters(), "Register should be 15");
            assertEquals(0x1000L, insn.getLiteral(), "Literal should be 0x1000L");
        }
    }

    @Nested
    @DisplayName("DalvikOpcodes Mapping Tests")
    class DalvikOpcodesTests {

        @Test
        @DisplayName("testOpcodeMapping_NOP: opcode 0x00 maps to nop in F10x format")
        void testOpcodeMapping_NOP() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x00);
            assertNotNull(info, "Opcode 0x00 should be registered");
            assertEquals("nop", info.name);
            assertEquals(DalvikOpcodes.Format.F10x, info.format);
            assertNull(info.kind, "NOP should have no kind");
        }

        @Test
        @DisplayName("testOpcodeMapping_Const4: opcode 0x12 maps to const/4 in F11n format")
        void testOpcodeMapping_Const4() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x12);
            assertNotNull(info, "Opcode 0x12 should be registered");
            assertEquals("const/4", info.name);
            assertEquals(DalvikOpcodes.Format.F11n, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_Const16: opcode 0x13 maps to const/16 in F21s format")
        void testOpcodeMapping_Const16() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x13);
            assertNotNull(info, "Opcode 0x13 should be registered");
            assertEquals("const/16", info.name);
            assertEquals(DalvikOpcodes.Format.F21s, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_Const: opcode 0x14 maps to const in F31i format")
        void testOpcodeMapping_Const() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x14);
            assertNotNull(info, "Opcode 0x14 should be registered");
            assertEquals("const", info.name);
            assertEquals(DalvikOpcodes.Format.F31i, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_ConstHigh16: opcode 0x15 maps to const/high16 in F21h format")
        void testOpcodeMapping_ConstHigh16() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x15);
            assertNotNull(info, "Opcode 0x15 should be registered");
            assertEquals("const/high16", info.name);
            assertEquals(DalvikOpcodes.Format.F21h, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_ConstWide: opcode 0x18 maps to const-wide in F51l format")
        void testOpcodeMapping_ConstWide() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x18);
            assertNotNull(info, "Opcode 0x18 should be registered");
            assertEquals("const-wide", info.name);
            assertEquals(DalvikOpcodes.Format.F51l, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_ReturnVoid: opcode 0x0E maps to return-void with exit semantics")
        void testOpcodeMapping_ReturnVoid() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x0E);
            assertNotNull(info, "Opcode 0x0E should be registered");
            assertEquals("return-void", info.name);
            assertEquals(DalvikOpcodes.Format.F10x, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_Move: opcode 0x01 maps to move in F12x format")
        void testOpcodeMapping_Move() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x01);
            assertNotNull(info, "Opcode 0x01 should be registered");
            assertEquals("move", info.name);
            assertEquals(DalvikOpcodes.Format.F12x, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_UnusedOpcode: opcode 0x3E is marked as unused")
        void testOpcodeMapping_UnusedOpcode() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x3E);
            assertNotNull(info, "Opcode 0x3E should be registered");
            assertEquals("unused", info.name);
            assertEquals(DalvikOpcodes.Format.F00x, info.format);
        }

        @Test
        @DisplayName("testOpcodeMapping_StringReference: opcode 0x1A (const-string) has STRING kind")
        void testOpcodeMapping_StringReference() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x1A);
            assertNotNull(info, "Opcode 0x1A should be registered");
            assertEquals("const-string", info.name);
            assertEquals(Kind.STRING, info.kind);
        }

        @Test
        @DisplayName("testOpcodeMapping_TypeReference: opcode 0x1C (const-class) has TYPE kind")
        void testOpcodeMapping_TypeReference() {
            DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(0x1C);
            assertNotNull(info, "Opcode 0x1C should be registered");
            assertEquals("const-class", info.name);
            assertEquals(Kind.TYPE, info.kind);
        }

        @Test
        @DisplayName("testIsValid_ValidOpcodes: returns true for valid opcodes")
        void testIsValid_ValidOpcodes() {
            assertTrue(DalvikOpcodes.isValid(0x00), "0x00 (nop) should be valid");
            assertTrue(DalvikOpcodes.isValid(0x12), "0x12 (const/4) should be valid");
            assertTrue(DalvikOpcodes.isValid(0x1A), "0x1A (const-string) should be valid");
        }

        @Test
        @DisplayName("testIsValid_InvalidOpcodes: returns false for unused opcodes")
        void testIsValid_InvalidOpcodes() {
            assertFalse(DalvikOpcodes.isValid(0x3E), "0x3E (unused) should be invalid");
            assertFalse(DalvikOpcodes.isValid(0x73), "0x73 (unused) should be invalid");
        }
    }

    @Nested
    @DisplayName("Error Handling Tests")
    class ErrorHandlingTests {

        @Test
        @DisplayName("testInvalidOpcodeThrowsException: invalid opcode 0xFF throws InvalidInstructionException")
        void testInvalidOpcodeThrowsException() {
            // 0x3E is an unused opcode
            byte[] bytecode = {0x3E, 0x00};

            assertThrows(InvalidInstructionException.class,
                    () -> Instruction.decode(classManager, bytecode, 0),
                    "Decoding unused opcode should throw InvalidInstructionException");
        }

        @Test
        @DisplayName("testTruncatedInstructionThrowsException: instruction truncated beyond buffer")
        void testTruncatedInstructionThrowsException() {
            // F51l (const-wide) requires 10 bytes but we only provide 4
            byte[] bytecode = {0x18, 0x00, 0x34, 0x12};

            assertThrows(InvalidInstructionException.class,
                    () -> Instruction.decode(classManager, bytecode, 0),
                    "Decoding truncated instruction should throw InvalidInstructionException");
        }

        @Test
        @DisplayName("testOffsetOutOfBounds: offset beyond bytecode length throws exception")
        void testOffsetOutOfBounds() {
            byte[] bytecode = {0x00, 0x00};

            assertThrows(InvalidInstructionException.class,
                    () -> Instruction.decode(classManager, bytecode, 10),
                    "Decoding at offset beyond buffer should throw InvalidInstructionException");
        }
    }

    @Nested
    @DisplayName("Instruction Properties Tests")
    class InstructionPropertiesTests {

        @Test
        @DisplayName("testInstructionLength_F10x: F10x instructions are 2 bytes")
        void testInstructionLength_F10x() {
            byte[] bytecode = {0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);
            assertEquals(2, insn.getLength());
        }

        @Test
        @DisplayName("testInstructionLength_F21s: F21s instructions are 4 bytes")
        void testInstructionLength_F21s() {
            byte[] bytecode = {0x13, 0x01, 0x0E, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);
            assertEquals(4, insn.getLength());
        }

        @Test
        @DisplayName("testInstructionLength_F51l: F51l instructions are 10 bytes")
        void testInstructionLength_F51l() {
            byte[] bytecode = {0x18, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);
            assertEquals(10, insn.getLength());
        }

        @Test
        @DisplayName("testRawBytesPreservation: raw bytes are properly captured")
        void testRawBytesPreservation() {
            byte[] bytecode = {0x12, (byte) 0xF0};
            Instruction insn = Instruction.decode(classManager, bytecode, 0);

            byte[] raw = insn.getRawBytes();
            assertNotNull(raw);
            assertEquals(2, raw.length);
            assertEquals(0x12, raw[0]);
            assertEquals((byte) 0xF0, raw[1]);
        }

        @Test
        @DisplayName("testIsBranch: correctly identifies branch instructions")
        void testIsBranch() {
            // goto (0x28)
            byte[] gotoBytecode = {0x28, 0x00};
            Instruction gotoInsn = Instruction.decode(classManager, gotoBytecode, 0);
            assertTrue(gotoInsn.isBranch(), "goto should be a branch instruction");

            // nop (0x00)
            byte[] nopBytecode = {0x00, 0x00};
            Instruction nopInsn = Instruction.decode(classManager, nopBytecode, 0);
            assertFalse(nopInsn.isBranch(), "nop should not be a branch instruction");
        }

        @Test
        @DisplayName("testIsExit: correctly identifies exit instructions")
        void testIsExit() {
            // return-void (0x0E)
            byte[] returnBytecode = {0x0E, 0x00};
            Instruction returnInsn = Instruction.decode(classManager, returnBytecode, 0);
            assertTrue(returnInsn.isExit(), "return-void should be an exit instruction");

            // nop (0x00)
            byte[] nopBytecode = {0x00, 0x00};
            Instruction nopInsn = Instruction.decode(classManager, nopBytecode, 0);
            assertFalse(nopInsn.isExit(), "nop should not be an exit instruction");
        }
    }
}
