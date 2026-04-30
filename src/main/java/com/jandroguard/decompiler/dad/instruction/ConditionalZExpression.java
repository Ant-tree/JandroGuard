package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ConditionalZExpression}.
 *
 * <p>Single-operand conditional ({@code if-eqz}, {@code if-nez}, …).
 * Shares the {@link ConditionalExpression#CONDS} negation table.</p>
 */
public class ConditionalZExpression extends IRForm {

    public String op;
    public Object arg;

    public ConditionalZExpression(String op, IRForm arg) {
        super();
        this.op = op;
        this.arg = arg.getV();
        this.var_map.put(this.arg, arg);
    }

    @Override public Object getLhs() { return null; }
    @Override public boolean isCond() { return true; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(arg).getUsedVars();
    }

    /** 1:1 port of {@code def neg(self): self.op = CONDS[self.op]}. */
    public void neg() {
        this.op = ConditionalExpression.CONDS.get(this.op);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitCondzExpression(op, var_map.get(arg));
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
        return "(IS" + op + "0, " + var_map.get(arg) + ")";
    }
}
