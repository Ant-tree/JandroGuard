package com.jandroguard.decompiler.instruction;

import java.util.*;

public class MoveExpression extends IRForm {
    protected Object lhs;
    protected Object rhs;

    public MoveExpression(IRForm lhsVar, IRForm rhsVar) {
        if (lhsVar instanceof Variable && rhsVar instanceof Variable) {
            Variable l = (Variable) lhsVar;
            Variable r = (Variable) rhsVar;
            this.lhs = l.value();
            this.rhs = r.value();
            this.varMap.put(l.value(), lhsVar);
            this.varMap.put(r.value(), rhsVar);
            l.setType(r.getType());
        }
    }

    @Override public boolean hasSideEffect() { return false; }
    @Override public Object getLhs() { return lhs; }
    @Override public IRForm getRhs() { return varMap.get(rhs); }
    @Override public List<Object> getUsedVars() {
        IRForm r = varMap.get(this.rhs);
        return r != null ? r.getUsedVars() : Collections.emptyList();
    }

    @Override
    public void replace(Object old, IRForm newForm) {
        IRForm r = varMap.get(this.rhs);
        if (r != null && !(r.isConst() || r.isIdent())) {
            r.replace(old, newForm);
        } else if (newForm.isIdent() && newForm instanceof Variable) {
            Variable v = (Variable) newForm;
            varMap.put(v.value(), newForm);
            this.rhs = v.value();
        } else {
            varMap.put(old, newForm);
        }
    }

    @Override
    public void replaceLhs(IRForm newForm) {
        if (newForm instanceof Variable) {
            Variable v = (Variable) newForm;
            if (!this.lhs.equals(this.rhs)) varMap.remove(this.lhs);
            this.lhs = v.value();
            varMap.put(v.value(), newForm);
        }
    }

    @Override
    public void replaceVar(Object old, IRForm newForm) {
        if (newForm instanceof Variable) {
            Variable v = (Variable) newForm;
            if (!this.lhs.equals(old)) varMap.remove(old);
            this.rhs = v.value();
            varMap.put(v.value(), newForm);
        }
    }

    @Override public String toString() { return varMap.get(lhs) + " = " + varMap.get(rhs); }
}
