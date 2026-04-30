package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py ArrayExpression}.
 *
 * <p>An empty marker base class shared by every array-related IR
 * ({@link ArrayLoadExpression}, {@link ArrayLengthExpression},
 * {@link NewArrayExpression}, {@link FilledArrayExpression},
 * {@link FillArrayExpression}).  Adds nothing on top of {@link IRForm}
 * but provides a common {@code instanceof} hook for the writer / DAST
 * dispatch.</p>
 */
public class ArrayExpression extends IRForm {

    public ArrayExpression() {
        super();
    }
}
