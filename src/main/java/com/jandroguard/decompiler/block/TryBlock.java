package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A block representing a try statement wrapping another node.
 * Converted from androguard.decompiler.dad.basic_blocks.TryBlock.
 */
public class TryBlock extends BasicBlock {

    private final Node tryStart;
    private final List<CatchBlock> catchBlocks = new ArrayList<>();
    private Node followNode;

    public TryBlock(Node node) {
        super("Try-" + node.getName(), null);
        this.tryStart = node;
    }

    public Node getTryStart() { return tryStart; }

    public List<CatchBlock> getCatchBlocks() { return catchBlocks; }

    public void addCatchNode(CatchBlock catchNode) {
        catchBlocks.add(catchNode);
    }

    public Node getFollowNode() { return followNode; }
    public void setFollowNode(Node followNode) { this.followNode = followNode; }

    /** Get the try body node. */
    public Node getBody() {
        return tryStart;
    }

    /** Get the list of catch blocks. */
    public List<CatchBlock> getCatches() {
        return catchBlocks;
    }

    /** Get the finally block (if present). */
    public Node getFinallyBlock() {
        return followNode;
    }

    /** Get the follow node (single node after try-catch-finally). */
    public Node getFollowSingle() {
        Map<String, Node> followMap = getFollow();
        if (followMap != null && !followMap.isEmpty()) {
            return followMap.values().iterator().next();
        }
        return followNode;
    }

    @Override
    public int getNum() {
        return tryStart.getNum();
    }

    @Override
    public void setNum(int num) {
        // No-op: num comes from tryStart
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return "Try(" + getName() + ")[" + catchBlocks + "]";
    }
}
