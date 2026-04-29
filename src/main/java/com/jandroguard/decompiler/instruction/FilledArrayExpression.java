package com.jandroguard.decompiler.instruction;

import java.util.*;

public class FilledArrayExpression extends IRForm {
    private int size;
    private List<Object> args;

    public FilledArrayExpression(int asize, String atype, List<IRForm> argList) {
        this.type = atype;
        this.size = asize;
        this.args = new ArrayList<>();

        for (int i = 0; i < argList.size(); i++) {
            IRForm arg = argList.get(i);
            String argKey = "arg" + i;
            this.args.add(argKey);
            varMap.put(argKey, arg);
        }
    }

    /** Get the list of values. */
    public List<Object> getValues() {
        return args;
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        for (Object argKey : args) {
            vars.addAll(((IRForm) varMap.get(argKey)).getUsedVars());
        }
        return new ArrayList<>(vars);
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).equals(old)) {
                args.set(i, ((Variable) newVar).v);
                varMap.remove(old);
                varMap.put(((Variable) newVar).v, newVar);
            }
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
            for (Object argKey : args) {
                ((IRForm) varMap.get(argKey)).replace(old, newVar);
            }
        }
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return "FILLEDARRAY_" + type + "[" + size + "]";
    }
}
