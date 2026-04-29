package com.jandroguard.decompiler.instruction;

/**
 * Represents a method parameter.
 */
public class Param extends Variable {
    protected boolean isThis;

    public Param(Object value, String atype) {
        super(value);
        this.declared = true;
        this.type = atype;
        this.isThis = false;
    }

    public Param(String name, Object value, String atype) {
        super(value);
        this.declared = true;
        this.type = atype;
        this.isThis = false;
        this.name = name;
    }

    @Override public boolean isConst() { return true; }
    public boolean isThis() { return isThis; }

    @Override
    public String toString() { return "PARAM_" + name; }
}
