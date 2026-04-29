package com.jandroguard.core.dex;

import com.jandroguard.core.mutf8.Mutf8;

/**
 * Represents a string_data_item in the DEX file.
 * Contains the actual MUTF-8 encoded string data.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#string-data-item
 */
public class StringDataItem {

    private int offset;
    private int utf16Size;
    private byte[] rawData;
    private String decodedString;

    /**
     * Parse a string_data_item from the reader at the current position.
     */
    public StringDataItem(DexReader reader) {
        this.offset = reader.position();
        this.utf16Size = reader.readULEB128();
        this.rawData = reader.readNullTerminatedBytes();

        try {
            this.decodedString = Mutf8.decode(rawData);
        } catch (Exception e) {
            // Fallback for malformed MUTF-8
            this.decodedString = new String(rawData, java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    public int getUtf16Size() { return utf16Size; }
    public byte[] getRawData() { return rawData; }
    public String getString() { return decodedString; }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    @Override
    public String toString() {
        return decodedString;
    }
}
