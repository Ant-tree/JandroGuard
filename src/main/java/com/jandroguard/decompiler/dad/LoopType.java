package com.jandroguard.decompiler.dad;

/**
 * 1:1 port of {@code androguard/decompiler/node.py LoopType}.
 *
 * <p>Three mutually-exclusive flags describing what kind of loop a node
 * heads (if any).  Mirrors the metaclass-driven mutual-exclusion
 * semantics from Python verbatim: setting any flag to {@code true}
 * clears the other two; setting any flag to {@code false} clears all
 * three (the {@code (field == name) and value} short-circuit in
 * {@code _wrap_set}).</p>
 *
 * <p>Field names use Python's {@code is_pretest} naming directly so
 * the code reads identically to {@code node.py}.  Java-style getters
 * ({@link #isPretest()} et al.) are provided for callers that want
 * idiomatic accessors.</p>
 */
public class LoopType {

    public boolean is_pretest;
    public boolean is_posttest;
    public boolean is_endless;

    /** All flags start at {@code false}, mirroring {@code MakeProperties.__call__}. */
    public LoopType() {
    }

    public boolean isPretest()  { return is_pretest;  }
    public boolean isPosttest() { return is_posttest; }
    public boolean isEndless()  { return is_endless;  }

    public void setPretest(boolean v)  { setOnly("is_pretest",  v); }
    public void setPosttest(boolean v) { setOnly("is_posttest", v); }
    public void setEndless(boolean v)  { setOnly("is_endless",  v); }

    /**
     * Replicates Python's {@code _wrap_set} closure: assigns
     * {@code (field == name) && value} to every flag.  A {@code true}
     * value sets only the named flag; a {@code false} clears all flags.
     */
    private void setOnly(String name, boolean value) {
        is_pretest  = "is_pretest".equals(name)  && value;
        is_posttest = "is_posttest".equals(name) && value;
        is_endless  = "is_endless".equals(name)  && value;
    }

    /** 1:1 port of {@code copy()}. */
    public LoopType copy() {
        LoopType res = new LoopType();
        res.is_pretest  = is_pretest;
        res.is_posttest = is_posttest;
        res.is_endless  = is_endless;
        return res;
    }
}
