package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

// AssignExpression: kept import java.util.List for getUsedVars return.

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py AssignExpression}.
 *
 * <p>An assignment {@code lhs = rhs}.  When constructed with a non-null
 * {@code lhs}, registers it in {@code var_map} and propagates {@code rhs}'s
 * type onto it.</p>
 */
public class AssignExpression extends IRForm {

    public Object lhs;   // identifier (lhs.v) or null
    public IRForm rhs;

    public AssignExpression(IRForm lhs, IRForm rhs) {
        super();
        if (lhs != null) {
            Object key = lhs.getV();
            this.lhs = key;
            this.var_map.put(key, lhs);
            lhs.setType(rhs.getType());
        } else {
            this.lhs = null;
        }
        this.rhs = rhs;
    }

    @Override public boolean isPropagable()   { return rhs.isPropagable(); }
    @Override public boolean isCall()         { return rhs.isCall(); }
    @Override public boolean hasSideEffect()  { return rhs.hasSideEffect(); }

    /** Python returns the rhs IRForm directly (overrides base's empty list). */
    @Override public Object getRhs() { return rhs; }

    @Override public Object getLhs() { return lhs; }

    @Override public List<Object> getUsedVars() { return rhs.getUsedVars(); }

    @Override public void removeDefinedVar() { this.lhs = null; }

    @Override public void replace(Object old, Object _new) {
        rhs.replace(old, _new);
    }

    @Override public void replaceLhs(Object _new) {
        Variable v = (Variable) _new;
        this.lhs = v.v;
        this.var_map.put(v.v, v);
    }

    @Override public void replaceVar(Object old, Object _new) {
        rhs.replaceVar(old, _new);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitAssign(var_map.get(lhs), rhs);
    }

    @Override public String toString() {
        return "ASSIGN(" + var_map.get(lhs) + ", " + rhs + ")";
    }
}
