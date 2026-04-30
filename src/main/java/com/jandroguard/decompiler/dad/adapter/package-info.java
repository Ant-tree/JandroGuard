/**
 * JandroGuard {@code core.*} → dad/ adapter layer.
 *
 * <p>Implements the duck-typed interfaces the dad/ pipeline depends
 * on ({@link com.jandroguard.decompiler.dad.basicblocks.BlockSource},
 * {@link com.jandroguard.decompiler.dad.decompile.MethodAnalysisLike},
 * {@link com.jandroguard.decompiler.dad.decompile.ClassDefItemLike},
 * {@link com.jandroguard.decompiler.dad.decompile.EncodedFieldLike})
 * over JandroGuard's existing
 * {@link com.jandroguard.core.analysis.DEXBasicBlock},
 * {@link com.jandroguard.core.analysis.MethodAnalysis},
 * {@link com.jandroguard.core.analysis.ClassAnalysis},
 * {@link com.jandroguard.core.dex.ClassDefItem}, and
 * {@link com.jandroguard.core.dex.EncodedField} types.</p>
 *
 * <p>Each adapter caches its wrappers per source object so reference
 * equality across the dad/ Set / Map collections works the way Python
 * relies on (Python compares the same {@code DVMBasicBlock} instance
 * across all collections).</p>
 */
package com.jandroguard.decompiler.dad.adapter;
