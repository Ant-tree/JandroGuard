package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * InvokeRangeInstruction}.
 *
 * <p>The {@code invoke-*-range} variants pass the receiver as the
 * first element of the {@code args} list rather than as a separate
 * positional argument.  Python's port pops it off; the Java
 * constructor does the same on a copy of the supplied list so we
 * don't mutate the caller's collection.</p>
 */
public class InvokeRangeInstruction extends InvokeInstruction {

    public InvokeRangeInstruction(String clsname, String name,
                                  String rtype, List<String> ptype,
                                  List<? extends IRForm> args,
                                  String[] triple) {
        super(clsname, name,
              args.get(0),
              rtype, ptype,
              tail(args),
              triple);
    }

    private static List<IRForm> tail(List<? extends IRForm> src) {
        List<IRForm> out = new ArrayList<>(Math.max(0, src.size() - 1));
        for (int i = 1; i < src.size(); i++) out.add(src.get(i));
        return out;
    }
}
