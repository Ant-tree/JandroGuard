/**
 * 1:1 port of {@code androguard/decompiler/decompile.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.decompile.DvMethod}
 * orchestrates the full DAD pipeline for a single method
 * (CFG construction → def-use chains → split-variables → DCE →
 * register propagation → declaration placement → if-node splitting →
 * graph simplification → control-flow structuring → Writer / JSONWriter).
 * {@link com.jandroguard.decompiler.dad.decompile.DvClass}
 * orchestrates per-class iteration.</p>
 *
 * <p>{@code DvMachine} (the file / APK loader) is intentionally not
 * ported: JandroGuard already loads DEX/APK via its own
 * {@code core.dex} / {@code core.apk} infrastructure and the B14
 * wiring layer routes those classes directly into {@link
 * com.jandroguard.decompiler.dad.decompile.DvClass}.</p>
 *
 * <p>{@link com.jandroguard.decompiler.dad.decompile.MethodAnalysisLike}
 * and {@link com.jandroguard.decompiler.dad.decompile.ClassDefItemLike}
 * are the duck-typed adapter interfaces that decouple the dad/
 * pipeline from JandroGuard's {@code core.*} classes.  B14 supplies
 * concrete implementations.</p>
 */
package com.jandroguard.decompiler.dad.decompile;
