package com.jandroguard.core.dex;

/**
 * Represents an {@code encoded_value} as it appears in a DEX file's
 * {@code static_values_item} (and elsewhere).
 *
 * <p>Format reference:
 * <a href="https://source.android.com/devices/tech/dalvik/dex-format#encoded-value">
 * dalvik/dex-format#encoded-value</a>.</p>
 *
 * <p>Header byte layout:
 * <pre>
 *   bit 7..5  value_arg  (0..7)  – additional bytes (size - 1) or boolean payload
 *   bit 4..0  value_type (0..31) – one of the VALUE_* constants below
 * </pre>
 *
 * <p><b>androguard-compat numeric reads.</b>  For sized numeric value
 * types (BYTE / SHORT / CHAR / INT / LONG) the DEX spec mandates
 * sign-extension of the {@code (value_arg + 1)} payload bytes when
 * the high bit of the last payload byte is set.  androguard 4.x
 * skips that sign-extension and reads the bytes as little-endian
 * <em>unsigned</em> instead, which is observable in its decompile
 * output (e.g. {@code static final int X = -100;} comes out as
 * {@code = 156;} when d8 packed it into a single byte).  We mirror
 * that quirk on purpose so {@link com.jandroguard.JandroGuard#decompileClass}
 * stays byte-for-byte aligned with the committed parity goldens.</p>
 */
public final class EncodedValue {

    public static final int VALUE_BYTE          = 0x00;
    public static final int VALUE_SHORT         = 0x02;
    public static final int VALUE_CHAR          = 0x03;
    public static final int VALUE_INT           = 0x04;
    public static final int VALUE_LONG          = 0x06;
    public static final int VALUE_FLOAT         = 0x10;
    public static final int VALUE_DOUBLE        = 0x11;
    public static final int VALUE_METHOD_TYPE   = 0x15;
    public static final int VALUE_METHOD_HANDLE = 0x16;
    public static final int VALUE_STRING        = 0x17;
    public static final int VALUE_TYPE          = 0x18;
    public static final int VALUE_FIELD         = 0x19;
    public static final int VALUE_METHOD        = 0x1A;
    public static final int VALUE_ENUM          = 0x1B;
    public static final int VALUE_ARRAY         = 0x1C;
    public static final int VALUE_ANNOTATION    = 0x1D;
    public static final int VALUE_NULL          = 0x1E;
    public static final int VALUE_BOOLEAN       = 0x1F;

    private final int type;
    private final Object value;

    public EncodedValue(int type, Object value) {
        this.type = type;
        this.value = value;
    }

    public int getType()    { return type; }
    public Object getValue(){ return value; }

    /** Parse one encoded_value from {@code reader}'s current position. */
    public static EncodedValue parse(DexReader reader, ClassManager cm) {
        int header   = reader.readUByte();
        int type     = header & 0x1F;
        int valueArg = (header >> 5) & 0x07;
        int size     = valueArg + 1;  // for sized payloads

        switch (type) {
            case VALUE_BYTE:
            case VALUE_SHORT:
            case VALUE_CHAR:
            case VALUE_INT:
            case VALUE_LONG:
                // androguard reads payload as little-endian unsigned and
                // does NOT sign-extend; see class-level note.
                return new EncodedValue(type, readUnsignedNBytes(reader, size));

            case VALUE_FLOAT:
                // Spec: value is right-zero-extended to 4 bytes (the
                // payload bytes occupy the HIGH end of a little-endian
                // 32-bit slot).  androguard's reader matches this.
                return new EncodedValue(type,
                        Float.intBitsToFloat(
                                (int) readZeroExtendedLowBytes(reader, size, 4)));

            case VALUE_DOUBLE:
                return new EncodedValue(type,
                        Double.longBitsToDouble(
                                readZeroExtendedLowBytes(reader, size, 8)));

            case VALUE_STRING: {
                int idx = (int) readUnsignedNBytes(reader, size);
                return new EncodedValue(type, cm == null ? null : cm.getString(idx));
            }

            case VALUE_TYPE: {
                int idx = (int) readUnsignedNBytes(reader, size);
                if (cm == null) return new EncodedValue(type, null);
                String desc = safeGetType(cm, idx);
                return new EncodedValue(type, desc);
            }

            case VALUE_FIELD:
            case VALUE_METHOD:
            case VALUE_ENUM:
            case VALUE_METHOD_TYPE:
            case VALUE_METHOD_HANDLE:
                // Carry the raw index – downstream callers that care can
                // resolve it themselves.  Static-field initialisers in
                // practice rarely use these; we keep the bytes aligned
                // so subsequent values in the array still parse.
                return new EncodedValue(type,
                        (long) readUnsignedNBytes(reader, size));

            case VALUE_ARRAY:
                // Note: VALUE_ARRAY's payload is itself an encoded_array
                // with its own ULEB128 size – value_arg is unused.
                return new EncodedValue(type, EncodedArrayItem.parse(reader, cm));

            case VALUE_ANNOTATION:
                // Skip the annotation payload defensively so the array
                // walk doesn't desync.  We don't surface it.
                skipAnnotation(reader);
                return new EncodedValue(type, null);

            case VALUE_NULL:
                return new EncodedValue(type, null);

            case VALUE_BOOLEAN:
                // value_arg encodes the bool directly (0 = false, 1 = true);
                // there are no payload bytes.
                return new EncodedValue(type, valueArg != 0);

            default:
                // Unknown type – consume value_arg+1 bytes defensively to
                // keep the reader aligned for subsequent values.
                for (int i = 0; i < size; i++) reader.readUByte();
                return new EncodedValue(type, null);
        }
    }

    private static long readUnsignedNBytes(DexReader reader, int n) {
        long val = 0;
        for (int i = 0; i < n; i++) {
            val |= ((long) reader.readUByte()) << (i * 8);
        }
        return val;
    }

    /**
     * For float/double: payload occupies the HIGH bytes of a {@code total}-
     * byte little-endian slot.  We read {@code size} bytes and place them
     * at offset {@code total - size} from the LSB, leaving the low bytes
     * zero (right-zero-extension per DEX spec).
     */
    private static long readZeroExtendedLowBytes(DexReader reader, int size, int total) {
        long val = 0;
        for (int i = 0; i < size; i++) {
            val |= ((long) reader.readUByte()) << ((total - size + i) * 8);
        }
        return val;
    }

    private static String safeGetType(ClassManager cm, int idx) {
        try {
            return cm.getType(idx);
        } catch (Exception | NoClassDefFoundError e) {
            return null;
        }
    }

    private static void skipAnnotation(DexReader reader) {
        // encoded_annotation = type_idx (ULEB128) + size (ULEB128)
        //                    + size * (name_idx (ULEB128) + encoded_value)
        reader.readULEB128();           // type_idx
        int n = reader.readULEB128();   // size
        for (int i = 0; i < n; i++) {
            reader.readULEB128();       // name_idx
            parse(reader, null);        // recursively skip
        }
    }
}
