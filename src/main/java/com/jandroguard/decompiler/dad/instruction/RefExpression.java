package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py RefExpression}.
 *
 * <p>Base class for IRs that wrap a single referenced operand
 * ({@link MoveExceptionExpression}, {@link MonitorEnterExpression},
 * {@link MonitorExitExpression}, {@link ThrowExpression}).  Always
 * non-propagable.</p>
 */
public class RefExpression extends IRForm {

    public Object ref;

    public RefExpression(IRForm ref) {
        super();
        this.ref = ref.getV();
        this.var_map.put(this.ref, ref);
    }

    @Override public boolean isPropagable() { return false; }

    @Override public List<Object> getUsedVars() {
        return var_map.get(ref).getUsedVars();
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        this.ref = v.v;
        this.var_map.remove(old);
        this.var_map.put(v.v, v);
    }

    @Override public void replace(Object old, Object _new) {
        IRForm refForm = var_map.get(ref);
        IRForm nf = (IRForm) _new;
        if (!(refForm.isConst() || refForm.isIdent())) {
            refForm.replace(old, _new);
        } else {
            if (nf.isIdent()) {
                Variable nv = (Variable) nf;
                var_map.put(nv.value(), nf);
                this.ref = nv.value();
            } else {
                var_map.put(old, nf);
            }
        }
    }
}
