package com.jandroguard.decompiler.dad.instruction;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py IRForm}.
 *
 * <p>The base class for every IR node.  Default implementations match
 * Python's: predicate methods return {@code false}/{@code true} as
 * appropriate, {@code get_used_vars} returns an empty list,
 * {@code replace*} raises {@link UnsupportedOperationException}, and
 * {@code visit} no-ops.</p>
 *
 * <p>{@link #var_map} keeps Python's loose key typing – downstream
 * passes use both register IDs (Integer) and variable names (String)
 * as keys, so we type the map at {@code Map<Object, IRForm>}.</p>
 */
public class IRForm {

    /** Mirrors Python's {@code self.var_map = {}}. */
    public Map<Object, IRForm> var_map = new HashMap<>();

    /** Mirrors Python's {@code self.type = None}.  Descriptor strings. */
    public String type = null;

    public boolean isCall()        { return false; }
    public boolean isCond()        { return false; }
    public boolean isConst()       { return false; }
    public boolean isIdent()       { return false; }
    public boolean isPropagable()  { return true;  }

    public String getType()                 { return type; }
    public void setType(String _type)       { this.type = _type; }

    public boolean hasSideEffect()  { return false; }
    public List<Object> getUsedVars() { return Collections.emptyList(); }

    /**
     * Per-instance reentrancy flag for {@link #getUsedVars}.  After
     * SSA / propagation a {@code var_map} entry can transitively point
     * back at the IR that owns it, which makes a naive recursive walk
     * blow the JVM stack on real-world obfuscated APKs (the corpus
     * hit ~3 instances per 100k classes).  Subclasses that recurse
     * through {@code var_map} – {@link InvokeInstruction} and its
     * children – flip this on entry and clear it in a {@code finally}
     * so re-entry returns an empty list instead of recursing.
     */
    protected transient boolean usedVarsVisiting;

    /**
     * Polymorphic access to the {@code .v} field Python relies on for
     * register-key extraction.  Default is {@code null}; subclasses
     * that carry a {@code .v} field ({@link Variable}, {@link Constant},
     * {@link BaseClass}) override.  Use this instead of
     * {@code ((Variable) ir).v} to avoid {@link ClassCastException}
     * when a {@link Constant} flows through an IR position that Python
     * accepts via duck typing.
     */
    public Object getV() { return null; }

    /**
     * Sentinel implementation – Python raises
     * {@code NotImplementedError('replace not implemented in %r' % self)}.
     * Java mirrors with an unchecked exception so the call sites that
     * already do not exercise these paths keep their semantics.
     */
    public void replace(Object old, Object _new) {
        throw new UnsupportedOperationException(
                "replace not implemented in " + this);
    }

    public void replaceLhs(Object _new) {
        throw new UnsupportedOperationException(
                "replace_lhs not implemented in " + this);
    }

    public void replaceVar(Object old, Object _new) {
        throw new UnsupportedOperationException(
                "replace_var not implemented in " + this);
    }

    /** Python's {@code remove_defined_var} is a no-op on the base class. */
    public void removeDefinedVar() {}

    /**
     * Python's {@code get_rhs} is polymorphic across subclasses: the
     * base returns an empty list, {@link AssignExpression} /
     * {@link MoveExpression} return a single {@link IRForm}, and
     * {@link FillArrayExpression} returns a register identifier.
     * We use {@code Object} as the unifying return type and let each
     * subclass yield exactly what Python yields.
     */
    public Object getRhs() { return Collections.emptyList(); }
    public Object getLhs() { return null; }

    /** Default visit dispatches to nothing – subclasses override. */
    public Object visit(Visitor visitor) { return null; }
}
