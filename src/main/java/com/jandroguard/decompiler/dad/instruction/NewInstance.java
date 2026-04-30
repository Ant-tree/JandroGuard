package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py NewInstance}.
 *
 * <p>The "raw" allocation node (before any constructor invocation).
 * Its {@code visit} dispatches to {@code visit_new(type, data=self)}.
 * Python's {@code replace} is a no-op so the optimiser doesn't ever
 * mutate it.</p>
 */
public class NewInstance extends IRForm {

    public NewInstance(String ins_type) {
        super();
        this.type = ins_type;
    }

    @Override public String getType() { return type; }

    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitNew(type, this);
    }

    /** Python: {@code def replace(self, old, new): pass} – no-op. */
    @Override public void replace(Object old, Object _new) { /* no-op */ }

    @Override public String toString() {
        return "NEW(" + type + ")";
    }
}
