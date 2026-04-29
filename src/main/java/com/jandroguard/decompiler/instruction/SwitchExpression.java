package com.jandroguard.decompiler.instruction;
import java.util.*;

public class SwitchExpression extends IRForm {
    private Object src;
    private final Object branch;

    public SwitchExpression(IRForm srcVar, Object branch) {
        this.branch = branch;
        if (srcVar instanceof Variable) {
            Variable v = (Variable) srcVar;
            this.src = v.value();
            varMap.put(v.value(), srcVar);
        }
    }

    public Object getBranch() { return branch; }
    public List<Object> getValues() { return Collections.emptyList(); }

    @Override public List<Object> getUsedVars() {
        IRForm s = varMap.get(src);
        return s != null ? s.getUsedVars() : Collections.emptyList();
    }

    @Override public void replaceVar(Object old, IRForm n) {
        if (n instanceof Variable) {
            Variable v = (Variable) n;
            src = v.value();
            varMap.remove(old);
            varMap.put(v.value(), n);
        }
    }

    @Override public void replace(Object old, IRForm n) {
        IRForm s = varMap.get(src);
        if (s != null && !(s.isConst() || s.isIdent())) {
            s.replace(old, n);
        } else if (n.isIdent() && n instanceof Variable) {
            Variable v = (Variable) n;
            varMap.put(v.value(), n);
            src = v.value();
        } else {
            varMap.put(old, n);
        }
    }

    @Override public String toString() { return "SWITCH(" + varMap.get(src) + ")"; }
}
