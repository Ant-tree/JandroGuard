package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * MoveExceptionExpression}.
 *
 * <p>Pseudo-instruction that materialises the active exception into a
 * register at the head of a catch block.  Acts like an LHS-only
 * binding: defines a register but doesn't read any.</p>
 */
public class MoveExceptionExpression extends RefExpression {

    public MoveExceptionExpression(IRForm ref, String _type) {
        super(ref);
        this.type = _type;
        ref.setType(_type);
    }

    @Override public Object getLhs()        { return ref; }
    @Override public boolean hasSideEffect() { return true; }
    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }

    @Override public void replaceLhs(Object _new) {
        Variable v = (Variable) _new;
        this.var_map.remove(this.ref);
        this.ref = v.v;
        this.var_map.put(v.v, v);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitMoveException(var_map.get(ref), this);
    }

    @Override public String toString() {
        return "MOVE_EXCEPT " + var_map.get(ref);
    }
}
