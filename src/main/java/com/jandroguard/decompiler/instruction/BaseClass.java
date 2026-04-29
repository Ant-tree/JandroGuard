package com.jandroguard.decompiler.instruction;

public class BaseClass extends IRForm {
    private final String cls;
    private final String clsdesc;

    public BaseClass(String name) { this(name, null); }
    public BaseClass(String name, String descriptor) {
        this.cls = name;
        this.clsdesc = descriptor;
    }

    @Override public boolean isConst() { return true; }
    public String getCls() { return cls; }
    public Object value() { return "c" + cls; }

    @Override public String toString() { return "BASECLASS_" + cls; }
}
