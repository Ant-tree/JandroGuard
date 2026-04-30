package com.jandroguard.decompiler;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.dex.ClassDefItem;
import com.jandroguard.core.dex.DEX;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the decompiler (DvClass, DvMethod).
 * Ported from AndroGuard test_decompiler.py.
 */
@DisplayName("Decompiler Tests")
class DecompilerTest {

    private byte[] loadResource(String path) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "Resource not found: " + path);
            return is.readAllBytes();
        }
    }

    @Test
    @DisplayName("Simplification - Test.dex expression simplification")
    void testSimplification() throws IOException {
        byte[] data = loadResource("data/APK/Test.dex");
        JandroGuard jg = JandroGuard.fromDEX(data);

        DEX d = jg.getDexFiles().get(0);
        ClassDefItem[] classes = d.getClasses();
        assertEquals(1, classes.length, "Test.dex should have exactly 1 class");

        ClassAnalysis ca = jg.findClass(classes[0].getName());
        assertNotNull(ca);

        String source = jg.decompileClass(ca);
        assertNotNull(source, "Decompiled source should not be null");

        // M2 milestone: class skeleton + constructor name + return.
        // Full expression simplification (the `((23 - p3) | ((p3 + 66) & 26))`
        // form) is M3's job and tracked by DecompileGoldenParityTest.
        assertTrue(source.contains(" class LTest"),
                "Decompiled source should declare the class header");
        assertTrue(source.contains("Test()"),
                "Decompiled source should declare the default constructor");
        assertTrue(source.contains("public int aTestMethod(int p3)"),
                "Decompiled source should declare aTestMethod with the right signature");
        assertTrue(source.contains("return"),
                "Decompiled source should at least contain a return");
    }

    @Test
    @DisplayName("Arrays - FillArrays.dex array initializer decompilation")
    void testArrays() throws IOException {
        byte[] data = loadResource("data/APK/FillArrays.dex");
        JandroGuard jg = JandroGuard.fromDEX(data);

        DEX d = jg.getDexFiles().get(0);
        ClassDefItem[] classes = d.getClasses();
        assertEquals(1, classes.length, "FillArrays.dex should have exactly 1 class");

        ClassAnalysis ca = jg.findClass(classes[0].getName());
        assertNotNull(ca);

        String source = jg.decompileClass(ca);
        assertNotNull(source, "Decompiled source should not be null");

        // M2 milestone: structural skeleton.  The literal `{20, 30, 40, 50}`
        // initializer comes out of the M5 fill-array-data lowering and is
        // tracked separately by DecompileGoldenParityTest.
        assertTrue(source.contains(" class LFillArrays"),
                "Decompiled source should declare the class header");
        assertTrue(source.contains("someArrays()"),
                "Decompiled source should declare the someArrays method");
    }

    @Test
    @DisplayName("Decompile all methods in AnalysisTest.dex")
    void testDecompileAllMethods() throws IOException {
        byte[] data = loadResource("data/APK/AnalysisTest.dex");
        JandroGuard jg = JandroGuard.fromDEX(data);
        Analysis dx = jg.getAnalysis();

        for (ClassAnalysis ca : dx.getInternalClasses()) {
            for (MethodAnalysis ma : ca.getMethods()) {
                if (!ma.isExternal()) {
                    String source = jg.decompileMethod(ma);
                    assertNotNull(source, "Method " + ma.getName() + " should decompile");
                }
            }
        }
    }

    @Test
    @DisplayName("Decompile method AST produces valid structure")
    void testDecompileMethodAST() throws IOException {
        byte[] data = loadResource("data/APK/AnalysisTest.dex");
        JandroGuard jg = JandroGuard.fromDEX(data);
        Analysis dx = jg.getAnalysis();

        for (ClassAnalysis ca : dx.getInternalClasses()) {
            for (MethodAnalysis ma : ca.getMethods()) {
                if (!ma.isExternal()) {
                    Map<String, Object> ast = jg.decompileMethodAST(ma);
                    // AST may be null for abstract/native methods, but should work for concrete
                    if (ast != null) {
                        assertTrue(ast.containsKey("body"),
                                "AST for " + ma.getName() + " should have 'body' key");
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Decompile entire class from classes.dex")
    void testDecompileClass() throws IOException {
        byte[] data = loadResource("data/APK/classes.dex");
        JandroGuard jg = JandroGuard.fromDEX(data);

        ClassAnalysis testActivity = jg.findClass("Ltests/androguard/TestActivity;");
        assertNotNull(testActivity);

        String source = jg.decompileClass(testActivity);
        assertNotNull(source, "Class decompilation should produce output");
        assertFalse(source.isEmpty(), "Decompiled source should not be empty");
    }
}
