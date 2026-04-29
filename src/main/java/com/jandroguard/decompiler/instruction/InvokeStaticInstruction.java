package com.jandroguard.decompiler.instruction;

import java.util.*;

public class InvokeStaticInstruction extends InvokeInstruction {

    public InvokeStaticInstruction(String clsname, String name, IRForm base, String rtype, List<String> ptype, List<IRForm> args, Object[] triple) {
        super(clsname, name, base, rtype, ptype, args, triple);
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> vars = new LinkedHashSet<>();
        for (Object argKey : args) {
            vars.addAll(((IRForm) varMap.get(argKey)).getUsedVars());
        }
        return new ArrayList<>(vars);
    }
}
