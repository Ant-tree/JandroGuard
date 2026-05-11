package com.jandroguard.decompiler.dad.dataflow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.graph.Graph;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Param;
import com.jandroguard.decompiler.dad.instruction.ThisParam;
import com.jandroguard.decompiler.dad.instruction.Variable;

/**
 * 1:1 port of the module-level helpers in
 * {@code androguard/decompiler/dataflow.py}: {@code update_chain},
 * {@code dead_code_elimination}, {@code clear_path*},
 * {@code register_propagation}, {@code group_variables},
 * {@code split_variables}, {@code reach_def_analysis},
 * {@code build_def_use}, {@code place_declarations}.
 */
public final class DataFlow {

    private static final Logger logger = LoggerFactory.getLogger(DataFlow.class);

    private DataFlow() {}

    // -----------------------------------------------------------------
    //  (var, loc) Pair key – Python uses 2-tuples directly as dict keys.
    // -----------------------------------------------------------------

    /**
     * Immutable {@code (var, loc)} pair used as the key into the DU/UD
     * chains.  Equality + hashing match Python's tuple behaviour
     * (component-wise equality, hash code derived from both fields).
     */
    public static final class VarLoc {
        public final Object var;
        public final int loc;
        public VarLoc(Object var, int loc) { this.var = var; this.loc = loc; }
        @Override public boolean equals(Object o) {
            if (!(o instanceof VarLoc)) return false;
            VarLoc v = (VarLoc) o;
            return loc == v.loc && Objects.equals(var, v.var);
        }
        @Override public int hashCode() { return Objects.hash(var, loc); }
        @Override public String toString() { return "(" + var + ", " + loc + ")"; }
    }

    /** Convenience for callers that prefer a function call to {@code new VarLoc(...)}. */
    public static VarLoc key(Object var, int loc) { return new VarLoc(var, loc); }

    /**
     * 1:1 port of {@code update_chain(graph, loc, du, ud)}.  Removes
     * dead-instruction references from the DU / UD chains, recursively
     * propagating to any newly-dead instructions discovered.
     */
    public static void updateChain(Graph graph,
                                    int loc,
                                    Map<VarLoc, List<Integer>> du,
                                    Map<VarLoc, List<Integer>> ud) {
        Object[] pair = graph.getInsFromLoc(loc);
        if (pair == null) return;
        IRForm ins = (IRForm) pair[1];
        for (Object var : ins.getUsedVars()) {
            // Snapshot ud[var, loc] – Python: {@code set(ud[var, loc])}.
            List<Integer> defsAtUse = ud.getOrDefault(new VarLoc(var, loc), Collections.emptyList());
            for (int def_loc : new ArrayList<>(defsAtUse)) {
                // Drop the use@loc from the DU chain of (var, def_loc) and
                // the def_loc from the UD chain of (var, loc).
                List<Integer> duList = du.get(new VarLoc(var, def_loc));
                if (duList != null) {
                    duList.remove(Integer.valueOf(loc));
                }
                List<Integer> udList = ud.get(new VarLoc(var, loc));
                if (udList != null) {
                    udList.remove(Integer.valueOf(def_loc));
                }
                if (udList == null || udList.isEmpty()) {
                    ud.remove(new VarLoc(var, loc));
                }
                // If the DU chain of the defined variable is now empty
                // and def_loc points to a real instruction (>= 0), the
                // defining instruction may itself be dead.
                List<Integer> stillUsed = du.get(new VarLoc(var, def_loc));
                if (def_loc >= 0 && (stillUsed == null || stillUsed.isEmpty())) {
                    du.remove(new VarLoc(var, def_loc));
                    Object[] defPair = graph.getInsFromLoc(def_loc);
                    if (defPair == null) continue;
                    IRForm def_ins = (IRForm) defPair[1];
                    if (def_ins.isCall()) {
                        def_ins.removeDefinedVar();
                    } else if (def_ins.hasSideEffect()) {
                        // Side-effect instruction must stay even if its
                        // result isn't used.
                    } else {
                        updateChain(graph, def_loc, du, ud);
                        graph.removeIns(def_loc);
                    }
                }
            }
        }
    }

    /** 1:1 port of {@code dead_code_elimination(graph, du, ud)}. */
    public static void deadCodeElimination(Graph graph,
                                           Map<VarLoc, List<Integer>> du,
                                           Map<VarLoc, List<Integer>> ud) {
        for (Node node : graph.rpo) {
            if (!(node instanceof BasicBlock)) continue;
            BasicBlock bb = (BasicBlock) node;
            for (Object[] pair : new ArrayList<>(bb.getLocWithIns())) {
                int i = (Integer) pair[0];
                IRForm ins = (IRForm) pair[1];
                Object reg = ins.getLhs();
                if (reg == null) continue;
                if (!du.containsKey(new VarLoc(reg, i))) {
                    if (ins.isCall()) {
                        ins.removeDefinedVar();
                    } else if (ins.hasSideEffect()) {
                        continue;
                    } else {
                        updateChain(graph, i, du, ud);
                        graph.removeIns(i);
                    }
                }
            }
        }
    }

    /**
     * 1:1 port of {@code clear_path_node(graph, reg, loc1, loc2)}.
     * Walks the half-open range {@code [loc1, loc2)} returning false
     * if any instruction in it redefines {@code reg} or has a side
     * effect.
     */
    public static boolean clearPathNode(Graph graph, Object reg, int loc1, int loc2) {
        for (int loc = loc1; loc < loc2; loc++) {
            Object[] pair = graph.getInsFromLoc(loc);
            if (pair == null) continue;
            IRForm ins = (IRForm) pair[1];
            logger.debug("  treat loc: {}, ins: {}", loc, ins);
            logger.debug("  LHS: {}, side_effect: {}", ins.getLhs(), ins.hasSideEffect());
            if (Objects.equals(ins.getLhs(), reg) || ins.hasSideEffect()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 1:1 port of {@code clear_path(graph, reg, loc1, loc2)}.
     * Aggregates {@link #clearPathNode} across the inter-node path
     * computed by {@link Util#buildPath}.
     */
    public static boolean clearPath(Graph graph, Object reg, int loc1, int loc2) {
        logger.debug("clear_path: reg({}), loc1({}), loc2({})", reg, loc1, loc2);
        Node node1 = graph.getNodeFromLoc(loc1);
        Node node2 = graph.getNodeFromLoc(loc2);
        if (node1 == node2) {
            return clearPathNode(graph, reg, loc1 + 1, loc2);
        }
        if (!(node1 instanceof BasicBlock)) return false;
        BasicBlock bb1 = (BasicBlock) node1;
        if (!clearPathNode(graph, reg, loc1 + 1, bb1.ins_range[1])) return false;
        // path = build_path(graph, node1, node2)
        Util.PredecessorProvider<Node> preds = graph::allPreds;
        List<Node> path = Util.buildPath(preds, node1, node2);
        for (Node node : path) {
            if (!(node instanceof BasicBlock)) continue;
            int[] locs = ((BasicBlock) node).ins_range;
            int end_loc = (locs[0] <= loc2 && loc2 <= locs[1]) ? loc2 : locs[1];
            if (!clearPathNode(graph, reg, locs[0], end_loc)) return false;
        }
        return true;
    }

    /**
     * 1:1 port of {@code register_propagation(graph, du, ud)}.  Iterates
     * to fix-point, replacing single-defined uses with their RHS
     * expressions when the substitution is safe (no intervening side
     * effects or redefinitions).
     */
    public static void registerPropagation(Graph graph,
                                           Map<VarLoc, List<Integer>> du,
                                           Map<VarLoc, List<Integer>> ud) {
        boolean change = true;
        while (change) {
            change = false;
            for (Node node : graph.rpo) {
                if (!(node instanceof BasicBlock)) continue;
                BasicBlock bb = (BasicBlock) node;
                for (Object[] pair : new ArrayList<>(bb.getLocWithIns())) {
                    int i = (Integer) pair[0];
                    IRForm ins = (IRForm) pair[1];
                    logger.debug("Treating instruction {}: {}", i, ins);
                    logger.debug("  Used vars: {}", ins.getUsedVars());
                    for (Object var : new ArrayList<>(ins.getUsedVars())) {
                        List<Integer> locs = ud.get(new VarLoc(var, i));
                        logger.debug("    var {} defined in lines {}", var, locs);
                        if (locs == null || locs.size() != 1) continue;
                        int loc = locs.get(0);
                        if (loc < 0) continue;
                        Object[] origPair = graph.getInsFromLoc(loc);
                        if (origPair == null) continue;
                        IRForm orig_ins = (IRForm) origPair[1];
                        logger.debug("     -> {}", orig_ins);
                        logger.debug("     -> DU({}, {}) = {}",
                                var, loc, du.get(new VarLoc(var, loc)));
                        if (!orig_ins.isPropagable()) {
                            logger.debug("    {} not propagable...", orig_ins);
                            continue;
                        }
                        Object rhs = orig_ins.getRhs();
                        boolean rhsIsConst = (rhs instanceof IRForm) && ((IRForm) rhs).isConst();
                        if (!rhsIsConst) {
                            List<Integer> duAtDef = du.get(new VarLoc(var, loc));
                            if (duAtDef != null && duAtDef.size() > 1) {
                                logger.debug("       => variable has multiple uses and is not const => skip");
                                continue;
                            }
                            boolean safe = true;
                            List<Object> origUsedVars = orig_ins.getUsedVars();
                            logger.debug("    variables used by the original instruction: {}", origUsedVars);
                            for (Object var2 : origUsedVars) {
                                if (!clearPath(graph, var2, loc, i)) {
                                    safe = false;
                                    break;
                                }
                            }
                            if (!safe) {
                                logger.debug("Propagation NOT SAFE");
                                continue;
                            }
                        }
                        if (orig_ins.hasSideEffect()) {
                            if (!clearPath(graph, null, loc, i)) {
                                logger.debug("        {} has side effect and the path is not clear !", orig_ins);
                                continue;
                            }
                        }
                        logger.debug("     => Modification of the instruction!");
                        logger.debug("      - BEFORE: {}", ins);
                        ins.replace(var, rhs);
                        logger.debug("      -> AFTER: {}", ins);
                        List<Integer> udAtUse = ud.get(new VarLoc(var, i));
                        logger.debug("\t UD({}, {}) : {}", var, i, udAtUse);
                        if (udAtUse != null) udAtUse.remove(Integer.valueOf(loc));
                        logger.debug("\t    -> {}", udAtUse);
                        if (udAtUse == null || udAtUse.isEmpty()) {
                            ud.remove(new VarLoc(var, i));
                        }
                        for (Object var2 : orig_ins.getUsedVars()) {
                            List<Integer> old_ud = ud.get(new VarLoc(var2, loc));
                            logger.debug("\t  ud({}, {}) = {}", var2, loc, old_ud);
                            if (old_ud == null) continue;
                            ud.computeIfAbsent(new VarLoc(var2, i), k -> new ArrayList<>())
                              .addAll(old_ud);
                            logger.debug("\t  - ud({}, {}) = {}", var2, i, ud.get(new VarLoc(var2, i)));
                            ud.remove(new VarLoc(var2, loc));
                            for (int def_loc : old_ud) {
                                List<Integer> duList = du.get(new VarLoc(var2, def_loc));
                                if (duList != null) {
                                    duList.remove(Integer.valueOf(loc));
                                    duList.add(i);
                                }
                            }
                        }
                        List<Integer> new_du = du.get(new VarLoc(var, loc));
                        logger.debug("\t new_du({}, {}): {}", var, loc, new_du);
                        if (new_du != null) new_du.remove(Integer.valueOf(i));
                        logger.debug("\t    -> {}", new_du);
                        if (new_du == null || new_du.isEmpty()) {
                            logger.debug("\t  REMOVING INS {}", loc);
                            du.remove(new VarLoc(var, loc));
                            graph.removeIns(loc);
                            change = true;
                        }
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------
    //  group_variables / split_variables – the SSA-style versioning.
    // -----------------------------------------------------------------

    /**
     * 1:1 port of {@code group_variables(lvars, DU, UD)}.  Returns a
     * map from each variable id to its list of (defs, uses) connected
     * components – Python's "version groups" used by
     * {@link #splitVariables}.
     */
    public static Map<Object, List<Object[]>> groupVariables(Map<Object, IRForm> lvars,
                                                             Map<VarLoc, List<Integer>> DU,
                                                             Map<VarLoc, List<Integer>> UD) {
        Map<Object, List<Integer>> treated = new HashMap<>();
        Map<Object, List<Object[]>> variables = new LinkedHashMap<>();

        // Python: sorted(DU, key=lambda x: (str(x[0]), str(x[1]))) – stringly
        // sorted for determinism.  Replicate exactly.
        List<VarLoc> sortedKeys = new ArrayList<>(DU.keySet());
        sortedKeys.sort((a, b) -> {
            int cmp = String.valueOf(a.var).compareTo(String.valueOf(b.var));
            if (cmp != 0) return cmp;
            return String.valueOf(a.loc).compareTo(String.valueOf(b.loc));
        });

        for (VarLoc key : sortedKeys) {
            Object var = key.var;
            int loc = key.loc;
            if (!lvars.containsKey(var)) continue;
            List<Integer> treatedLocs = treated.computeIfAbsent(var, k -> new ArrayList<>());
            if (treatedLocs.contains(loc)) continue;
            List<Integer> defs = new ArrayList<>();
            defs.add(loc);
            Set<Integer> uses = new LinkedHashSet<>(DU.getOrDefault(key, Collections.emptyList()));
            boolean change = true;
            while (change) {
                change = false;
                for (Integer use : new ArrayList<>(uses)) {
                    List<Integer> ldefs = UD.getOrDefault(new VarLoc(var, use), Collections.emptyList());
                    for (Integer ldef : ldefs) {
                        if (!defs.contains(ldef)) {
                            defs.add(ldef);
                            change = true;
                        }
                    }
                }
                for (int idx = 1; idx < defs.size(); idx++) {
                    Integer ldef = defs.get(idx);
                    Set<Integer> luses = new LinkedHashSet<>(DU.getOrDefault(new VarLoc(var, ldef), Collections.emptyList()));
                    for (Integer use : luses) {
                        if (!uses.contains(use)) {
                            uses.add(use);
                            change = true;
                        }
                    }
                }
            }
            treatedLocs.addAll(defs);
            variables.computeIfAbsent(var, k -> new ArrayList<>())
                     .add(new Object[]{defs, new ArrayList<>(uses)});
        }
        return variables;
    }

    /**
     * 1:1 port of {@code split_variables(graph, lvars, DU, UD)}.  Names
     * each version of a multi-version variable {@code <var>_<i>} (the
     * source of androguard's {@code v0_1} / {@code v0_5} register
     * naming).
     */
    @SuppressWarnings("unchecked")
    public static void splitVariables(Graph graph,
                                      Map<Object, IRForm> lvars,
                                      Map<VarLoc, List<Integer>> DU,
                                      Map<VarLoc, List<Integer>> UD) {
        Map<Object, List<Object[]>> variables = groupVariables(lvars, DU, UD);
        // Optional one-shot probe for parity-corpus diagnostics – pass
        // -DdadSplitVariablesTrace=true and the per-method lvars / DU /
        // groupVariables shape will be dumped to stdout.  Off by
        // default; intentionally cheap when disabled.
        if (Boolean.getBoolean("dadSplitVariablesTrace")) {
            java.util.Set<Object> intRegs = new java.util.TreeSet<>(
                    java.util.Comparator.comparing(Object::toString));
            for (Object k : lvars.keySet()) if (k instanceof Integer) intRegs.add(k);
            System.out.println("  [trace-java] lvars(int): " + intRegs);
            java.util.Set<Object> duRegs = new java.util.TreeSet<>(
                    java.util.Comparator.comparing(Object::toString));
            for (VarLoc k : DU.keySet()) if (k.var instanceof Integer) duRegs.add(k.var);
            System.out.println("  [trace-java] DU regs:    " + duRegs);
            System.out.println("  [trace-java] variables (groupVariables) entries: "
                    + variables.size());
            for (Map.Entry<Object, List<Object[]>> e : variables.entrySet()) {
                int nv = e.getValue().size();
                String marker = nv > 1 ? "  SPLIT" : "  keep ";
                System.out.println("  [trace-java] " + marker + " reg=" + e.getKey()
                        + " nversions=" + nv);
            }
        }
        int nb_vars = 0;
        if (!lvars.isEmpty()) {
            // Python: nb_vars = max(lvars) + 1 – assumes integer keys for
            // lvars when present.  Match exactly.
            for (Object k : lvars.keySet()) {
                if (k instanceof Integer && ((Integer) k) >= nb_vars) {
                    nb_vars = ((Integer) k) + 1;
                }
            }
        }
        for (Map.Entry<Object, List<Object[]>> e : variables.entrySet()) {
            Object var = e.getKey();
            List<Object[]> versions = e.getValue();
            int nversions = versions.size();
            if (nversions == 1) continue;
            IRForm orig_var = lvars.remove(var);
            for (int i = 0; i < versions.size(); i++) {
                Object[] tuple = versions.get(i);
                List<Integer> defs = (List<Integer>) tuple[0];
                List<Integer> uses = (List<Integer>) tuple[1];
                int minDef = Integer.MAX_VALUE;
                for (Integer d : defs) if (d < minDef) minDef = d;
                IRForm new_version;
                if (minDef < 0) {
                    if (orig_var instanceof ThisParam && ((ThisParam) orig_var).this_) {
                        new_version = new ThisParam(var, orig_var.getType());
                    } else {
                        new_version = new Param(var, orig_var.getType());
                    }
                    lvars.put(var, new_version);
                } else {
                    Variable nv = new Variable(nb_vars);
                    nv.setType(orig_var.getType());
                    new_version = nv;
                    lvars.put(nb_vars, new_version);
                    nb_vars++;
                }
                if (new_version instanceof Variable) {
                    ((Variable) new_version).name = var + "_" + i;
                }
                for (Integer loc : defs) {
                    if (loc < 0) continue;
                    Object[] pair = graph.getInsFromLoc(loc);
                    if (pair == null) continue;
                    IRForm ins = (IRForm) pair[1];
                    ins.replaceLhs(new_version);
                    DU.put(new VarLoc(((Variable) new_version).value(), loc),
                           DU.remove(new VarLoc(var, loc)));
                }
                for (Integer loc : uses) {
                    Object[] pair = graph.getInsFromLoc(loc);
                    if (pair == null) continue;
                    IRForm ins = (IRForm) pair[1];
                    ins.replaceVar(var, new_version);
                    UD.put(new VarLoc(((Variable) new_version).value(), loc),
                           UD.remove(new VarLoc(var, loc)));
                }
            }
        }
    }

    /** 1:1 port of {@code reach_def_analysis(graph, lparams)}. */
    public static BasicReachDef reachDefAnalysis(Graph graph, List<? extends IRForm> lparams) {
        Node old_entry = graph.entry;
        Node old_exit = graph.exit;
        DummyNode new_entry = new DummyNode("entry");
        graph.addNode(new_entry);
        graph.addEdge(new_entry, old_entry);
        graph.entry = new_entry;
        DummyNode new_exit = null;
        if (old_exit != null) {
            new_exit = new DummyNode("exit");
            graph.addNode(new_exit);
            graph.addEdge(old_exit, new_exit);
            graph.rpo.add(new_exit);
        }

        BasicReachDef analysis = new BasicReachDef(graph, lparams);
        analysis.run();

        graph.removeNode(new_entry);
        if (old_exit != null) {
            graph.removeNode(new_exit);
        }
        graph.entry = old_entry;
        return analysis;
    }

    /** 1:1 port of {@code build_def_use(graph, lparams)} – returns {@code (UD, DU)}. */
    public static Map<VarLoc, List<Integer>>[] buildDefUse(Graph graph, List<? extends IRForm> lparams) {
        BasicReachDef analysis = reachDefAnalysis(graph, lparams);

        // Optional Step 1 trace for parity-corpus diagnostics: dump the
        // BasicReachDef result's def_to_loc int-register set so we can
        // line it up against the same trace from androguard's
        // reach_def_analysis.  Off by default.
        if (Boolean.getBoolean("dadBuildDefUseTrace")) {
            java.util.Set<Integer> intRegs = new java.util.TreeSet<>();
            for (Object k : analysis.def_to_loc.keySet()) {
                if (k instanceof Integer) intRegs.add((Integer) k);
            }
            System.out.println("  [trace-java-rda] def_to_loc int regs: " + intRegs);
        }

        Map<VarLoc, List<Integer>> UD = new HashMap<>();
        for (Node node : graph.rpo) {
            if (!(node instanceof BasicBlock)) continue;
            BasicBlock bb = (BasicBlock) node;
            for (Object[] pair : bb.getLocWithIns()) {
                int i = (Integer) pair[0];
                IRForm ins = (IRForm) pair[1];
                for (Object var : ins.getUsedVars()) {
                    if (!analysis.def_to_loc.containsKey(var)) continue;
                    Map<Object, Set<Integer>> ldefs = analysis.defs.getOrDefault(node, Collections.emptyMap());
                    int prior_def = -1;
                    for (Integer v : ldefs.getOrDefault(var, Collections.emptySet())) {
                        if (prior_def < v && v < i) prior_def = v;
                    }
                    if (prior_def >= 0) {
                        UD.computeIfAbsent(new VarLoc(var, i), k -> new ArrayList<>()).add(prior_def);
                    } else {
                        Set<Integer> intersect = new HashSet<>(analysis.def_to_loc.get(var));
                        intersect.retainAll(analysis.R.getOrDefault(node, Collections.emptySet()));
                        UD.computeIfAbsent(new VarLoc(var, i), k -> new ArrayList<>()).addAll(intersect);
                    }
                }
            }
        }
        Map<VarLoc, List<Integer>> DU = new HashMap<>();
        for (Map.Entry<VarLoc, List<Integer>> e : UD.entrySet()) {
            VarLoc varLoc = e.getKey();
            List<Integer> defsLoc = e.getValue();
            for (Integer def_loc : defsLoc) {
                DU.computeIfAbsent(new VarLoc(varLoc.var, def_loc), k -> new ArrayList<>())
                  .add(varLoc.loc);
            }
        }
        @SuppressWarnings({"unchecked", "rawtypes"})
        Map<VarLoc, List<Integer>>[] result = new Map[]{UD, DU};
        return result;
    }

    /** 1:1 port of {@code place_declarations(graph, dvars, du, ud)}. */
    public static void placeDeclarations(Graph graph,
                                         Map<Object, IRForm> dvars,
                                         Map<VarLoc, List<Integer>> du,
                                         Map<VarLoc, List<Integer>> ud) {
        Map<Node, Node> idom = graph.immediateDominators();
        for (Node node : graph.postOrder()) {
            if (!(node instanceof BasicBlock)) continue;
            BasicBlock bb = (BasicBlock) node;
            for (Object[] pair : bb.getLocWithIns()) {
                int loc = (Integer) pair[0];
                IRForm ins = (IRForm) pair[1];
                for (Object var : ins.getUsedVars()) {
                    IRForm dv = dvars.get(var);
                    if (!(dv instanceof Variable) || dv instanceof Param) continue;
                    List<Integer> var_defs_locs = ud.getOrDefault(new VarLoc(var, loc), Collections.emptyList());
                    Set<Node> def_nodes = new LinkedHashSet<>();
                    for (Integer def_loc : var_defs_locs) {
                        Node def_node = graph.getNodeFromLoc(def_loc);
                        if (def_node == null || def_node.in_catch) continue;
                        def_nodes.add(def_node);
                    }
                    if (def_nodes.isEmpty()) continue;
                    java.util.Iterator<Node> it = def_nodes.iterator();
                    Node common_dominator = it.next();
                    it.remove();
                    while (it.hasNext()) {
                        common_dominator = nodeCommonDom(idom, common_dominator, it.next());
                        it.remove();
                    }
                    // Python: any(var in range(*common_dominator.ins_range)
                    //              for var in ud[var, loc])
                    if (!(common_dominator instanceof BasicBlock)) continue;
                    int[] cdRange = ((BasicBlock) common_dominator).ins_range;
                    boolean alreadyInside = false;
                    for (Integer udVarLoc : ud.getOrDefault(new VarLoc(var, loc), Collections.emptyList())) {
                        if (udVarLoc >= cdRange[0] && udVarLoc < cdRange[1]) {
                            alreadyInside = true;
                            break;
                        }
                    }
                    if (alreadyInside) continue;
                    ((BasicBlock) common_dominator).addVariableDeclaration(dvars.get(var));
                }
            }
        }
    }

    /**
     * Helper around {@link Util#commonDom} that requires the participating
     * nodes to implement {@link Util.Numbered}.  Our {@link Node} does,
     * so this is a thin re-cast.
     */
    private static Node nodeCommonDom(Map<Node, Node> idom, Node a, Node b) {
        // Use Util.commonDom directly via the Numbered interface.
        Map<Util.Numbered, Util.Numbered> view = new HashMap<>();
        for (Map.Entry<Node, Node> e : idom.entrySet()) {
            view.put(e.getKey(), e.getValue());
        }
        Util.Numbered out = Util.commonDom(view, a, b);
        return (Node) out;
    }
}
