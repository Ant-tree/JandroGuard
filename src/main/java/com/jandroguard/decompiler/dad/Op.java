package com.jandroguard.decompiler.dad;

/**
 * 1:1 port of {@code androguard/decompiler/opcode_ins.py Op}.
 *
 * <p>Operator string constants used across {@code BinaryExpression},
 * {@code BinaryExpressionLit}, {@code UnaryExpression},
 * {@code CastExpression}, and {@code ConditionalExpression}.  Names
 * (and their string values) match the Python class verbatim so the
 * tokens that flow through {@code visit_binary_expression} / etc.
 * produce identical writer output.</p>
 *
 * <p>The shift operators have the same string ({@code <<} / {@code >>})
 * for both int and long flavours – upstream relies on the producing
 * IR's type to know which mask ({@code 0x1f} or {@code 0x3f}) the
 * writer should apply.</p>
 */
public final class Op {

    private Op() {}

    public static final String CMP = "cmp";
    public static final String ADD = "+";
    public static final String SUB = "-";
    public static final String MUL = "*";
    public static final String DIV = "/";
    public static final String MOD = "%";
    public static final String AND = "&";
    public static final String OR  = "|";
    public static final String XOR = "^";
    public static final String EQUAL   = "==";
    public static final String NEQUAL  = "!=";
    public static final String GREATER = ">";
    public static final String LOWER   = "<";
    public static final String GEQUAL  = ">=";
    public static final String LEQUAL  = "<=";
    public static final String NEG = "-";
    public static final String NOT = "~";
    public static final String INTSHL  = "<<"; // '(%s << ( %s & 0x1f ))'
    public static final String INTSHR  = ">>"; // '(%s >> ( %s & 0x1f ))'
    public static final String LONGSHL = "<<"; // '(%s << ( %s & 0x3f ))'
    public static final String LONGSHR = ">>"; // '(%s >> ( %s & 0x3f ))'
}
