package com.jandroguard.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Collection of all basic blocks of a method.
 *
 * <p>Contains multiple {@link DEXBasicBlock} objects.</p>
 */
public class BasicBlocks implements Iterable<DEXBasicBlock> {

    private final List<DEXBasicBlock> blocks = new ArrayList<>();

    public void push(DEXBasicBlock bb) {
        blocks.add(bb);
    }

    public DEXBasicBlock pop(int idx) {
        return blocks.remove(idx);
    }

    /**
     * Find the basic block that contains the given bytecode index.
     *
     * @param idx bytecode index
     * @return the containing DEXBasicBlock, or null if not found
     */
    public DEXBasicBlock getBasicBlock(int idx) {
        for (DEXBasicBlock bb : blocks) {
            if (bb.getStart() <= idx && idx < bb.getEnd()) {
                return bb;
            }
        }
        return null;
    }

    public int size() {
        return blocks.size();
    }

    public DEXBasicBlock get(int index) {
        return blocks.get(index);
    }

    public List<DEXBasicBlock> getAll() {
        return Collections.unmodifiableList(blocks);
    }

    @Override
    public Iterator<DEXBasicBlock> iterator() {
        return blocks.iterator();
    }
}
