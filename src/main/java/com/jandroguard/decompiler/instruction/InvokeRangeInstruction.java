package com.jandroguard.decompiler.instruction;

import java.util.*;

public class InvokeRangeInstruction extends InvokeInstruction {

    public InvokeRangeInstruction(String clsname, String name, String rtype, List<String> ptype, List<IRForm> args, Object[] triple) {
        super(clsname, name, args.get(0), rtype, ptype, args.subList(1, args.size()), triple);
    }
}
