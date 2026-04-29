package com.jandroguard.decompiler.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for access flags formatting methods.
 * Tests getAccessClass, getAccessMethod, and getAccessField methods.
 */
class AccessFlagsTest {

    // ===== getAccessClass Tests =====

    @Test
    void testGetAccessClass() {
        // Test single flag: public
        String publicOnly = DecompilerUtil.getAccessClass(0x0001);
        assertTrue(publicOnly.contains("public"));

        // Test combined flags: public + final
        String publicFinal = DecompilerUtil.getAccessClass(0x0011);
        assertTrue(publicFinal.contains("public"));
        assertTrue(publicFinal.contains("final"));

        // Test combined flags: public + abstract
        String publicAbstract = DecompilerUtil.getAccessClass(0x0401);
        assertTrue(publicAbstract.contains("public"));
        assertTrue(publicAbstract.contains("abstract"));

        // Test combined flags: public + enum
        String publicEnum = DecompilerUtil.getAccessClass(0x4001);
        assertTrue(publicEnum.contains("public"));
        assertTrue(publicEnum.contains("enum"));
    }

    // ===== getAccessMethod Tests =====

    @Test
    void testGetAccessMethod() {
        // Test single flag: public
        String publicOnly = DecompilerUtil.getAccessMethod(0x0001);
        assertTrue(publicOnly.contains("public"));

        // Test combined flags: public + static
        String publicStatic = DecompilerUtil.getAccessMethod(0x0009);
        assertTrue(publicStatic.contains("public"));
        assertTrue(publicStatic.contains("static"));

        // Test combined flags: public + final
        String publicFinal = DecompilerUtil.getAccessMethod(0x0011);
        assertTrue(publicFinal.contains("public"));
        assertTrue(publicFinal.contains("final"));

        // Test combined flags: public + constructor
        String publicConstructor = DecompilerUtil.getAccessMethod(0x10001);
        assertTrue(publicConstructor.contains("public"));
        assertTrue(publicConstructor.contains("constructor"));

        // Test single flag: private
        String privateOnly = DecompilerUtil.getAccessMethod(0x0002);
        assertTrue(privateOnly.contains("private"));

        // Test single flag: protected
        String protectedOnly = DecompilerUtil.getAccessMethod(0x0004);
        assertTrue(protectedOnly.contains("protected"));
    }

    // ===== getAccessField Tests =====

    @Test
    void testGetAccessField() {
        // Test combined flags: public + static
        String publicStatic = DecompilerUtil.getAccessField(0x0009);
        assertTrue(publicStatic.contains("public"));
        assertTrue(publicStatic.contains("static"));

        // Test combined flags: private + final
        String privateFinal = DecompilerUtil.getAccessField(0x0012);
        assertTrue(privateFinal.contains("private"));
        assertTrue(privateFinal.contains("final"));

        // Test combined flags: public + volatile
        String publicVolatile = DecompilerUtil.getAccessField(0x0041);
        assertTrue(publicVolatile.contains("public"));
        assertTrue(publicVolatile.contains("volatile"));
    }
}
