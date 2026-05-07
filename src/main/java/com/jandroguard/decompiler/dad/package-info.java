/**
 * <h1>Active 1:1 port of androguard's DAD decompiler.</h1>
 *
 * <p>Each Java type in this package corresponds to a Python identifier
 * defined under {@code androguard/decompiler/<file>.py}.  Names match
 * upstream as closely as Java syntax allows so cross-referencing the
 * two trees during a port stays mechanical.</p>
 *
 * <p>Module-to-class map:</p>
 * <ul>
 *   <li>{@code util.py}        → {@link com.jandroguard.decompiler.dad.Util}</li>
 *   <li>{@code node.py}        → {@code dad.Node} / {@code dad.Interval} (B2.5)</li>
 *   <li>{@code instruction.py} → {@code dad.instruction.*} (B3)</li>
 *   <li>{@code opcode_ins.py}  → {@code dad.OpcodeIns} (B4)</li>
 *   <li>{@code basic_blocks.py}→ {@code dad.basicblocks.*} (B5)</li>
 *   <li>{@code graph.py}       → {@code dad.Graph} (B6)</li>
 *   <li>{@code dataflow.py}    → {@code dad.DataFlow} (B7)</li>
 *   <li>{@code control_flow.py}→ {@code dad.ControlFlow} (B9)</li>
 *   <li>{@code dast.py}        → {@code dad.dast.*} (B10)</li>
 *   <li>{@code writer.py}      → {@code dad.Writer} (B11)</li>
 *   <li>{@code decompile.py}   → {@code dad.Decompile} / {@code DvMachine} / {@code DvClass} / {@code DvMethod} (B12)</li>
 *   <li>{@code decompiler.py}  → {@code dad.Decompiler} (B13)</li>
 * </ul>
 *
 * <p>Anything in the sibling packages
 * {@code com.jandroguard.decompiler.{block,control,dataflow,graph,instruction,node,util,writer}}
 * is <strong>buggy dead code</strong> that is being replaced by this port —
 * see {@code LEGACY_DEAD_CODE.md} at the parent directory.  Production
 * decompile entry points
 * ({@link com.jandroguard.JandroGuard#decompileClass},
 *  {@link com.jandroguard.JandroGuard#decompileMethod},
 *  {@link com.jandroguard.JandroGuard#decompileMethodAST})
 * route through this package; the class-level cutover happened at
 * task B14, the method-level cutover at the dad-integration follow-up.</p>
 */
package com.jandroguard.decompiler.dad;
