package com.jandroguard.decompiler.dad.adapter;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.core.analysis.ExceptionAnalysis;
import com.jandroguard.decompiler.dad.basicblocks.BlockSource;

/**
 * Adapts {@link ExceptionAnalysis} to
 * {@link com.jandroguard.decompiler.dad.basicblocks.BlockSource.ExceptionAnalysis}.
 */
public class JandroExceptionAnalysis implements BlockSource.ExceptionAnalysis {

    public final ExceptionAnalysis raw;
    private final AdapterCache cache;

    JandroExceptionAnalysis(ExceptionAnalysis raw, AdapterCache cache) {
        this.raw = raw;
        this.cache = cache;
    }

    @Override public Iterable<BlockSource.ExceptionEntry> exceptions() {
        List<BlockSource.ExceptionEntry> out = new ArrayList<>();
        for (ExceptionAnalysis.ExceptionHandler h : raw.getHandlers()) {
            out.add(new BlockSource.ExceptionEntry(
                    h.getTypeName(),
                    h.getAddr(),
                    cache.block(h.getBasicBlock())));
        }
        return out;
    }
}
