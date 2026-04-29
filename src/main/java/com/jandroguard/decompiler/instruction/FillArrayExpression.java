package com.jandroguard.decompiler.instruction;

import java.util.*;

public class FillArrayExpression extends IRForm {
    private Object reg;
    private Object value;

    public FillArrayExpression(IRForm regForm, Object payloadValue) {
        this.reg = "reg";
        this.value = payloadValue;
        varMap.put(reg, regForm);
    }

    @Override
    public boolean isPropagable() {
        return false;
    }

    @Override
    public IRForm getRhs() {
        return (IRForm) varMap.get(reg);
    }

    @Override
    public List<Object> getUsedVars() {
        return ((IRForm) varMap.get(reg)).getUsedVars();
    }

    @Override
    public void replaceVar(Object old, IRForm newForm) {
        if (reg.equals(old)) {
            if (newForm instanceof Variable) {
                reg = ((Variable) newForm).v;
            }
            varMap.remove(old);
            varMap.put(reg, newForm);
        }
    }

    @Override
    public void replace(Object old, IRForm newForm) {
        if (varMap.containsKey(old)) {
            if (newForm.isConst() || newForm.isIdent()) {
                replaceVar(old, newForm);
            } else {
                replaceVar(old, newForm);
            }
        } else {
            IRForm regForm = varMap.get(reg);
            if (regForm != null) {
                regForm.replace(old, newForm);
            }
        }
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return "FILLARRAY(reg, value)";
    }
}
