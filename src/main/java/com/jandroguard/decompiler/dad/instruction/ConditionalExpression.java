package com.jandroguard.decompiler.dad.instruction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * ConditionalExpression}.
 *
 * <p>{@code arg1 op arg2} where {@code op} is a relational operator.
 * {@link #neg()} flips the operator using {@link #CONDS}, the same
 * substitution table the Python module exposes at module scope.
 * {@link ConditionalZExpression} reuses this table.</p>
 */
public class ConditionalExpression extends IRForm {

    /**
     * 1:1 port of {@code instruction.CONDS}: maps each relational
     * operator to its negation.  Public so {@link ConditionalZExpression}
     * can reuse it without redefinition.
     */
    public static final Map<String, String> CONDS;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("==", "!=");
        m.put("!=", "==");
        m.put("<",  ">=");
        m.put("<=", ">");
        m.put(">=", "<");
        m.put(">",  "<=");
        CONDS = Collections.unmodifiableMap(m);
    }

    public String op;
    public Object arg1;
    public Object arg2;

    public ConditionalExpression(String op, IRForm arg1, IRForm arg2) {
        super();
        this.op = op;
        this.arg1 = arg1.getV();
        this.arg2 = arg2.getV();
        this.var_map.put(this.arg1, arg1);
        this.var_map.put(this.arg2, arg2);
    }

    @Override public Object getLhs() { return null; }
    @Override public boolean isCond() { return true; }

    @Override public List<Object> getUsedVars() {
        List<Object> lused = new ArrayList<>();
        lused.addAll(var_map.get(arg1).getUsedVars());
        lused.addAll(var_map.get(arg2).getUsedVars());
        Set<Object> dedup = new LinkedHashSet<>(lused);
        return new ArrayList<>(dedup);
    }

    /** 1:1 port of {@code def neg(self): self.op = CONDS[self.op]}. */
    public void neg() {
        this.op = CONDS.get(this.op);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitCondExpression(op, var_map.get(arg1), var_map.get(arg2));
    }

    @Override public void replaceVar(Object old, Object _new) {
        Variable v = (Variable) _new;
        if (Objects.equals(this.arg1, old)) this.arg1 = v.v;
        if (Objects.equals(this.arg2, old)) this.arg2 = v.v;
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
                    if (Objects.equals(this.arg1, old)) this.arg1 = nv.value();
                    if (Objects.equals(this.arg2, old)) this.arg2 = nv.value();
                } else {
                    var_map.put(old, nf);
                }
            }
        } else {
            for (IRForm arg : new IRForm[]{var_map.get(arg1), var_map.get(arg2)}) {
                if (!(arg.isIdent() || arg.isConst())) {
                    arg.replace(old, _new);
                }
            }
        }
    }

    @Override public String toString() {
        return "COND(" + op + ", " + var_map.get(arg1) + ", " + var_map.get(arg2) + ")";
    }
}
