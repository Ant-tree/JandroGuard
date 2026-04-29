package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.*;

/**
 * Base class for all decompiler basic blocks.
 * Extends Node with instruction management, location tracking, and variable declarations.
 * Converted from androguard.decompiler.dad.basic_blocks.BasicBlock.
 */
public class BasicBlock extends Node {

    protected List<Object> ins;
    protected int[] insRange;
    protected List<Map.Entry<Integer, Object>> locIns;
    protected final Set<Object> varToDeclare = new LinkedHashSet<>();

    public BasicBlock(String name, List<Object> blockIns) {
        super(name);
        this.ins = blockIns != null ? blockIns : new ArrayList<>();
    }

    @Override
    public List<Object> getIns() {
        return ins;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<Integer, Object> getLocWithIns() {
        Map<Integer, Object> result = new LinkedHashMap<>();
        if (locIns == null && insRange != null) {
            locIns = new ArrayList<>();
            int loc = insRange[0];
            for (Object instruction : ins) {
                locIns.add(new AbstractMap.SimpleEntry<>(loc, instruction));
                result.put(loc, instruction);
                loc++;
            }
        } else if (locIns != null) {
            for (Map.Entry<Integer, Object> entry : locIns) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /**
     * Get loc-ins pairs as a list (preserving order, supporting iteration).
     */
    public List<Map.Entry<Integer, Object>> getLocWithInsList() {
        if (locIns == null && insRange != null) {
            locIns = new ArrayList<>();
            int loc = insRange[0];
            for (Object instruction : ins) {
                locIns.add(new AbstractMap.SimpleEntry<>(loc, instruction));
                loc++;
            }
        }
        return locIns != null ? locIns : Collections.emptyList();
    }

    @Override
    public void removeIns(int loc, Object instruction) {
        ins.remove(instruction);
        if (locIns != null) {
            locIns.removeIf(e -> e.getKey() == loc && e.getValue() == instruction);
        }
    }

    @Override
    public void addIns(List<Object> newInsList) {
        for (Object newIns : newInsList) {
            ins.add(newIns);
        }
    }

    @Override
    public void addVariableDeclaration(Object variable) {
        varToDeclare.add(variable);
    }

    @Override
    public Set<Object> getVarToDeclare() {
        return varToDeclare;
    }

    @Override
    public int numberIns(int num) {
        int lastInsNum = num + ins.size();
        insRange = new int[]{num, lastInsNum};
        locIns = null;  // invalidate cache
        return lastInsNum;
    }

    public int[] getInsRange() {
        return insRange;
    }

    @Override
    public void copyFrom(Node other) {
        super.copyFrom(other);
        if (other instanceof BasicBlock) {
            BasicBlock bb = (BasicBlock) other;
            for (Object var : bb.varToDeclare) {
                this.varToDeclare.add(var);
            }
        }
    }
}
