package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a class_data_item in the DEX file.
 * Contains all fields and methods of a class.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#class-data-item
 */
public class ClassDataItem {

    private int offset;
    private int staticFieldsSize;
    private int instanceFieldsSize;
    private int directMethodsSize;
    private int virtualMethodsSize;

    private List<EncodedField> staticFields;
    private List<EncodedField> instanceFields;
    private List<EncodedMethod> directMethods;
    private List<EncodedMethod> virtualMethods;

    public ClassDataItem(DexReader reader, ClassManager cm) {
        this.offset = reader.position();

        this.staticFieldsSize = reader.readULEB128();
        this.instanceFieldsSize = reader.readULEB128();
        this.directMethodsSize = reader.readULEB128();
        this.virtualMethodsSize = reader.readULEB128();

        // Parse static fields
        this.staticFields = parseFields(reader, cm, staticFieldsSize);

        // Parse instance fields
        this.instanceFields = parseFields(reader, cm, instanceFieldsSize);

        // Parse direct methods
        this.directMethods = parseMethods(reader, cm, directMethodsSize);

        // Parse virtual methods
        this.virtualMethods = parseMethods(reader, cm, virtualMethodsSize);
    }

    private static List<EncodedField> parseFields(DexReader reader, ClassManager cm, int count) {
        List<EncodedField> fields = new ArrayList<>(count);
        int prevIdx = 0;
        for (int i = 0; i < count; i++) {
            EncodedField ef = new EncodedField(reader, cm);
            ef.adjustIdx(prevIdx);
            prevIdx = ef.getFieldIdx();
            fields.add(ef);
        }
        return fields;
    }

    private static List<EncodedMethod> parseMethods(DexReader reader, ClassManager cm, int count) {
        List<EncodedMethod> methods = new ArrayList<>(count);
        int prevIdx = 0;
        for (int i = 0; i < count; i++) {
            EncodedMethod em = new EncodedMethod(reader, cm);
            em.adjustIdx(prevIdx);
            prevIdx = em.getMethodIdx();
            methods.add(em);
        }
        return methods;
    }

    // --- Getters ---

    public int getStaticFieldsSize() { return staticFieldsSize; }
    public int getInstanceFieldsSize() { return instanceFieldsSize; }
    public int getDirectMethodsSize() { return directMethodsSize; }
    public int getVirtualMethodsSize() { return virtualMethodsSize; }

    public List<EncodedField> getStaticFields() { return staticFields; }
    public List<EncodedField> getInstanceFields() { return instanceFields; }
    public List<EncodedMethod> getDirectMethods() { return directMethods; }
    public List<EncodedMethod> getVirtualMethods() { return virtualMethods; }

    /**
     * Get all fields (static + instance).
     */
    public List<EncodedField> getFields() {
        List<EncodedField> all = new ArrayList<>(staticFieldsSize + instanceFieldsSize);
        all.addAll(staticFields);
        all.addAll(instanceFields);
        return all;
    }

    /**
     * Get all methods (direct + virtual).
     */
    public List<EncodedMethod> getMethods() {
        List<EncodedMethod> all = new ArrayList<>(directMethodsSize + virtualMethodsSize);
        all.addAll(directMethods);
        all.addAll(virtualMethods);
        return all;
    }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }
}
