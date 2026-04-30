package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;
import java.util.Map;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py LoopBlock}. */
public class LoopBlock extends CondBlock {

    public Condition cond;

    public LoopBlock(String name, Condition cond) {
        super(name, null);
        this.cond = cond;
    }

    @Override public List<IRForm> getIns() { return cond.getIns(); }

    @Override public void neg() { cond.neg(); }

    public List<Object[]> getLocWithInsCond() { return cond.getLocWithIns(); }

    @Override public Object visit(Visitor visitor) { return visitor.visitLoopNode(this); }

    /**
     * Python: {@code def visit_cond(self, visitor): return self.cond.visit_cond(visitor)}.
     * In our port {@link Condition} doesn't have its own {@code visitCond} – we
     * delegate through {@link Condition#visit(Visitor)} which produces the
     * same effect (visits the short-circuit chain).
     */
    @Override public Object visitCond(Visitor visitor) {
        return cond.visit(visitor);
    }

    @Override public void updateAttributeWith(Map<Node, Node> n_map) {
        super.updateAttributeWith(n_map);
        // Python: self.cond.update_attribute_with(n_map).  Condition itself
        // doesn't define this in upstream; the call would AttributeError if
        // ever taken.  Mirror the call as a reflective best-effort: invoke
        // the method when present, otherwise no-op.  This keeps us byte-for-
        // byte aligned with the reachable upstream paths (where Condition
        // is a CondBlock, which DOES have it).
        try {
            cond.getClass().getMethod("updateAttributeWith", Map.class).invoke(cond, n_map);
        } catch (ReflectiveOperationException ignored) {
            // Condition class doesn't define it – matches Python AttributeError.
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
