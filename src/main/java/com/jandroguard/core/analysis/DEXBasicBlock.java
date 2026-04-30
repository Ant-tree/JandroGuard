package com.jandroguard.core.analysis;

import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;

import java.util.*;

/**
 * A simple basic block of a DEX method.
 *
 * <p>A basic block consists of a series of {@link Instruction} which are not
 * interrupted by branch or jump instructions such as goto, if, throw, return, switch, etc.</p>
 */
public class DEXBasicBlock {

    private final DEX vm;
    private final EncodedMethod method;
    private final BasicBlocks context;

    private int lastLength;
    private int nbInstructions;

    private final List<Object[]> fathers = new ArrayList<>();
    private final List<Object[]> children = new ArrayList<>();

    private final int start;
    private int end;

    private final Map<Integer, Instruction> specialIns = new HashMap<>();
    private final String name;
    private ExceptionAnalysis exceptionAnalysis;
    private final List<String> notes = new ArrayList<>();

    public DEXBasicBlock(int start, DEX vm, EncodedMethod method, BasicBlocks context) {
        this.vm = vm;
        this.method = method;
        this.context = context;
        this.start = start;
        this.end = start;
        this.lastLength = 0;
        this.nbInstructions = 0;
        this.name = method.getName() + "-BB@" + Integer.toHexString(start);
    }

    // ---- Notes ----

    public List<String> getNotes() {
        return notes;
    }

    public void setNotes(String value) {
        notes.clear();
        notes.add(value);
    }

    public void addNote(String note) {
        notes.add(note);
    }

    public void clearNotes() {
        notes.clear();
    }

    // ---- Instructions ----

    public List<Instruction> getInstructions() {
        List<Instruction> result = new ArrayList<>();
        int idx = 0;
        for (Instruction ins : method.getInstructions()) {
            if (start <= idx && idx < end) {
                result.add(ins);
            }
            idx += ins.getLength();
        }
        return result;
    }

    public int getNbInstructions() {
        return nbInstructions;
    }

    // ---- Navigation ----

    public EncodedMethod getMethod() {
        return method;
    }

    public String getName() {
        return name;
    }

    public int getStart() {
        return start;
    }

    public int getEnd() {
        return end;
    }

    public Instruction getLast() {
        List<Instruction> ins = getInstructions();
        return ins.isEmpty() ? null : ins.get(ins.size() - 1);
    }

    public List<Object[]> getNext() {
        return children;
    }

    public List<Object[]> getPrev() {
        return fathers;
    }

    public void setFathers(Object[] f) {
        fathers.add(f);
    }

    public int getLastLength() {
        return lastLength;
    }

    /**
     * Set child blocks based on target addresses.
     *
     * @param values list of target addresses, or null if fall-through only
     */
    public void setChildren(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            DEXBasicBlock nextBlock = context.getBasicBlock(end + 1);
            if (nextBlock != null) {
                children.add(new Object[]{end - getLastLength(), end, nextBlock});
            }
        } else {
            for (int target : values) {
                if (target != -1) {
                    DEXBasicBlock nextBlock = context.getBasicBlock(target);
                    if (nextBlock != null) {
                        children.add(new Object[]{end - getLastLength(), target, nextBlock});
                    }
                }
            }
        }

        for (Object[] child : children) {
            DEXBasicBlock childBlock = (DEXBasicBlock) child[2];
            if (childBlock != null) {
                childBlock.setFathers(new Object[]{child[1], child[0], this});
            }
        }
    }

    /**
     * Push an instruction into this basic block.
     */
    public void push(Instruction ins) {
        nbInstructions++;
        int idx = end;
        lastLength = ins.getLength();
        end += lastLength;

        int opValue = ins.getOpValue();
        // fill-array-data (0x26), packed-switch (0x2b), sparse-switch (0x2c)
        if (opValue == 0x26 || (0x2B <= opValue && opValue <= 0x2C)) {
            // Store special instruction reference
            // The actual resolution would need code access
        }
    }

    public Instruction getSpecialIns(int idx) {
        return specialIns.get(idx);
    }

    /**
     * Set the payload instruction associated with a fill-array-data /
     * packed-switch / sparse-switch at byte offset {@code idx}.  Mirrors
     * Python's {@code DVMBasicMethodBlock.push}'s effect of populating
     * {@code self.special_ins[idx] = code.get_ins_off(idx + ref_off*2)}.
     * Pulled out of {@link #push} because the resolution needs the
     * method-wide offset map, which only the caller has.
     */
    public void setSpecialIns(int idx, Instruction payload) {
        if (payload != null) specialIns.put(idx, payload);
    }

    // ---- Exception ----

    public ExceptionAnalysis getExceptionAnalysis() {
        return exceptionAnalysis;
    }

    public void setExceptionAnalysis(ExceptionAnalysis ea) {
        this.exceptionAnalysis = ea;
    }

    @Override
    public String toString() {
        return String.format("%s: %04x - %04x", getName(), getStart(), getEnd());
    }
}
