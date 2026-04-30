/**
 * 1:1 port of {@code androguard/decompiler/dast.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.dast.JSONWriter} produces a
 * JSON-able tree of {@code List<Object>} nodes from a decompiled
 * method's CFG.  Each node mirrors Python's
 * {@code ['NodeType', …attrs]} list shape verbatim so downstream
 * consumers (the {@code decompileMethodAST} API) get the same
 * structure as upstream.</p>
 *
 * <p>The {@link com.jandroguard.decompiler.dad.dast.MethodInfo}
 * interface decouples the writer from the not-yet-ported
 * {@code DvMethod} (B12) – any object that can answer the seven
 * accessor methods is acceptable as input.</p>
 */
package com.jandroguard.decompiler.dad.dast;
