package com.jandroguard.decompiler.dad.adapter;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.core.analysis.DEXBasicBlock;
import com.jandroguard.core.dex.Instruction;
import com.jandroguard.decompiler.dad.basicblocks.BlockSource;

/**
 * Adapts a JandroGuard {@link DEXBasicBlock} to the dad/
 * {@link BlockSource} duck-typed contract.
 */
public class JandroBlockSource implements BlockSource {

    public final DEXBasicBlock raw;
    private final AdapterCache cache;

    JandroBlockSource(DEXBasicBlock raw, AdapterCache cache) {
        this.raw = raw;
        this.cache = cache;
    }

    @Override public int getStart()                  { return raw.getStart(); }
    @Override public String getName()                { return raw.getName(); }
    @Override public Iterable<Instruction> getInstructions() { return raw.getInstructions(); }
    @Override public int getEnd()                    { return raw.getEnd(); }
    @Override public int lastLength()                { return raw.getLastLength(); }
    @Override public Object getSpecialIns(int idx)   { return raw.getSpecialIns(idx); }

    @Override public Iterable<ChildEdge> childs() {
        List<ChildEdge> out = new ArrayList<>();
        for (Object[] child : raw.getNext()) {
            int a = (Integer) child[0];
            int b = (Integer) child[1];
            DEXBasicBlock target = (DEXBasicBlock) child[2];
            out.add(new ChildEdge(a, b, cache.block(target)));
        }
        return out;
    }

    @Override public ExceptionAnalysis exceptionAnalysis() {
        com.jandroguard.core.analysis.ExceptionAnalysis ea = raw.getExceptionAnalysis();
        return cache.exn(ea);
    }

    @Override public String toString() { return "JandroBlock(" + raw.getName() + ")"; }
}
