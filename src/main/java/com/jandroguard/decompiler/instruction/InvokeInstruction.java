package com.jandroguard.decompiler.instruction;

import java.util.*;

public class InvokeInstruction extends IRForm {
    protected String cls;
    protected String name;
    protected Object base;
    protected String rtype;
    protected List<String> ptype;
    protected List<Object> args;
    protected Object[] triple;

    public InvokeInstruction(String clsname, String methodName, IRForm baseForm, String returnType, List<String> paramTypes, List<IRForm> argList, Object[] methodTriple) {
        this.cls = clsname;
        this.name = methodName;
        this.base = "base";
        this.rtype = returnType;
        this.ptype = paramTypes;
        this.triple = methodTriple;
        this.args = new ArrayList<>();

        varMap.put(base, baseForm);
        for (int i = 0; i < argList.size(); i++) {
            IRForm arg = argList.get(i);
            String argKey = "arg" + i;
            this.args.add(argKey);
            varMap.put(argKey, arg);
        }
    }

    @Override
    public String getType() {
        if (name.equals("<init>")) {
            return ((IRForm) varMap.get(base)).getType();
        } else {
            return rtype;
        }
    }

    @Override
    public boolean isCall() {
        return true;
    }

    @Override
    public boolean hasSideEffect() {
        return true;
    }

    @Override
    public void replaceVar(Object old, IRForm newVar) {
        if (base.equals(old)) {
            base = ((Variable) newVar).v;
            varMap.remove(old);
            varMap.put(base, newVar);
        }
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
            ((IRForm) varMap.get(base)).replace(old, newVar);
            for (Object argKey : args) {
                ((IRForm) varMap.get(argKey)).replace(old, newVar);
            }
        }
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        vars.addAll(((IRForm) varMap.get(base)).getUsedVars());
        for (Object argKey : args) {
            vars.addAll(((IRForm) varMap.get(argKey)).getUsedVars());
        }
        return new ArrayList<>(vars);
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return "base." + name + "(args...)";
    }
}
