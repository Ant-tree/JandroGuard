package com.jandroguard.decompiler.instruction;

import java.util.*;

public class NewArrayExpression extends IRForm {
    private Object size;

    public NewArrayExpression(IRForm asize, String atype) {
        this.type = atype;
        this.size = "size";
        varMap.put(size, asize);
    }

    /** Get the array size. */
    public IRForm getSize() {
        return (IRForm) varMap.get(size);
    }

    @Override
    public boolean isPropagable() {
        return false;
    }

    @Override
    public List<Object> getUsedVars() {
        return ((IRForm) varMap.get(size)).getUsedVars();
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (size.equals(old)) {
            size = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(size, newVar);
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
            ((IRForm) varMap.get(size)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "NEWARRAY_" + type + "[size]";
    }
}
