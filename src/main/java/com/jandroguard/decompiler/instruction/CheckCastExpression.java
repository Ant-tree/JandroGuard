package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.util.Util;
import java.util.*;

public class CheckCastExpression extends IRForm {
    private Object arg;
    private String clsdesc;

    public CheckCastExpression(IRForm argForm, String typeStr, String descriptor) {
        this.arg = "arg";
        this.type = descriptor;
        this.clsdesc = descriptor;
        varMap.put(arg, argForm);
    }

    /** Get the argument. */
    public IRForm getArg() {
        return (IRForm) varMap.get(arg);
    }

    @Override
    public boolean isConst() {
        return ((IRForm) varMap.get(arg)).isConst();
    }

    @Override
    public List<Object> getUsedVars() {
        return ((IRForm) varMap.get(arg)).getUsedVars();
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (arg.equals(old)) {
            arg = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(arg, newVar);
        }
    }

    @Override
    public void replace(Object old, IRForm newVar) {
        if (varMap.containsKey(old)) {
            if (newVar.isConst() || newVar.isIdent()) {
                replaceVar(old, newVar);
            } else {
                replaceVar(old, newVar);
            }
        } else {
            ((IRForm) varMap.get(arg)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "CAST(" + type + ") arg";
    }
}
