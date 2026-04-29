package com.jandroguard.core.dex;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for BytecodeUtil.getPackageClassName.
 * Ported from AndroGuard test_misc.py testClassNameFormatting.
 */
@DisplayName("BytecodeUtil Tests")
class BytecodeUtilTest {

    @Test
    @DisplayName("Standard class name: Ljava/lang/Object;")
    void testStandardClassName() {
        assertArrayEquals(new String[]{"java.lang", "Object"},
                BytecodeUtil.getPackageClassName("Ljava/lang/Object;"));
    }

    @Test
    @DisplayName("Array class name: [Ljava/lang/Object;")
    void testArrayClassName() {
        assertArrayEquals(new String[]{"java.lang", "Object"},
                BytecodeUtil.getPackageClassName("[Ljava/lang/Object;"));
    }

    @Test
    @DisplayName("Multi-dimensional array: [[Ljava/lang/Object;")
    void testMultiDimArrayClassName() {
        assertArrayEquals(new String[]{"java.lang", "Object"},
                BytecodeUtil.getPackageClassName("[[Ljava/lang/Object;"));
    }

    @Test
    @DisplayName("Many array dimensions")
    void testManyArrayDimensions() {
        assertArrayEquals(new String[]{"java.lang", "Object"},
                BytecodeUtil.getPackageClassName("[[[[[[[[[[[[[[[[[[[[[[[Ljava/lang/Object;"));
    }

    @Test
    @DisplayName("Many array dimensions with no package")
    void testManyArrayDimensionsNoPackage() {
        assertArrayEquals(new String[]{"", "Object"},
                BytecodeUtil.getPackageClassName("[[[[[[[[[[[[[[[[[[[[[[[LObject;"));
    }

    @Test
    @DisplayName("No package: LFoobar;")
    void testNoPackage() {
        assertArrayEquals(new String[]{"", "Foobar"},
                BytecodeUtil.getPackageClassName("LFoobar;"));
    }

    @Test
    @DisplayName("Long package name")
    void testLongPackageName() {
        assertArrayEquals(
                new String[]{"sdflkjdsklfjsdkjfklsdjfkljsdkflsd", "shdfjksdhkjfhsdkjfsh"},
                BytecodeUtil.getPackageClassName("Lsdflkjdsklfjsdkjfklsdjfkljsdkflsd/shdfjksdhkjfhsdkjfsh;"));
    }

    @Test
    @DisplayName("Empty class and package: L;")
    void testEmptyClassAndPackage() {
        assertArrayEquals(new String[]{"", ""},
                BytecodeUtil.getPackageClassName("L;"));
    }

    @Test
    @DisplayName("Reject plain name without L prefix and ; suffix")
    void testRejectPlainName() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("Foobar"));
    }

    @Test
    @DisplayName("Reject dotted name")
    void testRejectDottedName() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("java.lang.Object"));
    }

    @Test
    @DisplayName("Reject name with dots and L prefix but no proper format")
    void testRejectBadFormat1() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("LOLjava.lang.Object"));
    }

    @Test
    @DisplayName("Reject array with dots")
    void testRejectBadFormat2() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("[[LOLjava.lang.Object"));
    }

    @Test
    @DisplayName("Reject dotted with semicolon but no L")
    void testRejectDottedWithSemicolon() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("java.lang.Object;"));
    }

    @Test
    @DisplayName("Reject array dotted with semicolon")
    void testRejectArrayDottedWithSemicolon() {
        assertThrows(IllegalArgumentException.class, () ->
                BytecodeUtil.getPackageClassName("[java.lang.Object;"));
    }
}
