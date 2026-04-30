package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py BaseClass}.
 *
 * <p>An IR node referring to a class (e.g. {@code Foo.class} or the
 * receiver type of a static call site).  Visited as a base-class
 * literal.</p>
 */
public class BaseClass extends IRForm {

    public String v;       // 'c<name>' identifier token
    public String cls;     // class descriptor (Lcom/foo/Bar;)
    public String clsdesc; // optional descriptor

    public BaseClass(String name) {
        this(name, null);
    }

    public BaseClass(String name, String descriptor) {
        super();
        this.v = "c" + name;
        this.cls = name;
        this.clsdesc = descriptor;
    }

    @Override
    public boolean isConst() { return true; }

    @Override public Object getV() { return v; }

    @Override
    public Object visit(Visitor visitor) {
        return visitor.visitBaseClass(cls, cls);
    }

    @Override
    public String toString() {
        return "BASECLASS_" + cls;
    }
}
