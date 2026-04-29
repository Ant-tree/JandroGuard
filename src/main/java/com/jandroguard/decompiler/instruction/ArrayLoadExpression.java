package com.jandroguard.decompiler.instruction;

import java.util.*;

public class ArrayLoadExpression extends IRForm {
    private Object array;
    private Object idx;

    public ArrayLoadExpression(IRForm arg, IRForm index, String type) {
        this.type = type;
        this.array = "array";
        this.idx = "idx";

        varMap.put(array, arg);
        varMap.put(idx, index);
    }

    /** Get the array. */
    public IRForm getArray() {
        return (IRForm) varMap.get(array);
    }

    /** Get the index. */
    public IRForm getIndex() {
        return (IRForm) varMap.get(idx);
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        vars.addAll(((IRForm) varMap.get(array)).getUsedVars());
        vars.addAll(((IRForm) varMap.get(idx)).getUsedVars());
        return new ArrayList<>(vars);
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String getType() {
        String arrayType = ((IRForm) varMap.get(array)).getType();
        return arrayType.replaceFirst("\\[", "");
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (array.equals(old)) {
            array = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(array, newVar);
        }
        if (idx.equals(old)) {
            idx = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(idx, newVar);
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
            ((IRForm) varMap.get(idx)).replace(old, newVar);
        }
    }

    @Override
    public String toString() {
        return "ARRAYLOAD(array, idx)";
    }
}
