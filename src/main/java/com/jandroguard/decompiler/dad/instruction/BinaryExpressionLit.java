package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * BinaryExpressionLit}.
 *
 * <p>A binary expression with a literal operand – the result type
 * is hard-coded to {@code "I"}, mirroring upstream.</p>
 */
public class BinaryExpressionLit extends BinaryExpression {

    public BinaryExpressionLit(String op, IRForm arg1, IRForm arg2) {
        super(op, arg1, arg2, "I");
    }
}
