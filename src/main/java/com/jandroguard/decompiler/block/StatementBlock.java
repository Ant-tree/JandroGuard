package com.jandroguard.decompiler.block;

import java.util.List;

/**
 * A basic block that represents a sequence of statements.
 */
public class StatementBlock extends BasicBlock {

    public StatementBlock(String name, List<Object> blockIns) {
        super(name, blockIns);
        getType().setStmt(true);
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return getNum() + "-Statement(" + getName() + ")";
    }
}
