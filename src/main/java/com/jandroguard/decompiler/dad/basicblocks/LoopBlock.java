package com.jandroguard.decompiler.dad.basicblocks;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/**
 * 1:1 port of {@code basic_blocks.py LoopBlock}.
 *
 * <p>Python's {@code self.cond} is duck-typed: it can hold either a
 * {@link Condition} (when constructed from short-circuit folding) or
 * a raw {@link Node} (when {@code while_block_struct} wraps an
 * existing block).  We mirror that with an {@code Object cond} and
 * dispatch the four delegating methods via {@code instanceof}.</p>
 */
public class LoopBlock extends CondBlock {

    public Object cond;

    public LoopBlock(String name, Object cond) {
        super(name, null);
        this.cond = cond;
    }

    @Override public List<IRForm> getIns() {
        if (cond instanceof Condition)  return ((Condition) cond).getIns();
        if (cond instanceof BasicBlock) return ((BasicBlock) cond).getIns();
        return Collections.emptyList();
    }

    @Override public void neg() {
        if (cond instanceof Condition)  { ((Condition) cond).neg();  return; }
        if (cond instanceof CondBlock)  { ((CondBlock) cond).neg();  return; }
        // Other shapes have no neg() — match python's AttributeError silently.
    }

    public List<Object[]> getLocWithInsCond() {
        if (cond instanceof Condition)  return ((Condition) cond).getLocWithIns();
        if (cond instanceof BasicBlock) return ((BasicBlock) cond).getLocWithIns();
        return Collections.emptyList();
    }

    @Override public Object visit(Visitor visitor) { return visitor.visitLoopNode(this); }

    /**
     * Python: {@code def visit_cond(self, visitor): return self.cond.visit_cond(visitor)}.
     * In our port {@link Condition} doesn't have its own {@code visitCond} – we
     * delegate through {@link Condition#visit(Visitor)} which produces the
     * same effect.  When {@code cond} is a {@link Node} we route through
     * its own {@code visit(Visitor)} – matching python where the wrapped
     * block's visit decides the IR shape.
     */
    @Override public Object visitCond(Visitor visitor) {
        // Python: self.cond.visit_cond(visitor).  Both Condition and
        // CondBlock define it in upstream; in our port Condition's
        // visit(Visitor) plays the role of Python's visit_cond
        // (delegates into the wrapped cond / chain).  CondBlock has its
        // own visitCond, which is what we want when while_block_struct
        // wrapped a real block as the loop's cond.
        if (cond instanceof Condition) return ((Condition) cond).visit(visitor);
        if (cond instanceof CondBlock) return ((CondBlock) cond).visitCond(visitor);
        return null;
    }

    @Override public void updateAttributeWith(Map<Node, Node> n_map) {
        super.updateAttributeWith(n_map);
        // Python: self.cond.update_attribute_with(n_map).  Only the Node
        // path defines it; Condition class itself doesn't and python would
        // raise AttributeError.  Mirror with an instanceof guard.
        if (cond instanceof Node) {
            ((Node) cond).updateAttributeWith(n_map);
        }
    }

    @Override public String toString() {
        if (looptype.is_pretest) {
            if (loop_nodes.contains(false_)) {
                return num + "-While(!" + name + ")[" + cond + "]";
            }
            return num + "-While(" + name + ")[" + cond + "]";
        }
        if (looptype.is_posttest) return num + "-DoWhile(" + name + ")[" + cond + "]";
        if (looptype.is_endless)  return num + "-WhileTrue(" + name + ")[" + cond + "]";
        return num + "-WhileNoType(" + name + ")";
    }
}
