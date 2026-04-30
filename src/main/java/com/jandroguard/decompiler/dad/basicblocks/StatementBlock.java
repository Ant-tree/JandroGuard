package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py StatementBlock}. */
public class StatementBlock extends BasicBlock {
    public StatementBlock(String name, List<IRForm> block_ins) {
        super(name, block_ins);
        this.type.setStmt(true);
    }
    public Object visit(Visitor visitor) { return visitor.visitStatementNode(this); }
    @Override public String toString() { return num + "-Statement(" + name + ")"; }
}
