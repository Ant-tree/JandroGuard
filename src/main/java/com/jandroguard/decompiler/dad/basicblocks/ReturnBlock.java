package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py ReturnBlock}. */
public class ReturnBlock extends BasicBlock {
    public ReturnBlock(String name, List<IRForm> block_ins) {
        super(name, block_ins);
        this.type.setReturn(true);
    }
    public Object visit(Visitor visitor) { return visitor.visitReturnNode(this); }
    @Override public String toString() { return num + "-Return(" + name + ")"; }
}
