package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py ReturnInstruction}.
 *
 * <p>{@code return-void} when {@link #arg} is {@code null}, otherwise
 * {@code return <arg>}.  Mirrors Python's two-stage init: the original
 * {@code arg} is stored once for null-check and then re-assigned to
 * its identifier ({@code arg.v}) so {@link #var_map} can resolve it.</p>
 */
public class ReturnInstruction extends IRForm {

    /** {@code null} (return-void) or a key into {@link #var_map}. */
    public Object arg;

    public ReturnInstruction(IRForm arg) {
        super();
        this.arg = arg;
        if (arg != null) {
            Object key = arg.getV();
            this.var_map.put(key, arg);
            this.arg = key;
        }
    }

    @Override public List<Object> getUsedVars() {
        if (arg == null) return Collections.emptyList();
        return var_map.get(arg).getUsedVars();
    }

    @Override public Object getLhs() { return null; }

    @Override public Object visit(Visitor visitor) {
        if (arg == null) {
            return visitor.visitReturnVoid();
        }
        return visitor.visitReturn(var_map.get(arg));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.arg = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm argForm = var_map.get(arg);
        IRForm nf = (IRForm) _new;
        if (!(argForm.isConst() || argForm.isIdent())) {
            argForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                this.var_map.put(nv.value(), nf);
                this.arg = nv.value();
            } else {
                this.var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        if (arg != null) {
            return "RETURN(" + var_map.get(arg) + ")";
        }
        return "RETURN";
    }
}
