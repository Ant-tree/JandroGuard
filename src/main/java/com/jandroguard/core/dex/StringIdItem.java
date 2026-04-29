package com.jandroguard.core.dex;

/**
 * Represents a string_id_item in the DEX file.
 * Points to a StringDataItem by offset.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#string-id-item
 */
public class StringIdItem {

    private int offset;
    private int stringDataOff;

    public StringIdItem(DexReader reader) {
        this.offset = reader.position();
        this.stringDataOff = reader.readInt();
    }

    public int getStringDataOff() { return stringDataOff; }
    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 4;
}
