package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents an {@code encoded_array_item} (and the inline
 * {@code encoded_array} payload of a {@link EncodedValue#VALUE_ARRAY}).
 *
 * <p>Format: {@code uleb128 size; encoded_value values[size]}.</p>
 *
 * <p>Most relevant in JandroGuard via {@code class_def_item.static_values_off}
 * – the array is parallel to the class's <em>static</em> fields in
 * field-index order, and may be SHORTER than the static-field count
 * (trailing static fields whose initialiser is the type-default are
 * omitted).</p>
 *
 * <p>Format reference:
 * <a href="https://source.android.com/devices/tech/dalvik/dex-format#encoded-array-item">
 * dalvik/dex-format#encoded-array-item</a>.</p>
 */
public final class EncodedArrayItem {

    private final List<EncodedValue> values;

    public EncodedArrayItem(List<EncodedValue> values) {
        this.values = Collections.unmodifiableList(values);
    }

    public List<EncodedValue> getValues() { return values; }
    public int size() { return values.size(); }

    /** Parse one encoded_array starting at {@code reader}'s current position. */
    public static EncodedArrayItem parse(DexReader reader, ClassManager cm) {
        int size = reader.readULEB128();
        List<EncodedValue> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            out.add(EncodedValue.parse(reader, cm));
        }
        return new EncodedArrayItem(out);
    }

    /**
     * Convenience: read an encoded_array_item from the given absolute
     * offset in the DEX, restoring the reader's prior position.  Returns
     * {@code null} when {@code offset} is 0 (DEX convention for "absent").
     */
    public static EncodedArrayItem readAt(DexReader reader, ClassManager cm, int offset) {
        if (offset == 0) return null;
        int saved = reader.position();
        try {
            reader.seek(offset);
            return parse(reader, cm);
        } finally {
            reader.seek(saved);
        }
    }
}
