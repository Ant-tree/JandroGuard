package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * InvokeDirectInstruction}.
 *
 * <p>Currently identical to {@link InvokeInstruction}; kept as a
 * separate class so downstream passes can dispatch on type when
 * distinguishing direct (super / private / constructor) calls from
 * virtual ones.</p>
 */
public class InvokeDirectInstruction extends InvokeInstruction {

    public InvokeDirectInstruction(String clsname, String name, IRForm base,
                                   String rtype, List<String> ptype,
                                   List<? extends IRForm> args,
                                   String[] triple) {
        super(clsname, name, base, rtype, ptype, args, triple);
    }
}
