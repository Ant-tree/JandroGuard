package com.jandroguard.decompiler.instruction;
import java.util.*;

public class MoveExceptionExpression extends RefExpression {
    public MoveExceptionExpression(IRForm refVar, String exType) {
        super(refVar);
        this.type = exType;
        if (refVar instanceof Variable) ((Variable) refVar).setType(exType);
    }

    @Override public Object getLhs() { return ref; }
    @Override public boolean hasSideEffect() { return true; }
    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }

    @Override public void replaceLhs(IRForm n) {
        if (n instanceof Variable) {
            Variable v = (Variable) n;
            varMap.remove(ref);
            ref = v.value();
            varMap.put(v.value(), n);
        }
    }

    @Override public String toString() { return "MOVE_EXCEPT " + varMap.get(ref); }
}
