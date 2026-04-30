package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ArrayStoreInstruction}.
 *
 * <p>Stores a value into an array element: {@code array[index] = rhs}.
 * Has side effects so the optimiser cannot drop it; visits the writer
 * via {@code visit_astore}.</p>
 */
public class ArrayStoreInstruction extends IRForm {

    public Object rhs;
    public Object array;
    public Object index;

    public ArrayStoreInstruction(IRForm rhs, IRForm array, IRForm index, String _type) {
        super();
        this.rhs   = rhs.getV();
        this.array = array.getV();
        this.index = index.getV();
        this.var_map.put(this.rhs,   rhs);
        this.var_map.put(this.array, array);
        this.var_map.put(this.index, index);
        this.type = _type;
    }

    @Override public boolean hasSideEffect() { return true; }

    @Override public List<Object> getUsedVars() {
        List<Object> lused = new ArrayList<>();
        lused.addAll(var_map.get(array).getUsedVars());
        lused.addAll(var_map.get(index).getUsedVars());
        lused.addAll(var_map.get(rhs).getUsedVars());
        // Python: list(set(lused_vars)).  CPython hashes by id() for IRs
        // so iteration order is not portable; LinkedHashSet keeps
        // deterministic insertion order which is the closest faithful
        // approximation.
        Set<Object> dedup = new LinkedHashSet<>(lused);
        return new ArrayList<>(dedup);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitAstore(
                var_map.get(array), var_map.get(index), var_map.get(rhs), this);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (java.util.Objects.equals(this.rhs,   old)) this.rhs   = v.v;
        if (java.util.Objects.equals(this.array, old)) this.array = v.v;
        if (java.util.Objects.equals(this.index, old)) this.index = v.v;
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
                    if (java.util.Objects.equals(this.rhs,   old)) this.rhs   = nv.value();
                    if (java.util.Objects.equals(this.array, old)) this.array = nv.value();
                    // NOTE: Python sets self.array (not self.index) here when
                    // self.index == old.  Reproduce the upstream bug verbatim.
                    if (java.util.Objects.equals(this.index, old)) this.array = nv.value();
                } else {
                    var_map.put(old, nf);
                }
            }
        } else {
            for (IRForm arg : new IRForm[]{var_map.get(array), var_map.get(index), var_map.get(rhs)}) {
                if (!(arg.isConst() || arg.isIdent())) {
                    arg.replace(old, _new);
                }
            }
        }
    }

    @Override public String toString() {
        return var_map.get(array) + "[" + var_map.get(index) + "] = " + var_map.get(rhs);
    }
}
