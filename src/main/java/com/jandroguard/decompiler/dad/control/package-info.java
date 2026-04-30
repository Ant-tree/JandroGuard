/**
 * 1:1 port of {@code androguard/decompiler/control_flow.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.control.ControlFlow}
 * carries every module-level helper Python keeps in
 * {@code control_flow.py}: interval analysis, loop / conditional
 * region detection, short-circuit && / || folding, while-block
 * wrapping, try/catch structuring, and the {@code identify_structures}
 * driver that ties them all together.</p>
 */
package com.jandroguard.decompiler.dad.control;
