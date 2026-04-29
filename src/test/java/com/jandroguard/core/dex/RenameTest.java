package com.jandroguard.core.dex;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for method/field/class rename functionality.
 * Ported from AndroGuard test_rename.py.
 */
@DisplayName("Rename Tests")
class RenameTest {

    private byte[] loadResource(String path) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "Resource not found: " + path);
            return is.readAllBytes();
        }
    }

    @Test
    @DisplayName("Rename an encoded method")
    void testMethodRename() throws IOException {
        byte[] data = loadResource("data/APK/classes.dex");
        DEX d = new DEX(data);

        List<EncodedMethod> methods = d.getEncodedMethod("testDouble");
        assertEquals(1, methods.size(), "Should find exactly one method named 'testDouble'");

        EncodedMethod meth = methods.get(0);
        ClassDefItem clas = d.getClass(meth.getClassName());
        assertNotNull(clas);

        assertEquals("testDouble", meth.getName());
        assertTrue(clas.getMethods().stream().anyMatch(m -> m.getName().equals("testDouble")));

        // Rename
        meth.setName("blablaMyMethod");

        assertEquals("blablaMyMethod", meth.getName());
        assertTrue(clas.getMethods().stream().anyMatch(m -> m.getName().equals("blablaMyMethod")));
        assertFalse(clas.getMethods().stream().anyMatch(m -> m.getName().equals("testDouble")));
    }

    @Test
    @DisplayName("Rename an encoded field")
    void testFieldRename() throws IOException {
        byte[] data = loadResource("data/APK/classes.dex");
        DEX d = new DEX(data);

        List<EncodedField> fields = d.getEncodedField("FLAG_REGISTER_CONTENT_OBSERVER");
        assertEquals(1, fields.size(), "Should find exactly one field");

        EncodedField field = fields.get(0);
        assertEquals("FLAG_REGISTER_CONTENT_OBSERVER", field.getName());

        field.setName("FLAG_REGISTER_CONTENT_OBSERVER_RENAMED");
        assertEquals("FLAG_REGISTER_CONTENT_OBSERVER_RENAMED", field.getName());
    }

    @Test
    @DisplayName("Rename a class")
    void testClassRename() throws IOException {
        byte[] data = loadResource("data/APK/classes.dex");
        DEX d = new DEX(data);

        ClassDefItem clazz = d.getClass("LTestDefaultPackage;");
        assertNotNull(clazz);
        assertEquals("LTestDefaultPackage;", clazz.getName());

        clazz.setName("LMySuperDefaultPackage;");
        assertEquals("LMySuperDefaultPackage;", clazz.getName());
    }
}
