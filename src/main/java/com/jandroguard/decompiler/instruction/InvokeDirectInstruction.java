package com.jandroguard.decompiler.instruction;

import java.util.*;

public class InvokeDirectInstruction extends InvokeInstruction {

    public InvokeDirectInstruction(String clsname, String name, IRForm base, String rtype, List<String> ptype, List<IRForm> args, Object[] triple) {
        super(clsname, name, base, rtype, ptype, args, triple);
    }
}
