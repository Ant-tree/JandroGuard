package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py ThrowBlock}. */
public class ThrowBlock extends BasicBlock {
    public ThrowBlock(String name, List<IRForm> block_ins) {
        super(name, block_ins);
        this.type.setThrow(true);
    }
    public Object visit(Visitor visitor) { return visitor.visitThrowNode(this); }
    @Override public String toString() { return num + "-Throw(" + name + ")"; }
}
