package com.jandroguard.decompiler.instruction;
import java.util.*;

public class RefExpression extends IRForm {
    protected Object ref;

    public RefExpression(IRForm refVar) {
        if (refVar instanceof Variable) {
            Variable v = (Variable) refVar;
            this.ref = v.value();
            varMap.put(v.value(), refVar);
        }
    }

    @Override public boolean isPropagable() { return false; }
    @Override public List<Object> getUsedVars() {
        IRForm r = varMap.get(ref);
        return r != null ? r.getUsedVars() : Collections.emptyList();
    }

    @Override public void replaceVar(Object old, IRForm n) {
        if (n instanceof Variable) {
            Variable v = (Variable) n;
            ref = v.value();
            varMap.remove(old);
            varMap.put(v.value(), n);
        }
    }

    @Override public void replace(Object old, IRForm n) {
        IRForm r = varMap.get(ref);
        if (r != null && !(r.isConst() || r.isIdent())) {
            r.replace(old, n);
        } else if (n.isIdent() && n instanceof Variable) {
            Variable v = (Variable) n;
            varMap.put(v.value(), n);
            ref = v.value();
        } else {
            varMap.put(old, n);
        }
    }
}
