package com.jandroguard.core.dex;

/**
 * Represents an encoded_field in a DEX file's class_data_item.
 * Fields are encoded using index diffs and access flags in ULEB128.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#encoded-field-format
 */
public class EncodedField {

    private final ClassManager cm;
    private final int offset;
    private final int fieldIdxDiff;
    private final int accessFlags;

    private int fieldIdx;

    // Lazily resolved
    private String className;
    private String name;
    private String descriptor; // field type
    private String accessFlagsString;
    private boolean loaded;

    // Optional static init value
    private Object initValue;

    public EncodedField(DexReader reader, ClassManager cm) {
        this.cm = cm;
        this.offset = reader.position();
        this.fieldIdxDiff = reader.readULEB128();
        this.accessFlags = reader.readULEB128();
        this.loaded = false;
    }

    /**
     * Adjust the absolute field index (accumulated from diffs).
     */
    public void adjustIdx(int previousIdx) {
        this.fieldIdx = fieldIdxDiff + previousIdx;
    }

    private void load() {
        if (loaded) return;

        FieldIdItem field = cm.getField(fieldIdx);
        if (field != null) {
            this.className = field.getClassName();
            this.name = field.getName();
            this.descriptor = field.getTypeName();
        } else {
            this.className = "UNKNOWN";
            this.name = "UNKNOWN";
            this.descriptor = "UNKNOWN";
        }
        loaded = true;
    }

    // --- Getters ---

    public int getFieldIdxDiff() { return fieldIdxDiff; }
    public int getFieldIdx() { return fieldIdx; }
    public int getAccessFlags() { return accessFlags; }

    public String getClassName() {
        if (!loaded) load();
        return className;
    }

    public String getName() {
        if (!loaded) load();
        return name;
    }

    /**
     * Rename this field (in-memory only).
     */
    public void setName(String newName) {
        if (!loaded) load();
        this.name = newName;
    }

    public String getDescriptor() {
        if (!loaded) load();
        return descriptor;
    }

    public String getAccessFlagsString() {
        if (accessFlagsString == null) {
            if (accessFlags == 0) {
                accessFlagsString = "";
            } else {
                accessFlagsString = AccessFlags.formatFlags(accessFlags);
                if (accessFlagsString.isEmpty()) {
                    accessFlagsString = String.format("0x%06x", accessFlags);
                }
            }
        }
        return accessFlagsString;
    }

    public Object getInitValue() { return initValue; }
    public void setInitValue(Object value) { this.initValue = value; }

    public int getOffset() { return offset; }

    @Override
    public String toString() {
        return String.format("%s->%s %s [%s]",
                getClassName(), getName(), getDescriptor(), getAccessFlagsString());
    }
}
