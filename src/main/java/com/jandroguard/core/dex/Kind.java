package com.jandroguard.core.dex;

/**
 * Enum used to determine the kind of argument inside a Dalvik instruction.
 * It is used to reference the actual item instead of the reference index
 * from the ClassManager when disassembling the bytecode.
 */
public enum Kind {
    /** Indicates a method reference */
    METH(0),
    /** Indicates that opcode argument is a string index */
    STRING(1),
    /** Indicates a field reference */
    FIELD(2),
    /** Indicates a type reference */
    TYPE(3),
    /** Indicates a prototype reference */
    PROTO(9),
    /** Indicates method reference and proto reference (invoke-polymorphic) */
    METH_PROTO(10),
    /** Indicates call site item */
    CALL_SITE(11),

    VARIES(4),
    INLINE_METHOD(5),
    VTABLE_OFFSET(6),
    FIELD_OFFSET(7),
    RAW_STRING(8);

    private final int value;

    Kind(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }

    public static Kind fromValue(int value) {
        for (Kind k : values()) {
            if (k.value == value) {
                return k;
            }
        }
        throw new IllegalArgumentException("Unknown Kind value: " + value);
    }
}
