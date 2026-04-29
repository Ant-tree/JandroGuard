package com.jandroguard.decompiler.util;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for DecompilerUtil class.
 * Tests type descriptor parsing and type size calculations.
 */
class DecompilerUtilTest {

    // ===== getType Tests =====

    @Test
    void testGetType_primitives() {
        assertEquals("void", DecompilerUtil.getType("V"));
        assertEquals("boolean", DecompilerUtil.getType("Z"));
        assertEquals("byte", DecompilerUtil.getType("B"));
        assertEquals("short", DecompilerUtil.getType("S"));
        assertEquals("char", DecompilerUtil.getType("C"));
        assertEquals("int", DecompilerUtil.getType("I"));
        assertEquals("long", DecompilerUtil.getType("J"));
        assertEquals("float", DecompilerUtil.getType("F"));
        assertEquals("double", DecompilerUtil.getType("D"));
    }

    @Test
    void testGetType_objects() {
        assertEquals("com.example.MyClass", DecompilerUtil.getType("Lcom/example/MyClass;"));
        assertEquals("java.lang.String", DecompilerUtil.getType("Ljava/lang/String;"));
        assertEquals("java.util.List", DecompilerUtil.getType("Ljava/util/List;"));
    }

    @Test
    void testGetType_arrays() {
        assertEquals("int[]", DecompilerUtil.getType("[I"));
        assertEquals("int[][]", DecompilerUtil.getType("[[I"));
        assertEquals("java.lang.String[]", DecompilerUtil.getType("[Ljava/lang/String;"));
        assertEquals("java.lang.Object[][]", DecompilerUtil.getType("[[Ljava/lang/Object;"));
    }

    @Test
    void testGetType_edgeCases() {
        assertEquals("void", DecompilerUtil.getType(null));
        assertEquals("void", DecompilerUtil.getType(""));
    }

    // ===== getParamsType Tests =====

    @Test
    void testGetParamsType() {
        // Test with two parameters: int and char
        List<String> params1 = DecompilerUtil.getParamsType("(IC)V");
        assertEquals(2, params1.size());
        assertEquals("int", params1.get(0));
        assertEquals("char", params1.get(1));

        // Test with String and int parameters
        List<String> params2 = DecompilerUtil.getParamsType("(Ljava/lang/String;I)Z");
        assertEquals(2, params2.size());
        assertEquals("java.lang.String", params2.get(0));
        assertEquals("int", params2.get(1));

        // Test with no parameters
        List<String> params3 = DecompilerUtil.getParamsType("()V");
        assertEquals(0, params3.size());

        // Test with long and double parameters
        List<String> params4 = DecompilerUtil.getParamsType("(JD)V");
        assertEquals(2, params4.size());
        assertEquals("long", params4.get(0));
        assertEquals("double", params4.get(1));

        // Test with array parameters
        List<String> params5 = DecompilerUtil.getParamsType("([I[Ljava/lang/String;)V");
        assertEquals(2, params5.size());
        assertEquals("int[]", params5.get(0));
        assertEquals("java.lang.String[]", params5.get(1));
    }

    // ===== getTypeSize Tests =====

    @Test
    void testGetTypeSize() {
        // Single-slot types
        assertEquals(1, DecompilerUtil.getTypeSize("I"));
        assertEquals(1, DecompilerUtil.getTypeSize("F"));
        assertEquals(1, DecompilerUtil.getTypeSize("Z"));

        // Double-slot types (long and double)
        assertEquals(2, DecompilerUtil.getTypeSize("J"));
        assertEquals(2, DecompilerUtil.getTypeSize("D"));

        // Array types (references, always size 1)
        assertEquals(1, DecompilerUtil.getTypeSize("[J"));

        // Edge cases
        assertEquals(1, DecompilerUtil.getTypeSize(null));
        assertEquals(1, DecompilerUtil.getTypeSize(""));
    }
}
