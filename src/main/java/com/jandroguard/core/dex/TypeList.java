package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a type_list in the DEX file.
 * A list of type indices, used for method parameter lists and interface lists.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#type-list
 */
public class TypeList {

    private int offset;
    private int size;
    private List<Integer> typeIndices;

    public TypeList(DexReader reader) {
        this.offset = reader.position();
        this.size = reader.readInt();
        this.typeIndices = new ArrayList<>(size);

        for (int i = 0; i < size; i++) {
            typeIndices.add(reader.readUShort());
        }
    }

    /**
     * Create an empty type list.
     */
    public TypeList() {
        this.offset = 0;
        this.size = 0;
        this.typeIndices = new ArrayList<>();
    }

    public int getSize() { return size; }
    public List<Integer> getTypeIndices() { return typeIndices; }

    /**
     * Get the type strings resolved through the class manager.
     */
    public List<String> getTypeStrings(ClassManager cm) {
        List<String> result = new ArrayList<>(size);
        for (int idx : typeIndices) {
            result.add(cm.getType(idx));
        }
        return result;
    }

    /**
     * Get a concatenated string of all types (for method descriptors).
     */
    public String toDescriptorString(ClassManager cm) {
        StringBuilder sb = new StringBuilder();
        for (int idx : typeIndices) {
            sb.append(cm.getType(idx));
        }
        return sb.toString();
    }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }
}
