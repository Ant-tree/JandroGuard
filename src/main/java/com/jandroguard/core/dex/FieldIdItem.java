package com.jandroguard.core.dex;

/**
 * Represents a field_id_item in the DEX file.
 * Defines a field by its class, type, and name.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#field-id-item
 */
public class FieldIdItem {

    private int offset;
    private int classIdx;    // index into type_ids (ushort)
    private int typeIdx;     // index into type_ids (ushort)
    private int nameIdx;     // index into string_ids (uint)

    // Resolved values (populated after all pools are loaded)
    private String className;
    private String typeName;
    private String name;

    public FieldIdItem(DexReader reader) {
        this.offset = reader.position();
        this.classIdx = reader.readUShort();
        this.typeIdx = reader.readUShort();
        this.nameIdx = reader.readInt();
    }

    /**
     * Resolve the field names from the class manager.
     */
    public void resolve(ClassManager cm) {
        this.className = cm.getType(classIdx);
        this.typeName = cm.getType(typeIdx);
        this.name = cm.getString(nameIdx);
    }

    /** Index into type_ids for the defining class */
    public int getClassIdx() { return classIdx; }
    /** Index into type_ids for the field type */
    public int getTypeIdx() { return typeIdx; }
    /** Index into string_ids for the field name */
    public int getNameIdx() { return nameIdx; }

    public String getClassName() { return className; }
    public String getTypeName() { return typeName; }
    public String getName() { return name; }

    /**
     * Get the field descriptor in the form "type name".
     */
    public String getDescriptor() { return typeName; }

    /**
     * Get a list-style representation: [className, typeName, name].
     */
    public String[] getList() {
        return new String[]{className, typeName, name};
    }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 8;

    @Override
    public String toString() {
        return String.format("%s->%s %s", className, name, typeName);
    }
}
