package com.jandroguard.decompiler.dataflow;

import com.jandroguard.decompiler.block.BasicBlock;
import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.node.Node;
import com.jandroguard.decompiler.util.DecompilerUtil;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Dataflow analysis utilities: def-use/use-def chains, dead code elimination,
 * register propagation, variable splitting, and declaration placement.
 * Converted from androguard.decompiler.dad.dataflow.
 */
public final class DataFlow {

    private static final Logger logger = LoggerFactory.getLogger(DataFlow.class);

    private DataFlow() {}

    // ========================================================================
    // Def-Use chain management
    // ========================================================================

    /**
     * Key for DU/UD chain maps: (variable, location).
     */
    public static final class VarLoc {
        public final int var;
        public final int loc;

        public VarLoc(int var, int loc) {
            this.var = var;
            this.loc = loc;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof VarLoc)) return false;
            VarLoc vl = (VarLoc) o;
            return var == vl.var && loc == vl.loc;
        }

        @Override
        public int hashCode() {
            return 31 * var + loc;
        }

        @Override
        public String toString() {
            return "(" + var + ", " + loc + ")";
        }
    }

    /**
     * Update the DU chain of the instruction at loc to prepare for removal.
     */
    public static void updateChain(Graph graph, int loc,
                                   Map<VarLoc, List<Integer>> du,
                                   Map<VarLoc, List<Integer>> ud) {
        Object ins = graph.getInsFromLoc(loc);
        if (ins == null) return;

        for (int var : getUsedVars(ins)) {
            VarLoc varLoc = new VarLoc(var, loc);
            List<Integer> defLocs = ud.getOrDefault(varLoc, Collections.emptyList());
            for (int defLoc : new ArrayList<>(defLocs)) {
                VarLoc defVarLoc = new VarLoc(var, defLoc);
                List<Integer> duList = du.get(defVarLoc);
                if (duList != null) {
                    duList.remove(Integer.valueOf(loc));
                }
                List<Integer> udList = ud.get(varLoc);
                if (udList != null) {
                    udList.remove(Integer.valueOf(defLoc));
                }
                if (ud.containsKey(varLoc) && ud.get(varLoc).isEmpty()) {
                    ud.remove(varLoc);
                }

                if (defLoc >= 0 && du.containsKey(defVarLoc) && du.get(defVarLoc).isEmpty()) {
                    du.remove(defVarLoc);
                    Object defIns = graph.getInsFromLoc(defLoc);
                    if (defIns == null) continue;
                    if (isCall(defIns)) {
                        removeDefinedVar(defIns);
                    } else if (hasSideEffect(defIns)) {
                        continue;
                    } else {
                        updateChain(graph, defLoc, du, ud);
                        graph.removeIns(defLoc);
                    }
                }
            }
        }
    }

    /**
     * Run dead code elimination.
     */
    public static void deadCodeElimination(Graph graph,
                                           Map<VarLoc, List<Integer>> du,
                                           Map<VarLoc, List<Integer>> ud) {
        for (Node node : graph.getRpo()) {
            Map<Integer, Object> locIns = node.getLocWithIns();
            for (Map.Entry<Integer, Object> entry : locIns.entrySet()) {
                int i = entry.getKey();
                Object ins = entry.getValue();
                Integer reg = getLhs(ins);
                if (reg != null) {
                    VarLoc vl = new VarLoc(reg, i);
                    if (!du.containsKey(vl)) {
                        if (isCall(ins)) {
                            removeDefinedVar(ins);
                        } else if (hasSideEffect(ins)) {
                            continue;
                        } else {
                            updateChain(graph, i, du, ud);
                            graph.removeIns(i);
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // Clear path checking
    // ========================================================================

    private static boolean clearPathNode(Graph graph, Integer reg, int loc1, int loc2) {
        for (int loc = loc1; loc < loc2; loc++) {
            Object ins = graph.getInsFromLoc(loc);
            if (ins == null) continue;
            Integer lhs = getLhs(ins);
            if ((reg != null && reg.equals(lhs)) || hasSideEffect(ins)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Check that the path from loc1 to loc2 is clear of side effects
     * and that the variable reg is not redefined along the path.
     */
    public static boolean clearPath(Graph graph, Integer reg, int loc1, int loc2) {
        Node node1 = graph.getNodeFromLoc(loc1);
        Node node2 = graph.getNodeFromLoc(loc2);

        if (node1 == node2) {
            return clearPathNode(graph, reg, loc1 + 1, loc2);
        }

        if (node1 instanceof BasicBlock) {
            int[] range = ((BasicBlock) node1).getInsRange();
            if (range != null && !clearPathNode(graph, reg, loc1 + 1, range[1])) {
                return false;
            }
        }

        Map<Node, Node> doms = graph.immediateDominators();
        List<Node> path = DecompilerUtil.buildPath(doms, node1, node2);
        for (Node node : path) {
            if (node instanceof BasicBlock) {
                int[] locs = ((BasicBlock) node).getInsRange();
                if (locs != null) {
                    int endLoc = (locs[0] <= loc2 && loc2 <= locs[1]) ? loc2 : locs[1];
                    if (!clearPathNode(graph, reg, locs[0], endLoc)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // ========================================================================
    // Register propagation
    // ========================================================================

    /**
     * Propagate temporary registers between instructions and remove them
     * when no longer needed.
     */
    public static void registerPropagation(Graph graph,
                                           Map<VarLoc, List<Integer>> du,
                                           Map<VarLoc, List<Integer>> ud) {
        boolean change = true;
        while (change) {
            change = false;
            for (Node node : graph.getRpo()) {
                Map<Integer, Object> locIns = node.getLocWithIns();
                for (Map.Entry<Integer, Object> entry : locIns.entrySet()) {
                    int i = entry.getKey();
                    Object ins = entry.getValue();

                    for (int var : getUsedVars(ins)) {
                        VarLoc vl = new VarLoc(var, i);
                        List<Integer> locs = ud.getOrDefault(vl, Collections.emptyList());
                        if (locs.size() != 1) continue;

                        int loc = locs.get(0);
                        if (loc < 0) continue;  // method parameter

                        Object origIns = graph.getInsFromLoc(loc);
                        if (origIns == null) continue;

                        if (!isPropagable(origIns)) continue;

                        Object rhs = getRhs(origIns);
                        if (rhs != null && !isConst(rhs)) {
                            VarLoc duVl = new VarLoc(var, loc);
                            List<Integer> duList = du.getOrDefault(duVl, Collections.emptyList());
                            if (duList.size() > 1) continue;

                            boolean safe = true;
                            for (int var2 : getUsedVars(origIns)) {
                                if (!clearPath(graph, var2, loc, i)) {
                                    safe = false;
                                    break;
                                }
                            }
                            if (!safe) continue;
                        }

                        if (hasSideEffect(origIns)) {
                            if (!clearPath(graph, null, loc, i)) continue;
                        }

                        // Perform propagation
                        replace(ins, var, rhs);

                        // Update UD/DU chains
                        ud.getOrDefault(vl, Collections.emptyList()).remove(Integer.valueOf(loc));
                        if (ud.containsKey(vl) && ud.get(vl).isEmpty()) {
                            ud.remove(vl);
                        }

                        for (int var2 : getUsedVars(origIns)) {
                            VarLoc oldUd = new VarLoc(var2, loc);
                            List<Integer> oldUdList = ud.get(oldUd);
                            if (oldUdList == null) continue;

                            VarLoc newUd = new VarLoc(var2, i);
                            ud.computeIfAbsent(newUd, k -> new ArrayList<>()).addAll(oldUdList);
                            ud.remove(oldUd);

                            for (int defLoc : oldUdList) {
                                VarLoc defVl = new VarLoc(var2, defLoc);
                                List<Integer> duList = du.get(defVl);
                                if (duList != null) {
                                    duList.remove(Integer.valueOf(loc));
                                    duList.add(i);
                                }
                            }
                        }

                        VarLoc newDu = new VarLoc(var, loc);
                        List<Integer> newDuList = du.getOrDefault(newDu, Collections.emptyList());
                        newDuList.remove(Integer.valueOf(i));
                        if (newDuList.isEmpty()) {
                            du.remove(newDu);
                            graph.removeIns(loc);
                            change = true;
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // Variable splitting
    // ========================================================================

    /**
     * Group variable definitions and uses into connected components.
     */
    public static Map<Integer, List<int[][]>> groupVariables(
            Map<Integer, Object> lvars,
            Map<VarLoc, List<Integer>> du,
            Map<VarLoc, List<Integer>> ud) {

        Map<Integer, List<Integer>> treated = new LinkedHashMap<>();
        Map<Integer, List<int[][]>> variables = new LinkedHashMap<>();

        List<VarLoc> sortedKeys = new ArrayList<>(du.keySet());
        sortedKeys.sort(Comparator.comparingInt((VarLoc vl) -> vl.var)
                .thenComparingInt(vl -> vl.loc));

        for (VarLoc vl : sortedKeys) {
            int var = vl.var;
            int loc = vl.loc;
            if (!lvars.containsKey(var)) continue;
            List<Integer> treatedLocs = treated.computeIfAbsent(var, k -> new ArrayList<>());
            if (treatedLocs.contains(loc)) continue;

            List<Integer> defs = new ArrayList<>();
            defs.add(loc);
            Set<Integer> uses = new LinkedHashSet<>(du.getOrDefault(vl, Collections.emptyList()));

            boolean change = true;
            while (change) {
                change = false;
                for (int use : new ArrayList<>(uses)) {
                    VarLoc useVl = new VarLoc(var, use);
                    List<Integer> ldefs = ud.getOrDefault(useVl, Collections.emptyList());
                    for (int ldef : ldefs) {
                        if (!defs.contains(ldef)) {
                            defs.add(ldef);
                            change = true;
                        }
                    }
                }
                for (int j = 1; j < defs.size(); j++) {
                    VarLoc defVl = new VarLoc(var, defs.get(j));
                    List<Integer> luses = du.getOrDefault(defVl, Collections.emptyList());
                    for (int use : luses) {
                        if (!uses.contains(use)) {
                            uses.add(use);
                            change = true;
                        }
                    }
                }
            }
            treatedLocs.addAll(defs);
            variables.computeIfAbsent(var, k -> new ArrayList<>())
                    .add(new int[][]{defs.stream().mapToInt(Integer::intValue).toArray(),
                            uses.stream().mapToInt(Integer::intValue).toArray()});
        }
        return variables;
    }

    /**
     * Split variables with multiple disjoint def-use webs.
     */
    public static void splitVariables(Graph graph, Map<Integer, Object> lvars,
                                      Map<VarLoc, List<Integer>> du,
                                      Map<VarLoc, List<Integer>> ud) {
        Map<Integer, List<int[][]>> variables = groupVariables(lvars, du, ud);

        int nbVars = lvars.isEmpty() ? 0 : Collections.max(lvars.keySet()) + 1;

        for (Map.Entry<Integer, List<int[][]>> entry : variables.entrySet()) {
            int var = entry.getKey();
            List<int[][]> versions = entry.getValue();
            if (versions.size() <= 1) continue;

            Object origVar = lvars.remove(var);
            for (int i = 0; i < versions.size(); i++) {
                int[] defs = versions.get(i)[0];
                int[] uses = versions.get(i)[1];

                // Check if this is a parameter version (min def < 0)
                int minDef = Integer.MAX_VALUE;
                for (int d : defs) {
                    if (d < minDef) minDef = d;
                }

                int newVar;
                if (minDef < 0) {
                    // Parameter - keep same register
                    newVar = var;
                    lvars.put(var, origVar);
                } else {
                    newVar = nbVars++;
                    lvars.put(newVar, origVar);
                }

                for (int loc : defs) {
                    if (loc < 0) continue;
                    Object ins = graph.getInsFromLoc(loc);
                    if (ins != null) {
                        replaceLhs(ins, newVar);
                    }
                    VarLoc oldKey = new VarLoc(var, loc);
                    VarLoc newKey = new VarLoc(newVar, loc);
                    if (du.containsKey(oldKey)) {
                        du.put(newKey, du.remove(oldKey));
                    }
                }
                for (int loc : uses) {
                    Object ins = graph.getInsFromLoc(loc);
                    if (ins != null) {
                        replaceVar(ins, var, newVar);
                    }
                    VarLoc oldKey = new VarLoc(var, loc);
                    VarLoc newKey = new VarLoc(newVar, loc);
                    if (ud.containsKey(oldKey)) {
                        ud.put(newKey, ud.remove(oldKey));
                    }
                }
            }
        }
    }

    // ========================================================================
    // Reaching definition analysis entry point
    // ========================================================================

    /**
     * Run reaching definition analysis with temporary entry/exit nodes.
     */
    public static BasicReachDef reachDefAnalysis(Graph graph, List<Object> lparams) {
        Node oldEntry = graph.getEntry();
        Node oldExit = graph.getExit();

        DummyNode newEntry = new DummyNode("entry");
        graph.addNode(newEntry);
        graph.addEdge(newEntry, oldEntry);
        graph.setEntry(newEntry);

        if (oldExit != null) {
            DummyNode newExit = new DummyNode("exit");
            graph.addNode(newExit);
            graph.addEdge(oldExit, newExit);
            graph.getRpo().add(newExit);
        }

        BasicReachDef analysis = new BasicReachDef(graph, lparams);
        analysis.run();

        // Remove temporary nodes
        graph.removeNode(newEntry);
        if (oldExit != null) {
            DummyNode exitNode = null;
            for (Node n : graph.getNodes()) {
                if (n instanceof DummyNode && "exit".equals(n.getName())) {
                    exitNode = (DummyNode) n;
                    break;
                }
            }
            if (exitNode != null) {
                graph.removeNode(exitNode);
            }
        }
        graph.setEntry(oldEntry);
        return analysis;
    }

    /**
     * Build Def-Use and Use-Def chains.
     * @return pair of [UD, DU] maps
     */
    @SuppressWarnings("unchecked")
    public static Map<VarLoc, List<Integer>>[] buildDefUse(Graph graph, List<Object> lparams) {
        BasicReachDef analysis = reachDefAnalysis(graph, lparams);

        Map<VarLoc, List<Integer>> ud = new LinkedHashMap<>();

        for (Node node : graph.getRpo()) {
            Map<Integer, Object> locIns = node.getLocWithIns();
            for (Map.Entry<Integer, Object> entry : locIns.entrySet()) {
                int i = entry.getKey();
                Object ins = entry.getValue();

                for (int var : getUsedVars(ins)) {
                    if (!analysis.getDefToLoc().containsKey(var)) continue;

                    Map<Integer, Set<Integer>> nodeDefs = analysis.getDefs()
                            .getOrDefault(node, Collections.emptyMap());
                    int priorDef = -1;
                    for (int v : nodeDefs.getOrDefault(var, Collections.emptySet())) {
                        if (priorDef < v && v < i) {
                            priorDef = v;
                        }
                    }
                    VarLoc vl = new VarLoc(var, i);
                    if (priorDef >= 0) {
                        ud.computeIfAbsent(vl, k -> new ArrayList<>()).add(priorDef);
                    } else {
                        Set<Integer> intersect = new LinkedHashSet<>(
                                analysis.getDefToLoc().getOrDefault(var, Collections.emptySet()));
                        intersect.retainAll(analysis.getR().getOrDefault(node, Collections.emptySet()));
                        ud.computeIfAbsent(vl, k -> new ArrayList<>()).addAll(intersect);
                    }
                }
            }
        }

        Map<VarLoc, List<Integer>> du = new LinkedHashMap<>();
        for (Map.Entry<VarLoc, List<Integer>> entry : ud.entrySet()) {
            int var = entry.getKey().var;
            int loc = entry.getKey().loc;
            for (int defLoc : entry.getValue()) {
                VarLoc duKey = new VarLoc(var, defLoc);
                du.computeIfAbsent(duKey, k -> new ArrayList<>()).add(loc);
            }
        }

        return new Map[]{ud, du};
    }

    /**
     * Place variable declarations at the appropriate dominator nodes.
     */
    public static void placeDeclarations(Graph graph, Map<Integer, Object> dvars,
                                         Map<VarLoc, List<Integer>> du,
                                         Map<VarLoc, List<Integer>> ud) {
        Map<Node, Node> idom = graph.immediateDominators();
        for (Node node : graph.postOrder()) {
            Map<Integer, Object> locIns = node.getLocWithIns();
            for (Map.Entry<Integer, Object> entry : locIns.entrySet()) {
                int loc = entry.getKey();
                Object ins = entry.getValue();

                for (int var : getUsedVars(ins)) {
                    Object dvar = dvars.get(var);
                    if (dvar == null) continue;
                    // Skip Param types - only process Variable types
                    // (will be refined when instruction types are connected)

                    VarLoc vl = new VarLoc(var, loc);
                    List<Integer> varDefsLocs = ud.getOrDefault(vl, Collections.emptyList());
                    Set<Node> defNodes = new LinkedHashSet<>();
                    for (int defLoc : varDefsLocs) {
                        Node defNode = graph.getNodeFromLoc(defLoc);
                        if (defNode != null && !defNode.isInCatch()) {
                            defNodes.add(defNode);
                        }
                    }
                    if (defNodes.isEmpty()) continue;

                    Node commonDominator = null;
                    for (Node defNode : defNodes) {
                        if (commonDominator == null) {
                            commonDominator = defNode;
                        } else {
                            commonDominator = DecompilerUtil.commonDom(idom, commonDominator, defNode);
                        }
                    }
                    if (commonDominator != null) {
                        commonDominator.addVariableDeclaration(dvar);
                    }
                }
            }
        }
    }

    // ========================================================================
    // Instruction interface helpers (delegate via reflection until connected)
    // ========================================================================

    private static Integer getLhs(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("getLhs");
            return (Integer) m.invoke(ins);
        } catch (Exception e) {
            return null;
        }
    }

    private static int[] getUsedVars(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("getUsedVars");
            Object result = m.invoke(ins);
            if (result instanceof int[]) return (int[]) result;
            if (result instanceof List) {
                List<?> list = (List<?>) result;
                int[] arr = new int[list.size()];
                for (int i = 0; i < list.size(); i++) {
                    arr[i] = (Integer) list.get(i);
                }
                return arr;
            }
        } catch (Exception e) {
            // ignore
        }
        return new int[0];
    }

    private static boolean isCall(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("isCall");
            return (Boolean) m.invoke(ins);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean hasSideEffect(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("hasSideEffect");
            return (Boolean) m.invoke(ins);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isPropagable(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("isPropagable");
            return (Boolean) m.invoke(ins);
        } catch (Exception e) {
            return false;
        }
    }

    private static Object getRhs(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("getRhs");
            return m.invoke(ins);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isConst(Object rhs) {
        try {
            java.lang.reflect.Method m = rhs.getClass().getMethod("isConst");
            return (Boolean) m.invoke(rhs);
        } catch (Exception e) {
            return false;
        }
    }

    private static void removeDefinedVar(Object ins) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("removeDefinedVar");
            m.invoke(ins);
        } catch (Exception e) {
            // ignore
        }
    }

    private static void replace(Object ins, int var, Object rhs) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("replace", int.class, Object.class);
            m.invoke(ins, var, rhs);
        } catch (Exception e) {
            // ignore
        }
    }

    private static void replaceLhs(Object ins, int newVar) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("replaceLhs", int.class);
            m.invoke(ins, newVar);
        } catch (Exception e) {
            // ignore
        }
    }

    private static void replaceVar(Object ins, int oldVar, int newVar) {
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("replaceVar", int.class, int.class);
            m.invoke(ins, oldVar, newVar);
        } catch (Exception e) {
            // ignore
        }
    }
}
