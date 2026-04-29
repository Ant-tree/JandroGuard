package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.util.Util;
import java.util.*;

public class InstanceExpression extends IRForm {
    private Object arg;
    private String cls;
    private String ftype;
    private String name;
    private String clsdesc;

    public InstanceExpression(IRForm argForm, String klass, String fieldType, String fieldName) {
        this.arg = "arg";
        this.cls = Util.getType(klass);
        this.ftype = fieldType;
        this.name = fieldName;
        this.clsdesc = klass;
        this.type = fieldType;
        varMap.put(arg, argForm);
    }

    /** Get the field name. */
    public String getField() {
        return name;
    }

    /** Get the instance. */
    public IRForm getInstance() {
        return (IRForm) varMap.get(arg);
    }

    @Override
    public String getType() {
        return ftype;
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
        return "arg." + name;
    }
}
