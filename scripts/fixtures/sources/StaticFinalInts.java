// Tier-4 synthetic fixture: static final field constant initializers.
//
// Intent: catch DAD-pipeline regressions in DEX static_values parsing.
// All `static final <primitive> = <constant>;` declarations are
// compile-time constants that javac records in a ConstantValue
// attribute and d8 packs into the per-class encoded_array_item at
// class_def_item.static_values_off.  Without that array being parsed
// and dispatched into EncodedField.setInitValue(), the writer
// emits the field WITHOUT its initializer – which is exactly the
// pattern the corpus run surfaced on every Android R$attr / R$style
// class (9 lines matched out of 350-550 expected).
//
// Pattern coverage:
//
//   RES_ID_*     – Android resource-ID-shaped int (top bit set);
//                  the most common case in real R classes.
//   SMALL_INT    – plain non-zero positive int.
//   ZERO         – the zero-value (encoded_value's value_arg
//                  short-circuit edge case).
//   NEGATIVE_INT – negative int (sign-extension path).
//   BIG_LONG     – wide-type initializer (8-byte VALUE_LONG).
//   FLAG         – VALUE_BOOLEAN (value_arg-encoded, no value bytes).
//   TAG          – VALUE_STRING (string-pool index).
//   ONE_BYTE     – VALUE_BYTE.
//   SHORT_VAL    – VALUE_SHORT.
//
// Top-level class with no package, matching the existing fixture
// style (golden filename matches simple class name).
public final class StaticFinalInts {

    public static final int     RES_ID_1     = 0x7f0a0001;
    public static final int     RES_ID_2     = 0x7f0a0002;
    public static final int     RES_ID_3     = 0x01010001;
    public static final int     SMALL_INT    = 42;
    public static final int     ZERO         = 0;
    public static final int     NEGATIVE_INT = -100;
    public static final long    BIG_LONG     = 0x123456789ABCDEFL;
    public static final boolean FLAG         = true;
    public static final String  TAG          = "MyClass";
    public static final byte    ONE_BYTE     = (byte) 0x7F;
    public static final short   SHORT_VAL    = 100;
}
