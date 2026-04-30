package com.jandroguard.decompiler.dad.basicblocks;

import java.util.List;

import com.jandroguard.core.dex.Instruction;

/**
 * The duck-typed contract Python's {@code build_node_from_block}
 * expects from its {@code block} argument.  In androguard this is
 * {@code androguard.core.analysis.basic_blocks.DVMBasicBlock}; in
 * JandroGuard the implementation will be supplied by the analysis
 * layer (currently lives in
 * {@link com.jandroguard.core.analysis.BasicBlock}).</p>
 *
 * <p>Method names mirror Python verbatim so the lowered code reads
 * one-to-one with {@code basic_blocks.py}.</p>
 */
public interface BlockSource {

    /** {@code block.get_start()} – byte offset of the block's first instruction. */
    int getStart();

    /** {@code block.get_name()} – the block's identifier (used as the IR node name). */
    String getName();

    /** {@code block.get_instructions()} – the Dalvik instructions that make up the block. */
    Iterable<Instruction> getInstructions();

    /**
     * {@code block.get_special_ins(idx)} – pulls the payload bytes for a
     * given fill-array-data / packed-switch / sparse-switch instruction.
     * Returns {@code null} if no payload is associated with the offset.
     */
    Object getSpecialIns(int idx);

    /**
     * {@code block.childs} – iterable of {@code (offset_a, offset_b, child_block)}
     * triples describing forward edges out of this block.  Mirrors the
     * androguard analysis-side basic-block contract.
     */
    Iterable<ChildEdge> childs();

    /**
     * {@code block.exception_analysis} – the optional exception analysis
     * attached to this block, or {@code null}.  When present, its
     * {@code .exceptions} iterable yields the catch handlers.
     */
    ExceptionAnalysis exceptionAnalysis();

    /** {@code block.end} – byte offset just past the block's last instruction. */
    int getEnd();

    /** {@code block.last_length} – length of the last instruction. */
    int lastLength();

    /** Forward-edge tuple used by {@link #childs()}. */
    final class ChildEdge {
        public final int offsetA;
        public final int offsetB;
        public final BlockSource child;
        public ChildEdge(int a, int b, BlockSource child) {
            this.offsetA = a;
            this.offsetB = b;
            this.child = child;
        }
    }

    /** Mirrors androguard's {@code ExceptionAnalysis.exceptions} container. */
    interface ExceptionAnalysis {
        /** Iterable of {@code (type, offset, target_block)} triples. */
        Iterable<ExceptionEntry> exceptions();
    }

    final class ExceptionEntry {
        public final String type;
        public final int offset;
        public final BlockSource target;
        public ExceptionEntry(String type, int offset, BlockSource target) {
            this.type = type;
            this.offset = offset;
            this.target = target;
        }
    }
}
