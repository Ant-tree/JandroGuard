package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py CastExpression}.
 *
 * <p>Type-conversion unary expression.  Unlike {@link UnaryExpression}
 * it pins {@link #getType} to the cast's target type rather than
 * inheriting from its operand.</p>
 */
public class CastExpression extends UnaryExpression {

    public String clsdesc;

    public CastExpression(String op, String atype, IRForm arg) {
        super(op, arg, atype);
        this.clsdesc = atype;
    }

    @Override public boolean isConst() {
        return var_map.get(arg).isConst();
    }

    @Override public String getType() { return type; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(arg).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitCast(op, var_map.get(arg));
    }

    @Override public String toString() {
        return "CAST_" + op + "(" + var_map.get(arg) + ")";
    }
}
