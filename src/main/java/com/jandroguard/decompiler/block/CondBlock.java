package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.List;
import java.util.Map;

/**
 * A basic block representing an if-condition with true/false branches.
 * Converted from androguard.decompiler.dad.basic_blocks.CondBlock.
 */
public class CondBlock extends BasicBlock {

    private Node trueNode;
    private Node falseNode;
    private int offLastIns;

    public CondBlock(String name, List<Object> blockIns) {
        super(name, blockIns);
        getType().setCond(true);
    }

    public Node getTrue() { return trueNode; }
    public void setTrue(Node trueNode) { this.trueNode = trueNode; }

    public Node getFalse() { return falseNode; }
    public void setFalse(Node falseNode) { this.falseNode = falseNode; }

    /** Get the condition node (the single instruction in the condition block). */
    public Node getCondition() {
        if (ins != null && ins.size() > 0) {
            Object firstIns = ins.get(0);
            if (firstIns instanceof Node) {
                return (Node) firstIns;
            }
        }
        return this;
    }

    /** Get the then-branch (true branch). */
    public Node getThenBranch() {
        return trueNode;
    }

    /** Get the else-branch (false branch). */
    public Node getElseBranch() {
        return falseNode;
    }

    /** Get the follow node (single node after condition). */
    public Node getFollowNode() {
        Map<String, Node> followMap = getFollow();
        if (followMap != null && !followMap.isEmpty()) {
            return followMap.values().iterator().next();
        }
        return null;
    }

    @Override
    public int getOffLastIns() { return offLastIns; }
    public void setOffLastIns(int offLastIns) { this.offLastIns = offLastIns; }

    @Override
    public void updateAttributeWith(Map<Node, Node> nodeMap) {
        super.updateAttributeWith(nodeMap);
        if (trueNode != null) {
            trueNode = nodeMap.getOrDefault(trueNode, trueNode);
        }
        if (falseNode != null) {
            falseNode = nodeMap.getOrDefault(falseNode, falseNode);
        }
    }

    /** Negate the condition instruction. */
    public void neg() {
        if (ins.size() != 1) {
            throw new RuntimeException("Condition should have only 1 instruction!");
        }
        // Delegate to instruction's neg() method via reflection or interface
        // Will be connected when instruction types are available
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    public void visitCond(Object visitor) {
        if (ins.size() != 1) {
            throw new RuntimeException("Condition should have only 1 instruction!");
        }
    }

    @Override
    public String toString() {
        return getNum() + "-If(" + getName() + ")";
    }
}
