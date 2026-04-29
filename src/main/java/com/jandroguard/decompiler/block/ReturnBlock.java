package com.jandroguard.decompiler.block;

import java.util.List;

/**
 * A basic block ending with a return instruction.
 */
public class ReturnBlock extends BasicBlock {

    public ReturnBlock(String name, List<Object> blockIns) {
        super(name, blockIns);
        getType().setReturn(true);
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return getNum() + "-Return(" + getName() + ")";
    }
}
