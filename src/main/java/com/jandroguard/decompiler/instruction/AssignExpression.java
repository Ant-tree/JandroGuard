package com.jandroguard.decompiler.instruction;

import java.util.*;

public class AssignExpression extends IRForm {
    private Object lhs;
    private IRForm rhs;

    public AssignExpression(IRForm lhsVar, IRForm rhs) {
        this.rhs = rhs;
        if (lhsVar != null && lhsVar instanceof Variable) {
            Variable v = (Variable) lhsVar;
            this.lhs = v.value();
            this.varMap.put(v.value(), lhsVar);
            v.setType(rhs.getType());
        } else {
            this.lhs = null;
        }
    }

    @Override public boolean isPropagable() { return rhs.isPropagable(); }
    @Override public boolean isCall() { return rhs.isCall(); }
    @Override public boolean hasSideEffect() { return rhs.hasSideEffect(); }
    @Override public IRForm getRhs() { return rhs; }
    @Override public Object getLhs() { return lhs; }
    @Override public List<Object> getUsedVars() { return rhs.getUsedVars(); }
    @Override public void removeDefinedVar() { this.lhs = null; }

    @Override
    public void replace(Object old, IRForm newForm) { rhs.replace(old, newForm); }

    @Override
    public void replaceLhs(IRForm newForm) {
        if (newForm instanceof Variable) {
            Variable v = (Variable) newForm;
            this.lhs = v.value();
            this.varMap.put(v.value(), newForm);
        }
    }

    @Override
    public void replaceVar(Object old, IRForm newForm) { rhs.replaceVar(old, newForm); }

    @Override public String toString() { return "ASSIGN(" + varMap.get(lhs) + ", " + rhs + ")"; }
}
