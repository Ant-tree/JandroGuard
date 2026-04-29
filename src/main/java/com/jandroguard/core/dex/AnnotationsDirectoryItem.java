package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Parses the annotations_directory_item from the DEX file.
 * Contains class annotations and per-field/method/parameter annotations.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#annotations-directory-item
 */
public class AnnotationsDirectoryItem {

    private final int classAnnotationsOff;
    private final int fieldsSize;
    private final int annotatedMethodsSize;
    private final int annotatedParametersSize;

    private List<String> classAnnotations;
    private final ClassManager cm;

    public AnnotationsDirectoryItem(DexReader reader, ClassManager cm) {
        this.cm = cm;
        this.classAnnotationsOff = reader.readInt();
        this.fieldsSize = reader.readInt();
        this.annotatedMethodsSize = reader.readInt();
        this.annotatedParametersSize = reader.readInt();

        // Skip field_annotations, method_annotations, parameter_annotations
        // (each entry is 2 ints: idx + offset)
        reader.seek(reader.position() + (fieldsSize + annotatedMethodsSize + annotatedParametersSize) * 8);
    }

    /**
     * Get the list of class-level annotation type names.
     */
    public List<String> getClassAnnotations(DexReader reader) {
        if (classAnnotations != null) return classAnnotations;
        if (classAnnotationsOff == 0) {
            classAnnotations = Collections.emptyList();
            return classAnnotations;
        }

        classAnnotations = new ArrayList<>();
        int saved = reader.position();
        reader.seek(classAnnotationsOff);

        // annotation_set_item: size + annotation_off_item[]
        int size = reader.readInt();
        int[] annotationOffsets = new int[size];
        for (int i = 0; i < size; i++) {
            annotationOffsets[i] = reader.readInt();
        }

        for (int off : annotationOffsets) {
            reader.seek(off);
            // annotation_item: visibility (1 byte) + encoded_annotation
            reader.readByte();
            // encoded_annotation: type_idx (uleb128) + size (uleb128) + elements[]
            int typeIdx = reader.readULEB128();
            String typeName = cm.getType(typeIdx);
            if (typeName != null) {
                classAnnotations.add(typeName);
            }
        }

        reader.seek(saved);
        return classAnnotations;
    }
}
