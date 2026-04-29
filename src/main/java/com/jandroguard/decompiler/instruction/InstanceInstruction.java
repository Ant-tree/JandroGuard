package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.util.Util;
import java.util.*;

public class InstanceInstruction extends IRForm {
    private Object lhs;
    private Object rhs;
    private String atype;
    private String cls;
    private String name;
    private String clsdesc;

    public InstanceInstruction(IRForm rhsForm, IRForm lhsForm, String klass, String fieldType, String fieldName) {
        this.rhs = "rhs";
        this.lhs = "lhs";
        this.atype = fieldType;
        this.cls = Util.getType(klass);
        this.name = fieldName;
        this.clsdesc = klass;
        varMap.put(rhs, rhsForm);
        varMap.put(lhs, lhsForm);
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        vars.addAll(((IRForm) varMap.get(lhs)).getUsedVars());
        vars.addAll(((IRForm) varMap.get(rhs)).getUsedVars());
        return new ArrayList<>(vars);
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
        if (lhs.equals(old)) {
            lhs = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(lhs, newVar);
        }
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
            ((IRForm) varMap.get(lhs)).replace(old, newVar);
            ((IRForm) varMap.get(rhs)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "lhs." + name + " = rhs";
    }
}
