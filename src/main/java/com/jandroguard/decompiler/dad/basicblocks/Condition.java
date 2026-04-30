package com.jandroguard.decompiler.dad.basicblocks;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/**
 * 1:1 port of {@code basic_blocks.py Condition}.
 *
 * <p>A node in the short-circuit condition tree.  Each node is either
 * a leaf (carrying a {@link CondBlock}) or an inner node combining
 * two sub-conditions with {@code &&} (when {@link #isand} is true) or
 * {@code ||} (otherwise), optionally negated via {@link #isnot}.</p>
 *
 * <p>Sub-conditions are typed loosely as {@link Object} – they may be
 * either nested {@link Condition} instances or {@link CondBlock}
 * leaves.  Both expose {@code get_ins()}, {@code get_loc_with_ins()},
 * and {@code neg()} via duck typing.  The Java port reflectively
 * dispatches the same way to keep the contract identical.</p>
 */
public class Condition {

    public Object cond1;
    public Object cond2;
    public boolean isand;
    public boolean isnot;

    public Condition(Object cond1, Object cond2, boolean isand, boolean isnot) {
        this.cond1 = cond1;
        this.cond2 = cond2;
        this.isand = isand;
        this.isnot = isnot;
    }

    /** 1:1 port of {@code neg}. */
    public void neg() {
        this.isand = !this.isand;
        callNeg(cond1);
        callNeg(cond2);
    }

    /** 1:1 port of {@code get_ins}. */
    public List<IRForm> getIns() {
        List<IRForm> lins = new ArrayList<>();
        lins.addAll(callGetIns(cond1));
        lins.addAll(callGetIns(cond2));
        return lins;
    }

    /** 1:1 port of {@code get_loc_with_ins}. */
    public List<Object[]> getLocWithIns() {
        List<Object[]> loc_ins = new ArrayList<>();
        loc_ins.addAll(callGetLocWithIns(cond1));
        loc_ins.addAll(callGetLocWithIns(cond2));
        return loc_ins;
    }

    public Object visit(Visitor visitor) {
        return visitor.visitShortCircuitCondition(isnot, isand, cond1, cond2);
    }

    @Override public String toString() {
        String op = isand ? "&&" : "||";
        if (isnot) {
            return "!" + cond1 + " " + op + " " + cond2;
        }
        return cond1 + " " + op + " " + cond2;
    }

    // --- duck-typed dispatch helpers ----------------------------------

    @SuppressWarnings("unchecked")
    private static List<IRForm> callGetIns(Object o) {
        try {
            return (List<IRForm>) o.getClass().getMethod("getIns").invoke(o);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Condition operand has no getIns(): " + o, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> callGetLocWithIns(Object o) {
        try {
            return (List<Object[]>) o.getClass().getMethod("getLocWithIns").invoke(o);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Condition operand has no getLocWithIns(): " + o, e);
        }
    }

    private static void callNeg(Object o) {
        try {
            o.getClass().getMethod("neg").invoke(o);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Condition operand has no neg(): " + o, e);
        }
    }
}
