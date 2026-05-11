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
        // Python's order is: capture node.ins[0], pop it, then call
        // super().__init__ with the post-pop list.  We have to call
        // super first (Java rule), so we capture and pop in the
        // helper and stash the captured instruction in a static slot,
        // then re-read it after super returns.  Keeping the order
        // intact is critical: previously the helper popped without
        // capturing and the field-init below re-read {@code ins[0]}
        // which now pointed at the second instruction – so
        // {@code exception_ins} ended up null on nearly every catch,
        // and the writer emitted {@code catch (X) {} } instead of
        // {@code catch (X v) {} }.  See README "Deliberate
        // enhancements over upstream" for the cosmetic / parity
        // implications.
        super("Catch-" + node.name, popExceptionInstruction(node));
        this.catch_start = node;
        this.catch_type = node.catch_type;
        this.exception_ins = CAPTURED_EXCEPTION.get();
        CAPTURED_EXCEPTION.remove();
    }

    /**
     * Per-thread slot used to ferry the popped exception instruction
     * across the {@code super(...)} call boundary without leaking
     * state between unrelated CatchBlock constructions.
     */
    private static final ThreadLocal<IRForm> CAPTURED_EXCEPTION = new ThreadLocal<>();

    private static java.util.List<IRForm> popExceptionInstruction(BasicBlock node) {
        if (!node.ins.isEmpty() && node.ins.get(0) instanceof MoveExceptionExpression) {
            // Capture before popping so the constructor can store it
            // on the new CatchBlock once super() returns.
            CAPTURED_EXCEPTION.set(node.ins.get(0));
            node.ins.remove(0);
        } else {
            CAPTURED_EXCEPTION.remove();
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
