/**
 * 1:1 port of {@code androguard/decompiler/instruction.py}.
 *
 * <p>Each Java type here corresponds to a class defined in the Python
 * file.  Field names are kept verbatim (Python snake_case) so the two
 * trees can be cross-referenced one-to-one during the port.  Java
 * keyword clashes ({@code this}, {@code new}, {@code super}) get a
 * trailing underscore ({@code this_}, {@code super_}).</p>
 *
 * <p>The {@link com.jandroguard.decompiler.dad.instruction.Visitor}
 * protocol mirrors the duck-typed visitor pattern {@code writer.py}
 * and {@code dast.py} consume.  Every IR node's {@code visit(visitor)}
 * dispatches to a specific {@code visitX} method on the visitor.</p>
 *
 * <p>The port lands batch by batch (see task #48 description for the
 * batching plan).  Anything not yet ported simply isn't here yet –
 * the absence is intentional, not a stub.</p>
 */
package com.jandroguard.decompiler.dad.instruction;
