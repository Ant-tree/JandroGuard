/**
 * 1:1 port of {@code androguard/decompiler/dataflow.py}.
 *
 * <p>{@link com.jandroguard.decompiler.dad.dataflow.BasicReachDef}
 * runs the reaching-definitions analysis;
 * {@link com.jandroguard.decompiler.dad.dataflow.DataFlow} carries
 * the top-level helpers Python keeps as module functions
 * ({@code update_chain}, {@code dead_code_elimination},
 * {@code clear_path}, {@code register_propagation},
 * {@code group_variables}, {@code split_variables},
 * {@code reach_def_analysis}, {@code build_def_use},
 * {@code place_declarations}).</p>
 *
 * <p>{@link com.jandroguard.decompiler.dad.dataflow.DummyNode} is the
 * synthetic entry / exit sentinel inserted around the user CFG before
 * the fix-point iteration runs, then removed afterwards.</p>
 *
 * <p>Du/Ud chain keys are typed as
 * {@link com.jandroguard.decompiler.dad.dataflow.DataFlow.VarLoc} –
 * a tiny immutable {@code (var, loc)} pair that mirrors Python's
 * 2-tuple dictionary keys.</p>
 */
package com.jandroguard.decompiler.dad.dataflow;
