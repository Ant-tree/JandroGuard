package com.jandroguard.decompiler.instruction;

import java.util.List;

public class CastExpression extends UnaryExpression {
    private String clsdesc;

    public CastExpression(String op, String atype, IRForm arg) {
        super(op, arg, atype);
        this.clsdesc = atype;
    }

    /** Get the argument (inherited from UnaryExpression). */
    // getArg() is inherited from UnaryExpression

    @Override
    public boolean isConst() {
        return varMap.get(arg).isConst();
    }

    @Override
    public String getType() {
        return type;
    }

    @Override
    public List<Object> getUsedVars() {
        return varMap.get(arg).getUsedVars();
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitCast(op, (IRForm) varMap.get(arg));
        }
    }

    @Override
    public String toString() {
        return String.format("CAST_%s(%s)", op, arg);
    }
}
