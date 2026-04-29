package com.jandroguard.core.dex;

/**
 * Enumeration used for the operand type of opcodes.
 */
public final class Operand {
    public static final int REGISTER = 0;
    public static final int LITERAL = 1;
    public static final int RAW = 2;
    public static final int OFFSET = 3;
    /**
     * KIND is used in combination with {@link Kind} values.
     * The actual operand kind = KIND + Kind.getValue().
     */
    public static final int KIND = 0x100;

    private Operand() {}

    /**
     * Check if the given operand type includes a Kind reference.
     */
    public static boolean isKind(int operandType) {
        return (operandType & KIND) != 0;
    }

    /**
     * Extract the Kind value from a combined operand type.
     */
    public static Kind extractKind(int operandType) {
        return Kind.fromValue(operandType & ~KIND);
    }
}
