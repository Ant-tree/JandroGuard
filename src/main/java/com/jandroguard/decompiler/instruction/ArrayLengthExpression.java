package com.jandroguard.decompiler.instruction;

import java.util.*;

public class ArrayLengthExpression extends IRForm {
    private Object array;

    public ArrayLengthExpression(IRForm arrayForm) {
        this.type = "I";
        this.array = "array";
        varMap.put(array, arrayForm);
    }

    @Override
    public String getType() {
        return "I";
    }

    @Override
    public List<Object> getUsedVars() {
        return ((IRForm) varMap.get(array)).getUsedVars();
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (array.equals(old)) {
            array = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(array, newVar);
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
            ((IRForm) varMap.get(array)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "ARRAYLEN(array)";
    }
}
