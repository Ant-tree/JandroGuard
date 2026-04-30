package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py MoveResultExpression}.
 *
 * <p>The pseudo-move that materialises the result of an invoke into a
 * register.  Same shape as {@link MoveExpression} but visits as
 * {@code visit_move_result} and forwards {@code is_propagable} /
 * {@code has_side_effect} to the underlying RHS expression.</p>
 */
public class MoveResultExpression extends MoveExpression {

    public MoveResultExpression(IRForm lhs, IRForm rhs) {
        super(lhs, rhs);
    }

    @Override public boolean isPropagable() {
        return var_map.get(rhs).isPropagable();
    }

    @Override public boolean hasSideEffect() {
        return var_map.get(rhs).hasSideEffect();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitMoveResult(var_map.get(lhs), var_map.get(rhs));
    }

    @Override public String toString() {
        return var_map.get(lhs) + " = " + var_map.get(rhs);
    }
}
