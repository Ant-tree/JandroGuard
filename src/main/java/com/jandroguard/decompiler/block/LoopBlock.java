package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.List;
import java.util.Map;

/**
 * A loop block wrapping a condition node.
 * Converted from androguard.decompiler.dad.basic_blocks.LoopBlock.
 */
public class LoopBlock extends CondBlock {

    private final Node condNode;

    public LoopBlock(String name, Node condNode) {
        super(name, null);
        this.condNode = condNode;
    }

    public Node getCondNode() { return condNode; }

    /** Check if this is a pre-test loop (while). */
    public boolean isPretest() {
        return getLoopType().isPretest();
    }

    /** Check if this is a post-test loop (do-while). */
    public boolean isPosttest() {
        return getLoopType().isPosttest();
    }

    /** Get the loop body node. */
    public Node getBody() {
        return getTrue();
    }

    @Override
    public List<Object> getIns() {
        return condNode.getIns();
    }

    @Override
    public void neg() {
        if (condNode instanceof CondBlock) {
            ((CondBlock) condNode).neg();
        }
    }

    @Override
    public Map<Integer, Object> getLocWithIns() {
        return condNode.getLocWithIns();
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void visitCond(Object visitor) {
        if (condNode instanceof CondBlock) {
            ((CondBlock) condNode).visitCond(visitor);
        }
    }

    @Override
    public void updateAttributeWith(Map<Node, Node> nodeMap) {
        super.updateAttributeWith(nodeMap);
        condNode.updateAttributeWith(nodeMap);
    }

    @Override
    public String toString() {
        if (getLoopType().isPretest()) {
            if (getFalse() != null && getLoopNodes().contains(getFalse())) {
                return getNum() + "-While(!" + getName() + ")[" + condNode + "]";
            }
            return getNum() + "-While(" + getName() + ")[" + condNode + "]";
        } else if (getLoopType().isPosttest()) {
            return getNum() + "-DoWhile(" + getName() + ")[" + condNode + "]";
        } else if (getLoopType().isEndless()) {
            return getNum() + "-WhileTrue(" + getName() + ")[" + condNode + "]";
        }
        return getNum() + "-WhileNoType(" + getName() + ")";
    }
}
