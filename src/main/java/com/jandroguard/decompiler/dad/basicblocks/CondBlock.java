package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;
import java.util.Map;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.ConditionalExpression;
import com.jandroguard.decompiler.dad.instruction.ConditionalZExpression;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py CondBlock}. */
public class CondBlock extends BasicBlock {

    public Node true_;
    public Node false_;
    /** Branch offset of the terminating if-XXX (used by build_node_from_block). */
    public int off_last_ins;

    public CondBlock(String name, List<IRForm> block_ins) {
        super(name, block_ins);
        this.true_ = null;
        this.false_ = null;
        this.type.setCond(true);
    }

    @Override public void updateAttributeWith(Map<Node, Node> n_map) {
        super.updateAttributeWith(n_map);
        this.true_ = n_map.getOrDefault(this.true_, this.true_);
        this.false_ = n_map.getOrDefault(this.false_, this.false_);
    }

    /**
     * 1:1 port of {@code neg}.  Asserts there's exactly one IR
     * (the conditional) and flips its operator via the IR's
     * {@code neg()} method.
     */
    public void neg() {
        if (ins.size() != 1) {
            throw new IllegalStateException("Condition should have only 1 instruction !");
        }
        IRForm last = ins.get(ins.size() - 1);
        if (last instanceof ConditionalExpression) {
            ((ConditionalExpression) last).neg();
        } else if (last instanceof ConditionalZExpression) {
            ((ConditionalZExpression) last).neg();
        } else {
            throw new IllegalStateException(
                    "CondBlock.neg(): IR is not a Conditional* form: " + last);
        }
    }

    public Object visit(Visitor visitor) { return visitor.visitCondNode(this); }

    /** 1:1 port of {@code visit_cond} – delegates to the contained IR. */
    public Object visitCond(Visitor visitor) {
        if (ins.size() != 1) {
            throw new IllegalStateException("Condition should have only 1 instruction !");
        }
        return visitor.visitIns(ins.get(ins.size() - 1));
    }

    @Override public String toString() {
        return num + "-If(" + name + ")";
    }
}
