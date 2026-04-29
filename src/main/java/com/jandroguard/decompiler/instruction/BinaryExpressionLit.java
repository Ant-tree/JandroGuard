package com.jandroguard.decompiler.instruction;

public class BinaryExpressionLit extends BinaryExpression {
    public BinaryExpressionLit(String op, IRForm arg1, IRForm arg2) {
        super(op, arg1, arg2, "I");
    }
}
