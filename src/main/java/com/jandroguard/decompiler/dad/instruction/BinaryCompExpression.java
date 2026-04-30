package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * BinaryCompExpression}.
 *
 * <p>A binary comparison ({@code cmp-long}, {@code cmpl-float}, etc.).
 * Same shape as {@link BinaryExpression} but visits as a conditional
 * expression on the writer side.</p>
 */
public class BinaryCompExpression extends BinaryExpression {

    public BinaryCompExpression(String op, IRForm arg1, IRForm arg2, String _type) {
        super(op, arg1, arg2, _type);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitCondExpression(op, var_map.get(arg1), var_map.get(arg2));
    }
}
