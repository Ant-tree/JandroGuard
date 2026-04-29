package com.jandroguard.decompiler.instruction;

public class BinaryCompExpression extends BinaryExpression {
    public BinaryCompExpression(String op, IRForm arg1, IRForm arg2, String type) {
        super(op, arg1, arg2, type);
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitCondExpression(op, (IRForm) varMap.get(arg1), (IRForm) varMap.get(arg2));
        }
    }
}
