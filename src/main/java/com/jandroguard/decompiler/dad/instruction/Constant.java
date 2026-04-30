package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.List;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py Constant}.
 *
 * <p>Holds a literal constant from the bytecode.  Boolean ({@code Z})
 * constants visit as {@code 'true'}/{@code 'false'} string literals;
 * {@code Ljava/lang/Class;} dispatches to {@code visit_base_class};
 * integral types ({@code I}, {@code J}, {@code B}) visit with the
 * normalised {@code int_value}; everything else visits the raw
 * {@code value} object.</p>
 */
public class Constant extends IRForm {

    public String v;          // 'c<value>' name token
    public Object cst;        // raw value passed in by the caller
    public Object cst2;       // int-coerced value (or just `value` when none provided)
    /** Source: descriptor string for class-type constants ({@code clsdesc}). */
    public String clsdesc;

    public Constant(Object value, String atype) {
        this(value, atype, null, null);
    }

    public Constant(Object value, String atype, Object int_value) {
        this(value, atype, int_value, null);
    }

    public Constant(Object value, String atype, Object int_value, String descriptor) {
        super();
        this.v = "c" + String.valueOf(value);
        this.cst = value;
        this.cst2 = (int_value == null) ? value : int_value;
        this.type = atype;
        this.clsdesc = descriptor;
    }

    @Override
    public List<Object> getUsedVars() { return Collections.emptyList(); }

    @Override public Object getV() { return v; }

    @Override
    public boolean isConst() { return true; }

    public Object getIntValue() { return cst2; }

    @Override
    public String getType() { return type; }

    @Override
    public Object visit(Visitor visitor) {
        if ("Z".equals(type)) {
            // Python: `if self.cst == 0` – any zero-equivalent counts.
            // We replicate that with a typed numeric check.
            if (isZero(cst)) {
                return visitor.visitConstant("false");
            } else {
                return visitor.visitConstant("true");
            }
        } else if ("Ljava/lang/Class;".equals(type)) {
            return visitor.visitBaseClass(String.valueOf(cst), cst);
        } else if (type != null && "IJB".indexOf(type) >= 0) {
            // Python: `elif self.type in 'IJB':` – substring containment.
            // Here `type` is a single descriptor character; treating
            // the test set 'IJB' the same way gives identical behaviour.
            return visitor.visitConstant(cst2);
        } else {
            return visitor.visitConstant(cst);
        }
    }

    private static boolean isZero(Object o) {
        if (o instanceof Number) {
            return ((Number) o).longValue() == 0L
                    && ((Number) o).doubleValue() == 0.0;
        }
        return Integer.valueOf(0).equals(o)
                || Long.valueOf(0L).equals(o)
                || "0".equals(o);
    }

    @Override
    public String toString() {
        // Python: 'CST_%s' % repr(self.cst).
        return "CST_" + repr(cst);
    }

    /** Approximation of Python's {@code repr()} for the few types we see here. */
    private static String repr(Object o) {
        if (o == null) return "None";
        if (o instanceof String) return "'" + o + "'";
        return String.valueOf(o);
    }
}
