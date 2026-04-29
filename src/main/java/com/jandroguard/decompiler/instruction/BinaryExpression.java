package com.jandroguard.decompiler.instruction;

import java.util.*;
import java.util.stream.Collectors;

public class BinaryExpression extends IRForm {
    protected String op;
    protected Object arg1;
    protected Object arg2;

    public BinaryExpression(String op, IRForm arg1, IRForm arg2, String type) {
        this.op = op;
        this.arg1 = ((Variable) arg1).value();
        this.arg2 = ((Variable) arg2).value();
        this.varMap.put(this.arg1, arg1);
        this.varMap.put(this.arg2, arg2);
        this.type = type;
    }

    /** Get the operator. */
    public String getOp() {
        return op;
    }

    /** Get the first argument. */
    public IRForm getArg1() {
        return (IRForm) varMap.get(arg1);
    }

    /** Get the second argument. */
    public IRForm getArg2() {
        return (IRForm) varMap.get(arg2);
    }

    @Override
    public boolean hasSideEffect() {
        return varMap.get(arg1).hasSideEffect() || varMap.get(arg2).hasSideEffect();
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> usedVars = new HashSet<>();
        usedVars.addAll(varMap.get(arg1).getUsedVars());
        usedVars.addAll(varMap.get(arg2).getUsedVars());
        return new ArrayList<>(usedVars);
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitBinaryExpression(op, (IRForm) varMap.get(arg1), (IRForm) varMap.get(arg2));
        }
    }

    @Override
    public void replaceVar(Object old, IRForm newForm) {
        if (arg1.equals(old)) {
            arg1 = ((Variable) newForm).value();
        }
        if (arg2.equals(old)) {
            arg2 = ((Variable) newForm).value();
        }
        varMap.remove(old);
        varMap.put(((Variable) newForm).value(), newForm);
    }

    @Override
    public void replace(Object old, IRForm newForm) {
        if (varMap.containsKey(old)) {
            IRForm oldForm = varMap.get(old);
            if (!oldForm.isConst() && !oldForm.isIdent()) {
                oldForm.replace(old, newForm);
            } else {
                if (newForm.isIdent()) {
                    if (arg1.equals(old)) {
                        arg1 = ((Variable) newForm).value();
                    }
                    if (arg2.equals(old)) {
                        arg2 = ((Variable) newForm).value();
                    }
                }
                varMap.put(old, newForm);
            }
        } else {
            varMap.get(arg1).replace(old, newForm);
            varMap.get(arg2).replace(old, newForm);
        }
    }

    @Override
    public String toString() {
        return String.format("(%s %s %s)", op, arg1, arg2);
    }
}
