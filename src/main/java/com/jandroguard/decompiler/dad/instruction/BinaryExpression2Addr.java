package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * BinaryExpression2Addr}.
 *
 * <p>The 2-addr Dalvik form of a binary operation: destination
 * register equals source-1 register.  Behaves identically to
 * {@link BinaryExpression}; kept as a distinct type so opcode
 * lowering can preserve the original Dalvik flavour.</p>
 */
public class BinaryExpression2Addr extends BinaryExpression {

    public BinaryExpression2Addr(String op, IRForm dest, IRForm arg, String _type) {
        super(op, dest, arg, _type);
    }
}
