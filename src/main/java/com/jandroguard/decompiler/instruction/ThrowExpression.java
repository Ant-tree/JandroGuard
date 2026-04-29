package com.jandroguard.decompiler.instruction;
import java.util.*;

public class ThrowExpression extends RefExpression {
    public ThrowExpression(IRForm ref) { super(ref); }

    /** Get the exception argument. */
    public IRForm getArg() {
        if (ref == null) {
            return null;
        }
        return (IRForm) varMap.get(ref);
    }

    @Override public String toString() { return "Throw " + varMap.get(this.ref); }
}
