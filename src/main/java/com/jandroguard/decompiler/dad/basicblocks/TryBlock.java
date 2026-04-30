package com.jandroguard.decompiler.dad.basicblocks;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/**
 * 1:1 port of {@code basic_blocks.py TryBlock}.
 *
 * <p>Python overrides {@code num} via {@code @property} so the try
 * block reports its inner {@code try_start} node's number rather than
 * the auto-incremented one.  Java needs no special syntax – we
 * override {@link #getNum()}.</p>
 */
public class TryBlock extends BasicBlock {

    public Node try_start;
    public List<Node> catch_;

    public TryBlock(Node node) {
        super("Try-" + node.name, null);
        this.try_start = node;
        this.catch_ = new ArrayList<>();
    }

    /** Mirrors Python's {@code @property num} returning {@code try_start.num}. */
    @Override public int getNum() {
        return try_start != null ? try_start.num : super.getNum();
    }

    public void addCatchNode(Node node) {
        catch_.add(node);
    }

    public Object visit(Visitor visitor) {
        visitor.visitTryNode(this);
        return null;
    }

    @Override public String toString() {
        return "Try(" + name + ")[" + catch_ + "]";
    }
}
