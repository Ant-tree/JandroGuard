package com.jandroguard.decompiler.dad.instruction;

import com.jandroguard.decompiler.dad.Util;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * StaticExpression}.
 *
 * <p>{@code Class.field} read.  Like {@link InstanceExpression} but
 * with no {@code arg} register; {@link #replace} is intentionally a
 * no-op (matches Python's {@code def replace(self, old, new): pass}).</p>
 */
public class StaticExpression extends IRForm {

    public String cls;
    public String ftype;
    public String name;
    public String clsdesc;

    public StaticExpression(String cls_name, String field_type, String field_name) {
        super();
        this.cls = Util.getType(cls_name);
        this.ftype = field_type;
        this.name = field_name;
        this.clsdesc = cls_name;
    }

    @Override public String getType() { return ftype; }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitGetStatic(cls, name);
    }

    @Override public void replace(Object old, Object _new) { /* no-op */ }

    @Override public String toString() {
        return cls + "." + name;
    }
}
