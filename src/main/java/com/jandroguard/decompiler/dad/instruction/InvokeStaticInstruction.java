package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * InvokeStaticInstruction}.
 *
 * <p>Static call sites do not have an actual receiver; the {@code base}
 * register is irrelevant for liveness analysis, so {@link #getUsedVars}
 * skips it.  Everything else inherits from {@link InvokeInstruction}
 * unchanged.</p>
 */
public class InvokeStaticInstruction extends InvokeInstruction {

    public InvokeStaticInstruction(String clsname, String name, IRForm base,
                                   String rtype, List<String> ptype,
                                   List<? extends IRForm> args,
                                   String[] triple) {
        super(clsname, name, base, rtype, ptype, args, triple);
    }

    @Override public List<Object> getUsedVars() {
        // Same reentrancy guard as InvokeInstruction – cycles in
        // var_map made the recursion blow up on the corpus.
        if (usedVarsVisiting) return java.util.Collections.emptyList();
        usedVarsVisiting = true;
        try {
            List<Object> lused = new ArrayList<>();
            for (Object a : args) {
                lused.addAll(var_map.get(a).getUsedVars());
            }
            Set<Object> dedup = new LinkedHashSet<>(lused);
            return new ArrayList<>(dedup);
        } finally {
            usedVarsVisiting = false;
        }
    }
}
