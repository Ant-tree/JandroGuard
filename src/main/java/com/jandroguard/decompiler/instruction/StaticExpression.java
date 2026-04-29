package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.util.Util;
import java.util.*;

public class StaticExpression extends IRForm {
    private String cls;
    private String ftype;
    private String name;
    private String clsdesc;

    public StaticExpression(String clsName, String fieldType, String fieldName) {
        this.cls = Util.getType(clsName);
        this.ftype = fieldType;
        this.name = fieldName;
        this.clsdesc = clsName;
        this.type = fieldType;
    }

    /** Get the field name. */
    public String getField() {
        return name;
    }

    @Override
    public String getType() {
        return ftype;
    }

    @Override
    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public void replace(Object old, IRForm newVar) {
        // no-op for static expression
    }

    @Override
    public String toString() {
        return cls + "." + name;
    }
}
