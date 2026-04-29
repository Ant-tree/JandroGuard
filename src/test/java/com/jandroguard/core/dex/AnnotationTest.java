package com.jandroguard.core.dex;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for annotation parsing.
 * Ported from AndroGuard test_annotations.py.
 */
@DisplayName("Annotation Tests")
class AnnotationTest {

    private byte[] loadResource(String path) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "Resource not found: " + path);
            return is.readAllBytes();
        }
    }

    @Test
    @DisplayName("Class annotations are parsed correctly")
    void testAnnotation() throws IOException {
        byte[] data = loadResource("data/APK/Annotation_classes.dex");
        DEX d = new DEX(data);

        ClassDefItem clazz = d.getClass(
                "Landroid/support/v4/widget/SlidingPaneLayout$SlidingPanelLayoutImplJB;");
        assertNotNull(clazz, "Class should exist in DEX");

        List<String> annotations = clazz.getAnnotations();
        assertNotNull(annotations);
        assertTrue(annotations.contains("Landroid/support/annotation/RequiresApi;"),
                "Should contain @RequiresApi annotation, got: " + annotations);
    }
}
