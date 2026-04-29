package com.jandroguard.decompiler.block;

import java.util.List;
import java.util.Map;

/**
 * A condition block formed by short-circuit evaluation of two sub-conditions.
 * Converted from androguard.decompiler.dad.basic_blocks.ShortCircuitBlock.
 */
public class ShortCircuitBlock extends CondBlock {

    private final Condition cond;

    public ShortCircuitBlock(String name, Condition cond) {
        super(name, null);
        this.cond = cond;
    }

    public Condition getCond() { return cond; }

    @Override
    public List<Object> getIns() {
        return cond.getIns();
    }

    @Override
    public Map<Integer, Object> getLocWithIns() {
        return cond.getLocWithIns();
    }

    @Override
    public void neg() {
        cond.neg();
    }

    @Override
    public void visitCond(Object visitor) {
        cond.visit(visitor);
    }

    @Override
    public String toString() {
        return getNum() + "-SC(" + cond + ")";
    }
}
