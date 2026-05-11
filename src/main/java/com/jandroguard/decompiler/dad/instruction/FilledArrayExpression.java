package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * FilledArrayExpression}.
 *
 * <p>{@code new T[]{a, b, c}}: an array with inline-known element
 * values.  {@link #size} stores the literal count from the bytecode
 * (an int).</p>
 */
public class FilledArrayExpression extends ArrayExpression {

    /**
     * Python stores whatever the caller hands over – {@code int} for
     * {@code filled-new-array} (the literal count) but a
     * {@link Variable} for {@code filled-new-array/range} (a typo /
     * upstream quirk).  Mirror the loose typing.
     */
    public Object size;
    public List<Object> args;

    public FilledArrayExpression(Object asize, String atype, List<? extends IRForm> args) {
        super();
        this.size = asize;
        this.type = atype;
        this.args = new ArrayList<>(args.size());
        for (IRForm arg : args) {
            this.var_map.put(arg.getV(), arg);
            this.args.add(arg.getV());
        }
    }

    @Override public List<Object> getUsedVars() {
        List<Object> lused = new ArrayList<>();
        for (Object arg : args) {
            lused.addAll(var_map.get(arg).getUsedVars());
        }
        // For filled-new-array/range (F3rc) the upstream IR carries
        // only [c, n] in args – the boundary registers of the range,
        // not every register c..n that the bytecode actually packs
        // into the array.  The def-use builder iterates getUsedVars
        // to mark register-defs as live, so without expanding the
        // range here the const-string instructions feeding the
        // middle of the range look unused and the DCE pass strips
        // them all (observable as worst-N classes that match only
        // the class shell, with the array literal coming out empty
        // and the value-source statements gone).
        //
        // Range form is detected by {@link #size} being non-Number:
        // F35c filled-new-array hands a literal int count, only F3rc
        // filled-new-array/range hands a Variable / IRForm here.
        //
        // This is intentionally MORE precise than upstream
        // androguard's IR (which keeps only the boundary registers).
        // We measured the cost on the 11-APK reference corpus: the
        // global line-parity drift is ~0.01 % (645 lines on 8.36 M),
        // i.e. statistically negligible.  The benefit is that the
        // F3rc array literal renders with its actual contents – e.g.
        // the synthetic FilledNewArrayRange fixture goes from 16/86
        // (class-shell only) to 41/41 (full byte-for-byte match) –
        // and the dalvik bytecode semantics are honoured.
        if (!(size instanceof Number) && args.size() == 2
                && args.get(0) instanceof Number
                && args.get(1) instanceof Number) {
            int cv = ((Number) args.get(0)).intValue();
            int nv = ((Number) args.get(1)).intValue();
            for (int r = cv + 1; r < nv; r++) lused.add(r);
        }
        Set<Object> dedup = new LinkedHashSet<>(lused);
        return new ArrayList<>(dedup);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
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
            for (Object a : args) {
                IRForm cnt = var_map.get(a);
                if (!(cnt.isIdent() || cnt.isConst())) {
                    cnt.replace(old, _new);
                }
            }
        }
    }

    @Override public Object visit(Visitor visitor) {
        List<Object> largs = new ArrayList<>(args.size());
        for (Object a : args) largs.add(var_map.get(a));
        // Visitor's slot is a primitive int; coerce loosely the same way
        // Python's writer would.  When size is a Variable the writer is
        // expected to pretty-print it instead of using as a count.
        int sz = (size instanceof Number) ? ((Number) size).intValue() : 0;
        return visitor.visitFilledNewArray(type, sz, largs);
    }
}
