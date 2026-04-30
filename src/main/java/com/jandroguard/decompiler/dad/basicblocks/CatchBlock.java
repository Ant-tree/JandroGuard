package com.jandroguard.decompiler.dad.basicblocks;

import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.MoveExceptionExpression;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/**
 * 1:1 port of {@code basic_blocks.py CatchBlock}.
 *
 * <p>If the source block's first instruction is a {@link
 * MoveExceptionExpression}, Python pops it off and stores it on the
 * catch block as {@link #exception_ins} so the writer can render it
 * separately.  Otherwise {@link #visitException(Visitor)} writes the
 * raw caught-type descriptor.</p>
 */
public class CatchBlock extends BasicBlock {

    public BasicBlock catch_start;
    public IRForm exception_ins;

    public CatchBlock(BasicBlock node) {
        // Python computes ins-after-pop _before_ the super().__init__ call.
        // Since Java's `this` is unavailable until super completes, we
        // emulate by performing the pop inline before invoking super.
        super("Catch-" + node.name, popExceptionInstruction(node));
        this.catch_start = node;
        this.catch_type = node.catch_type;
        IRForm first = !node.ins.isEmpty() ? node.ins.get(0) : null;
        if (first instanceof MoveExceptionExpression) {
            this.exception_ins = first;
            // Python pops it from the caller's list as a side-effect.  Our
            // popExceptionInstruction did the same up-front.
        } else {
            this.exception_ins = null;
        }
    }

    private static java.util.List<IRForm> popExceptionInstruction(BasicBlock node) {
        if (!node.ins.isEmpty() && node.ins.get(0) instanceof MoveExceptionExpression) {
            // Mirror Python's {@code node.ins.pop(0)} side-effect.
            node.ins.remove(0);
        }
        return node.ins;
    }

    public Object visit(Visitor visitor) {
        visitor.visitCatchNode(this);
        return null;
    }

    /** 1:1 port of {@code visit_exception}. */
    public void visitException(Visitor visitor) {
        if (exception_ins != null) {
            visitor.visitIns(exception_ins);
        } else {
            visitor.write(Util.getType(catch_type));
        }
    }

    @Override public String toString() {
        return "Catch(" + name + ")";
    }
}
