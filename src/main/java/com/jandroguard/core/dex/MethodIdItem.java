package com.jandroguard.core.dex;

/**
 * Represents a method_id_item in the DEX file.
 * Defines a method by its class, prototype, and name.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#method-id-item
 */
public class MethodIdItem {

    private int offset;
    private int classIdx;   // index into type_ids (ushort)
    private int protoIdx;   // index into proto_ids (ushort)
    private int nameIdx;    // index into string_ids (uint)

    // Resolved values
    private String className;
    private String name;
    private String descriptor;
    private String protoString;

    public MethodIdItem(DexReader reader) {
        this.offset = reader.position();
        this.classIdx = reader.readUShort();
        this.protoIdx = reader.readUShort();
        this.nameIdx = reader.readInt();
    }

    /**
     * Resolve method names from the class manager.
     */
    public void resolve(ClassManager cm) {
        this.className = cm.getType(classIdx);
        this.name = cm.getString(nameIdx);

        // Build descriptor from proto
        ProtoIdItem proto = cm.getProtoRaw(protoIdx);
        if (proto != null) {
            String returnType = cm.getType(proto.getReturnTypeIdx());
            String params = cm.getProtoParamsString(protoIdx);
            this.descriptor = "(" + params + ")" + returnType;
            this.protoString = cm.getString(proto.getShortyIdx());
        } else {
            this.descriptor = "()V";
            this.protoString = "V";
        }
    }

    /** Index into type_ids for the defining class */
    public int getClassIdx() { return classIdx; }
    /** Index into proto_ids for the method prototype */
    public int getProtoIdx() { return protoIdx; }
    /** Index into string_ids for the method name */
    public int getNameIdx() { return nameIdx; }

    public String getClassName() { return className; }
    public String getName() { return name; }
    public String getDescriptor() { return descriptor; }
    public String getProto() { return protoString; }

    /**
     * Get a triple [className, name, descriptor].
     */
    public String[] getTriple() {
        return new String[]{className, name, descriptor};
    }

    /**
     * Get a list-style representation: [className, name, descriptor].
     */
    public String[] getList() {
        return new String[]{className, name, descriptor};
    }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 8;

    @Override
    public String toString() {
        return String.format("%s->%s%s", className, name, descriptor);
    }
}
