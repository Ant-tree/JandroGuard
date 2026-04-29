package com.jandroguard.decompiler.instruction;

/**
 * Represents the 'this' parameter.
 */
public class ThisParam extends Param {
    private boolean isSuper;

    public ThisParam(Object value, String atype) {
        super(value, atype);
        this.isThis = true;
        this.isSuper = false;
    }

    public boolean isSuper() { return isSuper; }
    public void setSuper(boolean isSuper) { this.isSuper = isSuper; }

    @Override
    public String toString() { return "THIS"; }
}
