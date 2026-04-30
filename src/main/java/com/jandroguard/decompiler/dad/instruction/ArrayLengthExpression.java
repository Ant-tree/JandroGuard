package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ArrayLengthExpression}.
 *
 * <p>{@code array.length}.  Always reports type {@code "I"} regardless
 * of the array element type.</p>
 */
public class ArrayLengthExpression extends ArrayExpression {

    public Object array;

    public ArrayLengthExpression(IRForm array) {
        super();
        this.array = array.getV();
        this.var_map.put(this.array, array);
    }

    @Override public String getType() { return "I"; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(array).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitAlength(var_map.get(array));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.array = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm arrayForm = var_map.get(array);
        IRForm nf = (IRForm) _new;
        if (!(arrayForm.isConst() || arrayForm.isIdent())) {
            arrayForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.array = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        return "ARRAYLEN(" + var_map.get(array) + ")";
    }
}
