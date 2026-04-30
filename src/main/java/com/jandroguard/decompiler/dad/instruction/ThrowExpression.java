package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ThrowExpression}.  Visit dispatches to {@code visit_throw}.
 */
public class ThrowExpression extends RefExpression {

    public ThrowExpression(IRForm ref) {
        super(ref);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitThrow(var_map.get(ref));
    }

    @Override public String toString() {
        return "Throw " + var_map.get(ref);
    }
}
