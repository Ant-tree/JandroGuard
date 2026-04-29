package com.jandroguard.decompiler.instruction;
import java.util.*;

public class ReturnInstruction extends IRForm {
    private Object arg;

    public ReturnInstruction(IRForm argVar) {
        if (argVar != null && argVar instanceof Variable) {
            Variable v = (Variable) argVar;
            this.arg = v.value();
            this.varMap.put(v.value(), argVar);
        } else {
            this.arg = null;
        }
    }

    /** Get the return argument. */
    public IRForm getArg() {
        if (arg == null) {
            return null;
        }
        return (IRForm) varMap.get(arg);
    }

    @Override public List<Object> getUsedVars() {
        if (arg == null) return Collections.emptyList();
        IRForm a = varMap.get(arg);
        return a != null ? a.getUsedVars() : Collections.emptyList();
    }
    @Override public Object getLhs() { return null; }

    @Override public void replaceVar(Object old, IRForm n) {
        if (n instanceof Variable) {
            Variable v = (Variable) n;
            this.arg = v.value();
            varMap.remove(old);
            varMap.put(v.value(), n);
        }
    }

    @Override public void replace(Object old, IRForm n) {
        IRForm a = varMap.get(arg);
        if (a != null && !(a.isConst() || a.isIdent())) {
            a.replace(old, n);
        } else if (n.isIdent() && n instanceof Variable) {
            Variable v = (Variable) n;
            varMap.put(v.value(), n);
            arg = v.value();
        } else {
            varMap.put(old, n);
        }
    }

    @Override public String toString() { return arg != null ? "RETURN(" + varMap.get(arg) + ")" : "RETURN"; }
}
