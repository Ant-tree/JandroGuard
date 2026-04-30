package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py MoveExpression}.
 *
 * <p>A direct register copy {@code lhs = rhs}.  Both operands have to
 * be IR identifiers (typically {@link Variable} subclasses).</p>
 */
public class MoveExpression extends IRForm {

    public Object lhs;
    public Object rhs;

    public MoveExpression(IRForm lhs, IRForm rhs) {
        super();
        this.lhs = lhs.getV();
        this.rhs = rhs.getV();
        this.var_map.put(this.lhs, lhs);
        this.var_map.put(this.rhs, rhs);
        lhs.setType(rhs.getType());
    }

    @Override public boolean hasSideEffect() { return false; }

    @Override public boolean isCall() {
        return var_map.get(rhs).isCall();
    }

    @Override public List<Object> getUsedVars() {
        return var_map.get(rhs).getUsedVars();
    }

    /** Python returns the rhs IRForm directly (overrides base's empty list). */
    @Override public Object getRhs() { return var_map.get(rhs); }

    @Override public Object getLhs() { return lhs; }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitMove(var_map.get(lhs), var_map.get(rhs));
    }

    @Override public void replace(Object old, Object _new) {
        IRForm rhsForm = var_map.get(rhs);
        Variable nv = (_new instanceof Variable) ? (Variable) _new : null;
        IRForm nf  = (IRForm) _new;
        if (!(rhsForm.isConst() || rhsForm.isIdent())) {
            rhsForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Object newKey = nv.value();
                var_map.put(newKey, nf);
                this.rhs = newKey;
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public void replaceLhs(Object _new) {
        Variable v = (Variable) _new;
        if (!java.util.Objects.equals(this.lhs, this.rhs)) {
            this.var_map.remove(this.lhs);
        }
        this.lhs = v.v;
        this.var_map.put(v.v, v);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (!java.util.Objects.equals(this.lhs, old)) {
            this.var_map.remove(old);
        }
        this.rhs = v.v;
        this.var_map.put(v.v, v);
    }

    @Override public String toString() {
        return var_map.get(lhs) + " = " + var_map.get(rhs);
    }
}
