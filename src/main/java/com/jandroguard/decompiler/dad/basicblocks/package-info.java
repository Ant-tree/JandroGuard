/**
 * 1:1 port of {@code androguard/decompiler/basic_blocks.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.basicblocks.BasicBlock}
 * extends {@link com.jandroguard.decompiler.dad.Node} and is
 * specialised by per-shape subclasses ({@code StatementBlock},
 * {@code ReturnBlock}, {@code SwitchBlock}, etc.).  Each subclass
 * pre-flips the matching {@link com.jandroguard.decompiler.dad.NodeType}
 * flag so downstream control-flow / writer passes can switch on it.</p>
 *
 * <p>{@link com.jandroguard.decompiler.dad.basicblocks.BlockBuilder}
 * carries the {@code build_node_from_block} helper – the central
 * dispatcher that lowers a Dalvik basic block into the right
 * {@link com.jandroguard.decompiler.dad.basicblocks.BasicBlock}
 * subtype based on its terminating opcode.</p>
 */
package com.jandroguard.decompiler.dad.basicblocks;
