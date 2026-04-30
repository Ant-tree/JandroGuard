package com.jandroguard.decompiler.dad.adapter;

import java.util.IdentityHashMap;
import java.util.Map;

import com.jandroguard.core.analysis.DEXBasicBlock;
import com.jandroguard.core.analysis.ExceptionAnalysis;

/**
 * Per-method adapter cache.  Ensures the same JandroGuard
 * {@link DEXBasicBlock} / {@link ExceptionAnalysis} object always
 * maps to the same wrapper instance so default object-identity
 * equality holds across the dad/ pipeline's
 * {@link java.util.Set} / {@link java.util.Map} collections.
 */
public final class AdapterCache {
    final Map<DEXBasicBlock, JandroBlockSource> blocks = new IdentityHashMap<>();
    final Map<ExceptionAnalysis, JandroExceptionAnalysis> exns = new IdentityHashMap<>();

    /** Get-or-create a wrapper for the given block. */
    public JandroBlockSource block(DEXBasicBlock raw) {
        if (raw == null) return null;
        JandroBlockSource cached = blocks.get(raw);
        if (cached == null) {
            cached = new JandroBlockSource(raw, this);
            blocks.put(raw, cached);
        }
        return cached;
    }

    /** Get-or-create a wrapper for the given exception analysis. */
    public JandroExceptionAnalysis exn(ExceptionAnalysis raw) {
        if (raw == null) return null;
        JandroExceptionAnalysis cached = exns.get(raw);
        if (cached == null) {
            cached = new JandroExceptionAnalysis(raw, this);
            exns.put(raw, cached);
        }
        return cached;
    }
}
