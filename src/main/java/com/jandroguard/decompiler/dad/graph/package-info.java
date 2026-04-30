/**
 * 1:1 port of {@code androguard/decompiler/graph.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.graph.Graph} carries the CFG
 * (entry, exit, nodes, forward / reverse / catch edge maps) plus the
 * top-level helpers Python keeps as module functions
 * ({@code split_if_nodes}, {@code simplify}, {@code construct},
 * {@code dom_lt}, {@code bfs}, {@code make_node}).</p>
 *
 * <p>{@link com.jandroguard.decompiler.dad.GenInvokeRetName} lives at
 * the {@code dad} package root rather than inside {@code dad.graph}
 * because the B4 opcode handlers had to depend on it before this
 * package was ready.  Python keeps it in {@code graph.py}; the
 * effective behaviour is identical regardless of file placement.</p>
 */
package com.jandroguard.decompiler.dad.graph;
