package com.jandroguard.core.dex;

/**
 * Represents a proto_id_item in the DEX file.
 * Defines a method prototype: return type and parameter types.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#proto-id-item
 */
public class ProtoIdItem {

    private int offset;
    private int shortyIdx;        // index into string_ids
    private int returnTypeIdx;    // index into type_ids
    private int parametersOff;    // offset to type_list, or 0

    public ProtoIdItem(DexReader reader) {
        this.offset = reader.position();
        this.shortyIdx = reader.readInt();
        this.returnTypeIdx = reader.readInt();
        this.parametersOff = reader.readInt();
    }

    /** Index into string_ids for the short-form descriptor string */
    public int getShortyIdx() { return shortyIdx; }

    /** Index into type_ids for the return type */
    public int getReturnTypeIdx() { return returnTypeIdx; }

    /** Offset to the type_list for parameters, or 0 if no parameters */
    public int getParametersOff() { return parametersOff; }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 12;
}
