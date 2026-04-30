package com.jandroguard.decompiler.dad.dast;

import java.util.List;

import com.jandroguard.decompiler.dad.instruction.IRForm;

/**
 * Duck-typed contract Python's {@code dast.JSONWriter} expects from
 * its {@code method} argument.  In androguard this is
 * {@code dad.DvMethod}; in JandroGuard it'll be supplied by the B12
 * orchestration layer.  Method names mirror the Python attributes
 * verbatim so call-site code in {@link JSONWriter} reads identical
 * to {@code dast.py}.
 */
public interface MethodInfo {
    /** {@code m.access} – list of access-flag name strings. */
    List<String> access();

    /** {@code m.lparams} – list of register identifiers (Integers). */
    List<Object> lparams();

    /** {@code m.params_type} – list of param descriptor strings. */
    List<String> params_type();

    /** {@code m.triple} – {@code [class, name, descriptor]} triple. */
    List<String> triple();

    /** {@code m.type} – return-type descriptor. */
    String type();

    /** {@code m.name} – method name. */
    String name();

    /**
     * {@code m.cls_name} – defining class descriptor.  Only the
     * {@code Writer} (B11) consumes this when emitting constructors;
     * {@link JSONWriter} doesn't reach for it.  Default returns
     * {@code null} so legacy stubs don't have to provide it.
     */
    default String cls_name() { return null; }

    /** Default IR list (helper for tests/stubs that do not need a graph). */
    default List<? extends IRForm> ins() { return java.util.Collections.emptyList(); }
}
