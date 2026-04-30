package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py ThisParam}.
 *
 * <p>The implicit {@code this} (or {@code super}) receiver of an
 * instance method.  Visits as {@code visit_super()} when
 * {@link #super_} is set, otherwise {@code visit_this()}.</p>
 */
public class ThisParam extends Param {

    public boolean super_;

    public ThisParam(Object value, String atype) {
        super(value, atype);
        this.this_ = true;
        this.super_ = false;
    }

    @Override
    public Object visit(Visitor visitor) {
        if (super_) {
            return visitor.visitSuper();
        }
        return visitor.visitThis();
    }

    @Override
    public String toString() {
        return "THIS";
    }
}
