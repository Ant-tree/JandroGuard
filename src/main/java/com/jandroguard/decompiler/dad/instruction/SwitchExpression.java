package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py SwitchExpression}.
 *
 * <p>Wraps the value being switched on plus the parsed branch table
 * (whatever shape upstream's caller hands us – kept as {@link Object}
 * so the type can solidify when {@code opcode_ins.py} lands).</p>
 */
public class SwitchExpression extends IRForm {

    public Object src;
    public Object branch;

    public SwitchExpression(IRForm src, Object branch) {
        super();
        this.src = src.getV();
        this.branch = branch;
        this.var_map.put(this.src, src);
    }

    @Override public List<Object> getUsedVars() {
        return var_map.get(src).getUsedVars();
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitSwitch(var_map.get(src));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.src = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm srcForm = var_map.get(src);
        IRForm nf = (IRForm) _new;
        if (!(srcForm.isConst() || srcForm.isIdent())) {
            srcForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.src = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }

    @Override public String toString() {
        return "SWITCH(" + var_map.get(src) + ")";
    }
}
