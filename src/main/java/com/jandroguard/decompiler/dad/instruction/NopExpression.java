package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py NopExpression}.
 *
 * <p>Python's {@code __init__} is just {@code pass} – it deliberately
 * skips {@code super().__init__()} so a NopExpression has no
 * {@code var_map} or {@code type} attributes at runtime.  Java's
 * implicit {@code super()} call gives us those fields anyway; the
 * difference is harmless because no caller reads them.  Comment kept
 * here so future readers don't go looking for the missing init.</p>
 */
public class NopExpression extends IRForm {

    public NopExpression() {
        // Python skips super().__init__(); Java cannot.  The base-class
        // fields are still initialised (var_map, type) but that is
        // never observed externally.
    }

    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }

    @Override public Object getLhs() { return null; }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitNop();
    }
}
