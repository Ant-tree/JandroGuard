package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * NewArrayExpression}.
 *
 * <p>{@code new T[size]}.  Marked non-propagable (the optimiser may not
 * inline the allocation into a use site because it has identity).</p>
 */
public class NewArrayExpression extends ArrayExpression {

    public Object size;

    public NewArrayExpression(IRForm asize, String atype) {
        super();
        this.size = asize.getV();
        this.type = atype;
        this.var_map.put(this.size, asize);
    }

    @Override public boolean isPropagable() { return false; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(size).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitNewArray(type, var_map.get(size));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.size = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm sizeForm = var_map.get(size);
        IRForm nf = (IRForm) _new;
        if (!(sizeForm.isConst() || sizeForm.isIdent())) {
            sizeForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.size = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        return "NEWARRAY_" + type + "[" + var_map.get(size) + "]";
    }
}
