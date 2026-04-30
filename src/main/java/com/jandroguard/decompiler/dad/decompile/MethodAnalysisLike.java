package com.jandroguard.decompiler.dad.decompile;

import com.jandroguard.decompiler.dad.basicblocks.BlockSource;

/**
 * Adapter that bridges JandroGuard's {@code core.analysis.MethodAnalysis}
 * to the dad/ pipeline.  Method names mirror the python {@code dast.py}
 * accessor pattern verbatim so the {@link DvMethod} constructor reads
 * the same as upstream.
 *
 * <p>Concrete implementations live in the B14 wiring layer.</p>
 */
public interface MethodAnalysisLike {

    /** {@code method.get_class_name()} – class descriptor (Lcom/foo/Bar;). */
    String getClassName();

    /** {@code method.get_name()} – method name. */
    String getName();

    /**
     * {@code method.get_descriptor()} – the {@code "(L; J)V"} form
     * androguard uses (parameters separated by spaces inside parens).
     * The B14 adapter must format it this way; {@link com.jandroguard.decompiler.dad.Util#getParamsType}
     * relies on the spacing.
     */
    String getDescriptor();

    /** {@code method.get_access_flags()} – the raw access-flag bitmap. */
    int getAccessFlags();

    /** {@code method.get_triple()} – {@code [class, name, descriptor]} string triple. */
    String[] getTriple();

    /** {@code code.registers_size}.  Undefined for native / abstract methods. */
    int getRegistersSize();

    /** {@code code.ins_size}.  Undefined for native / abstract methods. */
    int getInsSize();

    /** {@code method.get_code() is None} – returns {@code true} for native / abstract methods. */
    boolean hasCode();

    /**
     * {@code next(methanalysis.get_basic_blocks().get(), None)} – the
     * first basic block of the method (or {@code null} when the method
     * has no body).
     */
    BlockSource firstBasicBlock();

    /**
     * {@code methanalysis.exceptions.exceptions} – the iterable of
     * exception-analysis records for this method.  An empty iterable
     * is acceptable.
     */
    Iterable<BlockSource.ExceptionAnalysis> getExceptions();
}
