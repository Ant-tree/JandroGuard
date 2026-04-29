package com.jandroguard.decompiler.instruction;

import java.util.*;

public class Constant extends IRForm {
    private final Object cst;
    private final Object cst2;
    private final String clsdesc;

    public Constant(Object value, String atype) {
        this(value, atype, null, null);
    }

    public Constant(Object value, String atype, Object intValue, String descriptor) {
        this.cst = value;
        this.cst2 = intValue != null ? intValue : value;
        this.type = atype;
        this.clsdesc = descriptor;
    }

    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }
    @Override public boolean isConst() { return true; }
    public Object getValue() { return cst; }
    public Object getIntValue() { return cst2; }
    public String getClsdesc() { return clsdesc; }

    @Override public String toString() { return "CST_" + cst; }
}
