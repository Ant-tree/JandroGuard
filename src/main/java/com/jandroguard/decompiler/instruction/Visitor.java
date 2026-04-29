package com.jandroguard.decompiler.instruction;

public interface Visitor {
    Object visitBinaryExpression(String op, IRForm arg1, IRForm arg2);
    Object visitCondExpression(String op, IRForm arg1, IRForm arg2);
    Object visitUnaryExpression(String op, IRForm arg);
    Object visitCast(String op, IRForm arg);
    Object visitCondzExpression(String op, IRForm arg);
}
