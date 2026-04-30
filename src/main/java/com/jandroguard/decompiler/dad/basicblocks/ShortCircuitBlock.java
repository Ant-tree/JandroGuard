package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py ShortCircuitBlock}. */
public class ShortCircuitBlock extends CondBlock {

    public Condition cond;

    public ShortCircuitBlock(String name, Condition cond) {
        super(name, null);
        this.cond = cond;
    }

    @Override public List<IRForm> getIns() { return cond.getIns(); }

    public List<Object[]> getLocWithInsCond() { return cond.getLocWithIns(); }

    @Override public void neg() { cond.neg(); }

    @Override public Object visitCond(Visitor visitor) {
        return cond.visit(visitor);
    }

    @Override public String toString() {
        return num + "-SC(" + cond + ")";
    }
}
