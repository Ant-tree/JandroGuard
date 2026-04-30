package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

import com.jandroguard.decompiler.dad.Util;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * CheckCastExpression}.
 *
 * <p>A {@code (Type) arg} cast.  Visit dispatches the IR-resolved
 * argument plus the pretty-printed Java type ({@link Util#getType}).</p>
 */
public class CheckCastExpression extends IRForm {

    public Object arg;
    public String clsdesc;

    public CheckCastExpression(IRForm arg, String _type) {
        this(arg, _type, null);
    }

    public CheckCastExpression(IRForm arg, String _type, String descriptor) {
        super();
        this.arg = arg.getV();
        this.var_map.put(this.arg, arg);
        this.type = descriptor;
        this.clsdesc = descriptor;
        // Note: Python sets self.type = descriptor (NOT _type) – we mirror
        // verbatim.  _type is currently unused for symmetry with upstream.
    }

    @Override public boolean isConst() {
        return var_map.get(arg).isConst();
    }

    @Override public List<Object> getUsedVars() {
        return var_map.get(arg).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitCheckCast(var_map.get(arg), Util.getType(type));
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
        } else {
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
        return "CAST(" + type + ") " + var_map.get(arg);
    }
}
