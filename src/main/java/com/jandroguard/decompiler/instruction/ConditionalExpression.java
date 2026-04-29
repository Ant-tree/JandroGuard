package com.jandroguard.decompiler.instruction;

import java.util.*;
import java.util.stream.Collectors;

public class ConditionalExpression extends IRForm {
    protected String op;
    protected Object arg1;
    protected Object arg2;

    static final Map<String, String> CONDS = new HashMap<>();
    static {
        CONDS.put("==", "!=");
        CONDS.put("!=", "==");
        CONDS.put("<", ">=");
        CONDS.put("<=", ">");
        CONDS.put(">=", "<");
        CONDS.put(">", "<=");
    }

    public ConditionalExpression(String op, IRForm arg1, IRForm arg2) {
        this.op = op;
        this.arg1 = ((Variable) arg1).value();
        this.arg2 = ((Variable) arg2).value();
        this.varMap.put(this.arg1, arg1);
        this.varMap.put(this.arg2, arg2);
    }

    @Override
    public IRForm getLhs() {
        return null;
    }

    public IRForm getCond() {
        return this;
    }

    public IRForm getTrueExpr() {
        return null;
    }

    public IRForm getFalseExpr() {
        return null;
    }

    @Override
    public boolean isCond() {
        return true;
    }

    @Override
    public List<Object> getUsedVars() {
        Set<Object> usedVars = new HashSet<>();
        usedVars.addAll(varMap.get(arg1).getUsedVars());
        usedVars.addAll(varMap.get(arg2).getUsedVars());
        return new ArrayList<>(usedVars);
    }

    public void neg() {
        this.op = CONDS.get(op);
    }

    @Override
    public void visit(Object visitor) {
        if (visitor instanceof Visitor) {
            ((Visitor) visitor).visitCondExpression(op, (IRForm) varMap.get(arg1), (IRForm) varMap.get(arg2));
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
        return String.format("COND(%s, %s, %s)", op, arg1, arg2);
    }
}
