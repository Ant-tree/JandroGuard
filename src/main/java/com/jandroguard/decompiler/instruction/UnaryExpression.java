package com.jandroguard.decompiler.instruction;

import java.util.List;

public class UnaryExpression extends IRForm {
    protected String op;
    protected Object arg;

    public UnaryExpression(String op, IRForm arg, String type) {
        this.op = op;
        this.arg = ((Variable) arg).value();
        this.varMap.put(this.arg, arg);
        this.type = type;
    }

    /** Get the operator. */
    public String getOp() {
        return op;
    }

    /** Get the argument. */
    public IRForm getArg() {
        return (IRForm) varMap.get(arg);
    }

    @Override
    public String getType() {
        return varMap.get(arg).getType();
    }

    @Override
    public List<Object> getUsedVars() {
        return varMap.get(arg).getUsedVars();
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitUnaryExpression(op, (IRForm) varMap.get(arg));
        }
    }

    @Override
    public void replaceVar(Object old, IRForm newForm) {
        arg = ((Variable) newForm).value();
        varMap.remove(old);
        varMap.put(((Variable) newForm).value(), newForm);
    }

    @Override
    public void replace(Object old, IRForm newForm) {
        if (varMap.containsKey(arg)) {
            IRForm oldForm = varMap.get(arg);
            if (!oldForm.isConst() && !oldForm.isIdent()) {
                oldForm.replace(old, newForm);
            } else if (varMap.containsKey(old)) {
                if (newForm.isIdent()) {
                    arg = ((Variable) newForm).value();
                }
                varMap.put(old, newForm);
            }
        } else {
            varMap.get(arg).replace(old, newForm);
        }
    }

    @Override
    public String toString() {
        return String.format("(%s, %s)", op, arg);
    }
}
