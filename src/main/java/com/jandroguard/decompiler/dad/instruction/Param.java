package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py Param}.
 *
 * <p>A method parameter.  Subclass of {@link Variable} that pre-marks
 * itself as already declared (the writer doesn't emit a type
 * declaration for parameters – they're declared in the signature).</p>
 */
public class Param extends Variable {

    public boolean this_;

    public Param(Object value, String atype) {
        super(value);
        this.declared = true;
        this.type = atype;
        this.this_ = false;
    }

    @Override
    public boolean isConst() { return true; }

    @Override
    public Object visit(Visitor visitor) {
        return visitor.visitParam(this.v, this.type);
    }

    @Override
    public String toString() {
        return "PARAM_" + name;
    }
}
