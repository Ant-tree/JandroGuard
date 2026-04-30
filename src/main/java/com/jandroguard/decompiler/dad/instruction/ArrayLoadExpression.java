package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ArrayLoadExpression}.
 *
 * <p>{@code array[idx]} read.  The {@link #getType} override mirrors
 * Python's {@code self.var_map[self.array].get_type().replace('[', '', 1)}
 * – it drops a single leading {@code '['} from the array's element
 * descriptor, going from a 1-D array of T down to plain T.</p>
 */
public class ArrayLoadExpression extends ArrayExpression {

    public Object array;
    public Object idx;

    public ArrayLoadExpression(IRForm arg, IRForm index, String _type) {
        super();
        this.array = arg.getV();
        this.idx = index.getV();
        this.var_map.put(this.array, arg);
        this.var_map.put(this.idx, index);
        this.type = _type;
    }

    @Override public List<Object> getUsedVars() {
        List<Object> lused = new ArrayList<>();
        lused.addAll(var_map.get(array).getUsedVars());
        lused.addAll(var_map.get(idx).getUsedVars());
        Set<Object> dedup = new LinkedHashSet<>(lused);
        return new ArrayList<>(dedup);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitAload(var_map.get(array), var_map.get(idx));
    }

    @Override public String getType() {
        // Python: self.var_map[self.array].get_type().replace('[', '', 1)
        String t = var_map.get(array).getType();
        if (t == null) return null;
        int i = t.indexOf('[');
        if (i < 0) return t;
        return t.substring(0, i) + t.substring(i + 1);
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (Objects.equals(this.array, old)) this.array = v.v;
        if (Objects.equals(this.idx, old))   this.idx = v.v;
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
                    if (Objects.equals(this.array, old)) this.array = nv.value();
                    if (Objects.equals(this.idx, old))   this.idx = nv.value();
                } else {
                    var_map.put(old, nf);
                }
            }
        } else {
            for (Object key : new Object[]{this.array, this.idx}) {
                IRForm cnt = var_map.get(key);
                if (!(cnt.isIdent() || cnt.isConst())) {
                    cnt.replace(old, _new);
                }
            }
        }
    }

    @Override public String toString() {
        return "ARRAYLOAD(" + var_map.get(array) + ", " + var_map.get(idx) + ")";
    }
}
