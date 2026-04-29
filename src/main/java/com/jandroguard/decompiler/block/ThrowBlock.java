package com.jandroguard.decompiler.block;

import java.util.List;

/**
 * A basic block ending with a throw instruction.
 */
public class ThrowBlock extends BasicBlock {

    public ThrowBlock(String name, List<Object> blockIns) {
        super(name, blockIns);
        getType().setThrow(true);
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return getNum() + "-Throw(" + getName() + ")";
    }
}
