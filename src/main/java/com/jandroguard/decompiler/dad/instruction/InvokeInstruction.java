package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py InvokeInstruction}.
 *
 * <p>An instance method invocation.  Holds the receiver ({@link #base}),
 * the call site's name and class, parameter / return type descriptors,
 * the argument identifiers ({@link #args}), and the upstream
 * {@code triple} tuple ({@code [class, name, descriptor]}) for
 * cross-referencing.</p>
 *
 * <p>Mirrors Python's runtime {@code assert triple[1] == name}: we
 * re-raise the same condition as a {@link IllegalStateException} on
 * mismatch.</p>
 */
public class InvokeInstruction extends IRForm {

    public String cls;
    public String name;
    public Object base;
    public String rtype;
    public List<String> ptype;
    public List<Object> args;
    public String[] triple;

    public InvokeInstruction(String clsname, String name, IRForm base,
                             String rtype, List<String> ptype,
                             List<? extends IRForm> args, String[] triple) {
        super();
        this.cls = clsname;
        this.name = name;
        this.base = base.getV();
        this.rtype = rtype;
        this.ptype = ptype;
        this.args = new ArrayList<>(args.size());
        for (IRForm arg : args) this.args.add(arg.getV());
        this.var_map.put(this.base, base);
        for (IRForm arg : args) this.var_map.put(arg.getV(), arg);
        this.triple = triple;
        // Python: assert triple[1] == name
        if (triple == null || triple.length < 2 || !Objects.equals(triple[1], name)) {
            throw new IllegalStateException(
                    "InvokeInstruction.triple[1] (" + (triple == null ? "<null>" : triple[1])
                            + ") != name (" + name + ")");
        }
    }

    @Override public String getType() {
        if ("<init>".equals(name)) {
            return var_map.get(base).getType();
        }
        return rtype;
    }

    @Override public boolean isCall()        { return true; }
    @Override public boolean hasSideEffect() { return true; }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (Objects.equals(this.base, old)) this.base = v.v;
        List<Object> new_args = new ArrayList<>(args.size());
        for (Object arg : args) {
            new_args.add(Objects.equals(arg, old) ? v.v : arg);
        }
        this.args = new_args;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm nf = (IRForm) _new;
        if (var_map.containsKey(old)) {
            IRForm arg = var_map.get(old);
            if (!(arg.isIdent() || arg.isConst())) {
                arg.replace(old, _new);
            } else {
                if (nf.isIdent()) {
                    Variable nv = (Variable) nf;
                    var_map.put(nv.value(), nf);
                    if (Objects.equals(this.base, old)) this.base = nv.value();
                    List<Object> new_args = new ArrayList<>(args.size());
                    for (Object a : args) {
                        new_args.add(Objects.equals(a, old) ? nv.v : a);
                    }
                    this.args = new_args;
                } else {
                    var_map.put(old, nf);
                }
            }
        } else {
            IRForm baseForm = var_map.get(this.base);
            if (!(baseForm.isIdent() || baseForm.isConst())) {
                baseForm.replace(old, _new);
            }
            for (Object a : args) {
                IRForm cnt = var_map.get(a);
                if (!(cnt.isIdent() || cnt.isConst())) {
                    cnt.replace(old, _new);
                }
            }
        }
    }

    @Override public List<Object> getUsedVars() {
        // After SSA / propagation a var_map entry can transitively
        // point back at this very instruction.  Without a reentrancy
        // guard that's a stack-blow on real-world obfuscated APKs.
        if (usedVarsVisiting) return java.util.Collections.emptyList();
        usedVarsVisiting = true;
        try {
            List<Object> lused = new ArrayList<>();
            for (Object a : args) {
                lused.addAll(var_map.get(a).getUsedVars());
            }
            lused.addAll(var_map.get(base).getUsedVars());
            Set<Object> dedup = new LinkedHashSet<>(lused);
            return new ArrayList<>(dedup);
        } finally {
            usedVarsVisiting = false;
        }
    }

    @Override public Object visit(Visitor visitor) {
        List<Object> largs = new ArrayList<>(args.size());
        for (Object a : args) largs.add(var_map.get(a));
        return visitor.visitInvoke(name, var_map.get(base), ptype, rtype, largs, this);
    }

    @Override public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(var_map.get(base)).append('.').append(name).append('(');
        for (int i = 0; i < args.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(var_map.get(args.get(i)));
        }
        sb.append(')');
        return sb.toString();
    }
}
