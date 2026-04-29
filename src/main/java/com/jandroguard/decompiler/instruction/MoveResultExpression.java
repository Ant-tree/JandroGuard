package com.jandroguard.decompiler.instruction;

public class MoveResultExpression extends MoveExpression {
    public MoveResultExpression(IRForm lhs, IRForm rhs) {
        super(lhs, rhs);
    }

    @Override
    public boolean isPropagable() {
        IRForm r = varMap.get(this.rhs);
        return r != null && r.isPropagable();
    }

    @Override
    public boolean hasSideEffect() {
        IRForm r = varMap.get(this.rhs);
        return r != null && r.hasSideEffect();
    }

    @Override public String toString() { return varMap.get(lhs) + " = " + varMap.get(rhs); }
}
