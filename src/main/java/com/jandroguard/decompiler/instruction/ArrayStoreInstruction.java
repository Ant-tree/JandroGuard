package com.jandroguard.decompiler.instruction;

import java.util.*;

public class ArrayStoreInstruction extends IRForm {
    private Object rhs;
    private Object array;
    private Object index;

    public ArrayStoreInstruction(IRForm rhsForm, IRForm arrayForm, IRForm indexForm, String type) {
        this.type = type;
        this.rhs = "rhs";
        this.array = "array";
        this.index = "index";

        varMap.put(rhs, rhsForm);
        varMap.put(array, arrayForm);
        varMap.put(index, indexForm);
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        vars.addAll(((IRForm) varMap.get(array)).getUsedVars());
        vars.addAll(((IRForm) varMap.get(index)).getUsedVars());
        vars.addAll(((IRForm) varMap.get(rhs)).getUsedVars());
        return new ArrayList<>(vars);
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
        if (array.equals(old)) {
            array = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(array, newVar);
        }
        if (index.equals(old)) {
            index = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(index, newVar);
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
            ((IRForm) varMap.get(index)).replace(old, newVar);
            ((IRForm) varMap.get(rhs)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "array[index] = rhs";
    }
}
