package com.jandroguard.core.dex;

/**
 * Represents a type_id_item in the DEX file.
 * Each type ID references a string descriptor.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#type-id-item
 */
public class TypeIdItem {

    private int offset;
    private int descriptorIdx;

    public TypeIdItem(DexReader reader) {
        this.offset = reader.position();
        this.descriptorIdx = reader.readInt();
    }

    /** Index into the string_ids list for the descriptor of this type */
    public int getDescriptorIdx() { return descriptorIdx; }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 4;
}
