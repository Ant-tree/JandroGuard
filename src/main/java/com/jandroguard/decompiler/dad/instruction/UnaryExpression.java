package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py UnaryExpression}.
 *
 * <p>{@code op arg} – negations, type conversions before
 * {@link CastExpression} took over, etc.</p>
 */
public class UnaryExpression extends IRForm {

    public String op;
    public Object arg;

    public UnaryExpression(String op, IRForm arg, String _type) {
        super();
        this.op = op;
        this.arg = arg.getV();
        this.var_map.put(this.arg, arg);
        this.type = _type;
    }

    @Override public String getType() {
        return var_map.get(arg).getType();
    }

    @Override public List<Object> getUsedVars() {
        return var_map.get(arg).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitUnaryExpression(op, var_map.get(arg));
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
            // Python uses `elif old in v_m` – stays inside the same branch
            // so a const/ident arg only replaces if `old` is actually
            // present in the var_map.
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
        return "(" + op + ", " + var_map.get(arg) + ")";
    }
}
