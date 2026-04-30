package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

import com.jandroguard.decompiler.dad.Util;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * InstanceExpression}.
 *
 * <p>{@code arg.field} read.  Carries the field's type in
 * {@link #ftype} and the original class descriptor in
 * {@link #clsdesc}; {@link #cls} is already pretty-printed via
 * {@link Util#getType}.</p>
 */
public class InstanceExpression extends IRForm {

    public Object arg;
    public String cls;
    public String ftype;
    public String name;
    public String clsdesc;

    public InstanceExpression(IRForm arg, String klass, String ftype, String name) {
        super();
        this.arg = arg.getV();
        this.cls = Util.getType(klass);
        this.ftype = ftype;
        this.name = name;
        this.var_map.put(this.arg, arg);
        this.clsdesc = klass;
    }

    @Override public String getType() { return ftype; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(arg).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitGetInstance(var_map.get(arg), name, ftype);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.arg = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm argForm = var_map.get(arg);
        IRForm nf = (IRForm) _new;
        if (!(argForm.isConst() || argForm.isIdent())) {
            argForm.replace(old, _new);
        } else if (var_map.containsKey(old)) {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.arg = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        return var_map.get(arg) + "." + name;
    }
}
