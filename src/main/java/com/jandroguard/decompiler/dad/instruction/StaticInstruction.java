package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

import com.jandroguard.decompiler.dad.Util;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py StaticInstruction}.
 *
 * <p>{@code Class.field = rhs}: a static put.  Carries the field's
 * type ({@link #ftype}) and the resolved class name ({@link #cls},
 * already pretty-printed via {@link Util#getType}).  The original
 * dotted descriptor is preserved in {@link #clsdesc} for upstream
 * passes that need the raw form.</p>
 */
public class StaticInstruction extends IRForm {

    public Object rhs;
    public String cls;
    public String ftype;
    public String name;
    public String clsdesc;

    public StaticInstruction(IRForm rhs, String klass, String ftype, String name) {
        super();
        this.rhs = rhs.getV();
        this.cls = Util.getType(klass);
        this.ftype = ftype;
        this.name = name;
        this.var_map.put(this.rhs, rhs);
        this.clsdesc = klass;
    }

    @Override public boolean hasSideEffect() { return true; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(rhs).getUsedVars();
    }

    @Override public Object getLhs() { return null; }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitPutStatic(cls, name, var_map.get(rhs));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.rhs = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm rhsForm = var_map.get(rhs);
        IRForm nf = (IRForm) _new;
        if (!(rhsForm.isConst() || rhsForm.isIdent())) {
            rhsForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.rhs = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        return cls + "." + name + " = " + var_map.get(rhs);
    }
}
