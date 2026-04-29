package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;
import com.jandroguard.decompiler.util.DecompilerUtil;

import java.util.List;

/**
 * A block representing a catch handler.
 * Converted from androguard.decompiler.dad.basic_blocks.CatchBlock.
 */
public class CatchBlock extends BasicBlock {

    private final Node catchStart;
    private Object exceptionIns;

    public CatchBlock(Node node) {
        super("Catch-" + node.getName(), extractIns(node));
        this.catchStart = node;
        this.setCatchType(node.getCatchType());

        // Check if the first instruction is a move-exception
        List<Object> nodeIns = node.getIns();
        if (!nodeIns.isEmpty()) {
            Object firstIns = nodeIns.get(0);
            // MoveExceptionExpression check will be done via interface
            // For now, store reference for later visitor use
            // The actual extraction happens when instruction types are available
        }
    }

    private static List<Object> extractIns(Node node) {
        return new java.util.ArrayList<>(node.getIns());
    }

    public Node getCatchStart() { return catchStart; }

    public Object getExceptionIns() { return exceptionIns; }
    public void setExceptionIns(Object exceptionIns) { this.exceptionIns = exceptionIns; }

    /** Get the exception type string. */
    public String getExceptionType() {
        return getCatchType();
    }

    /** Get the catch body node. */
    public Node getBody() {
        return catchStart;
    }

    /** Get the catch node (same as getBody). */
    public Node getNode() {
        return catchStart;
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    public void visitException(Object visitor) {
        if (exceptionIns != null) {
            // visitor.visit_ins(exceptionIns)
        } else {
            // visitor.write(getType(catchType))
        }
    }

    @Override
    public String toString() {
        return "Catch(" + getName() + ")";
    }
}
