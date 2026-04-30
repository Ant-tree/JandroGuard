package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py Variable}.
 *
 * <p>Represents a local variable (typically a Dalvik register slot
 * after register allocation).  Carries a {@code declared} flag the
 * writer uses to know whether to emit a type declaration before the
 * first write.</p>
 */
public class Variable extends IRForm {

    public Object v;            // raw register / variable identifier
    public boolean declared;
    public Object name;         // copy of v at construction time

    public Variable(Object value) {
        super();
        this.v = value;
        this.declared = false;
        this.type = null;
        this.name = value;
    }

    @Override
    public List<Object> getUsedVars() {
        // Python: `return [self.v]`
        List<Object> out = new ArrayList<>(1);
        out.add(v);
        return out;
    }

    @Override
    public boolean isIdent() { return true; }

    /** 1:1 port of {@code def value(self): return self.v}. */
    public Object value() { return v; }

    @Override public Object getV() { return v; }

    @Override
    public Object visit(Visitor visitor) {
        return visitor.visitVariable(this);
    }

    /** 1:1 port of {@code def visit_decl(self, visitor)}. */
    public Object visitDecl(Visitor visitor) {
        return visitor.visitDecl(this);
    }

    @Override
    public String toString() {
        return "VAR_" + name;
    }
}
