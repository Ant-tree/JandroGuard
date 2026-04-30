package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.jandroguard.decompiler.dad.Util;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * InstanceInstruction}.
 *
 * <p>{@code lhs.field = rhs}: an instance put.  Mirrors
 * {@link StaticInstruction} but with an additional receiver
 * ({@link #lhs}) and the field type passed to the writer through
 * {@code visit_put_instance}'s {@code data=} argument.</p>
 */
public class InstanceInstruction extends IRForm {

    public Object lhs;
    public Object rhs;
    public String atype;
    public String cls;
    public String name;
    public String clsdesc;

    public InstanceInstruction(IRForm rhs, IRForm lhs, String klass, String atype, String name) {
        super();
        this.lhs = lhs.getV();
        this.rhs = rhs.getV();
        this.atype = atype;
        this.cls = Util.getType(klass);
        this.name = name;
        this.var_map.put(this.lhs, lhs);
        this.var_map.put(this.rhs, rhs);
        this.clsdesc = klass;
    }

    @Override public boolean hasSideEffect() { return true; }

    @Override public List<Object> getUsedVars() {
        List<Object> lused = new ArrayList<>();
        lused.addAll(var_map.get(lhs).getUsedVars());
        lused.addAll(var_map.get(rhs).getUsedVars());
        Set<Object> dedup = new LinkedHashSet<>(lused);
        return new ArrayList<>(dedup);
    }

    @Override public Object getLhs() { return null; }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitPutInstance(var_map.get(lhs), name, var_map.get(rhs), atype);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (java.util.Objects.equals(this.lhs, old)) this.lhs = v.v;
        if (java.util.Objects.equals(this.rhs, old)) this.rhs = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm nf = (IRForm) _new;
        if (var_map.containsKey(old)) {
            IRForm arg = var_map.get(old);
            if (!(arg.isConst() || arg.isIdent())) {
                arg.replace(old, _new);
            } else {
                if (nf.isIdent()) {
                    Variable nv = (Variable) nf;
                    var_map.put(nv.value(), nf);
                    if (java.util.Objects.equals(this.lhs, old)) this.lhs = nv.value();
                    if (java.util.Objects.equals(this.rhs, old)) this.rhs = nv.value();
                } else {
                    var_map.put(old, nf);
                }
            }
        } else {
            for (IRForm arg : new IRForm[]{var_map.get(lhs), var_map.get(rhs)}) {
                if (!(arg.isConst() || arg.isIdent())) {
                    arg.replace(old, _new);
                }
            }
        }
    }

    @Override public String toString() {
        return var_map.get(lhs) + "." + name + " = " + var_map.get(rhs);
    }
}
