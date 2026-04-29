package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.util.Util;
import java.util.*;

public class StaticInstruction extends IRForm {
    private Object rhs;
    private String cls;
    private String ftype;
    private String name;
    private String clsdesc;

    public StaticInstruction(IRForm rhsForm, String klass, String fieldType, String fieldName) {
        this.rhs = "rhs";
        this.cls = Util.getType(klass);
        this.ftype = fieldType;
        this.name = fieldName;
        this.clsdesc = klass;
        varMap.put(rhs, rhsForm);
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }

    @Override
    public List<Object> getUsedVars() {
        return ((IRForm) varMap.get(rhs)).getUsedVars();
    }

    @Override
    public Object getLhs() {
        return null;
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (rhs.equals(old)) {
            rhs = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(rhs, newVar);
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
            ((IRForm) varMap.get(rhs)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return cls + "." + name + " = rhs";
    }
}
