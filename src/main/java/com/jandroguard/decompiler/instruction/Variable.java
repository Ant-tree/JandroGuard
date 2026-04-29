package com.jandroguard.decompiler.instruction;

import java.util.*;

/**
 * Represents a register variable in the decompiler IR.
 */
public class Variable extends IRForm {
    protected Object v;
    protected boolean declared;
    protected String name;

    public Variable(Object value) {
        this.v = value;
        this.declared = false;
        this.type = null;
        this.name = String.valueOf(value);
    }

    @Override public List<Object> getUsedVars() { return Collections.singletonList(v); }
    @Override public boolean isIdent() { return true; }
    public Object value() { return v; }
    public boolean isDeclared() { return declared; }
    public void setDeclared(boolean declared) { this.declared = declared; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    @Override
    public void visit(Object visitor) {}

    @Override
    public String toString() { return "VAR_" + name; }
}
