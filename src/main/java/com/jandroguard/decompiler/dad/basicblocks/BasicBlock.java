package com.jandroguard.decompiler.dad.basicblocks;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.IRForm;

/**
 * 1:1 port of {@code androguard/decompiler/basic_blocks.py BasicBlock}.
 *
 * <p>Holds the lowered IR instructions ({@link #ins}), the byte-offset
 * range they span ({@link #ins_range}), the loc-paired view
 * ({@link #loc_ins}), the registers needing declaration before this
 * block runs ({@link #var_to_declare}), and an optional caught
 * exception type ({@link #catch_type}).</p>
 */
public class BasicBlock extends Node {

    public List<IRForm> ins;
    /** {@code [startOffset, endOffset]} pair (Python list of length 2). */
    public int[] ins_range;
    /** Cached zip of (loc, instruction).  {@code null} until {@link #getLocWithIns()} is called. */
    public List<Object[]> loc_ins;
    public Set<Object> var_to_declare;
    public String catch_type;

    public BasicBlock(String name, List<IRForm> block_ins) {
        super(name);
        this.ins = block_ins != null ? block_ins : new ArrayList<>();
        this.ins_range = null;
        this.loc_ins = null;
        this.var_to_declare = new LinkedHashSet<>();
        this.catch_type = null;
    }

    public List<IRForm> getIns() { return ins; }

    /**
     * 1:1 port of {@code get_loc_with_ins}.  Lazily zips
     * {@code range(*ins_range)} with the instruction list.
     */
    public List<Object[]> getLocWithIns() {
        if (loc_ins == null) {
            loc_ins = new ArrayList<>(ins.size());
            int start = ins_range[0];
            for (int i = 0; i < ins.size(); i++) {
                loc_ins.add(new Object[]{start + i, ins.get(i)});
            }
        }
        return loc_ins;
    }

    public void removeIns(int loc, IRForm i) {
        ins.remove(i);
        if (loc_ins != null) {
            loc_ins.removeIf(p -> ((Integer) p[0]) == loc && p[1] == i);
        }
    }

    public void addIns(List<IRForm> newIns) {
        ins.addAll(newIns);
    }

    public void addVariableDeclaration(Object variable) {
        var_to_declare.add(variable);
    }

    /**
     * 1:1 port of {@code number_ins}.  Records {@code [num, num+len(ins)]}
     * as the offset range and resets the lazy {@link #loc_ins} cache.
     */
    public int numberIns(int num) {
        int last = num + ins.size();
        this.ins_range = new int[]{num, last};
        this.loc_ins = null;
        return last;
    }

    public void setCatchType(String type) {
        this.catch_type = type;
    }
}
