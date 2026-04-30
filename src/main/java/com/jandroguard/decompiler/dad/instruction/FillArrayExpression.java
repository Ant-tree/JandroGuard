package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * FillArrayExpression}.
 *
 * <p>The {@code fill-array-data} side of an array literal: stores
 * the data payload ({@link #value}) that gets copied into the register
 * pointed at by {@link #reg}.  Non-propagable.</p>
 *
 * <p>Note: {@link #getRhs()} returns the register identifier rather
 * than the IRForm – this is verbatim with Python's
 * {@code def get_rhs(self): return self.reg}.</p>
 */
public class FillArrayExpression extends ArrayExpression {

    public Object reg;
    public Object value;

    public FillArrayExpression(IRForm reg, Object value) {
        super();
        this.reg = reg.getV();
        this.var_map.put(this.reg, reg);
        this.value = value;
    }

    @Override public boolean isPropagable() { return false; }

    /** Python returns the register identifier (NOT the IR) – verbatim. */
    @Override public Object getRhs() { return reg; }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.reg = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm regForm = var_map.get(reg);
        IRForm nf = (IRForm) _new;
        if (!(regForm.isConst() || regForm.isIdent())) {
            regForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.reg = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public List<Object> getUsedVars() {
        return var_map.get(reg).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitFillArray(var_map.get(reg), value);
    }
}
