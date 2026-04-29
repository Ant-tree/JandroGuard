package com.jandroguard.decompiler.instruction;

import java.util.List;

public class ConditionalZExpression extends IRForm {
    protected String op;
    protected Object arg;

    public ConditionalZExpression(String op, IRForm arg) {
        this.op = op;
        this.arg = ((Variable) arg).value();
        this.varMap.put(this.arg, arg);
    }

    @Override
    public IRForm getLhs() {
        return null;
    }

    @Override
    public boolean isCond() {
        return true;
    }

    @Override
    public List<Object> getUsedVars() {
        return varMap.get(arg).getUsedVars();
    }

    public void neg() {
        this.op = ConditionalExpression.CONDS.get(op);
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitCondzExpression(op, (IRForm) varMap.get(arg));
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
        return String.format("(IS %s 0, %s)", op, arg);
    }
}
