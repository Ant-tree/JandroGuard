package com.jandroguard.decompiler.dataflow;

import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.node.Node;

import java.util.*;

/**
 * Basic reaching definition analysis.
 * Computes which definitions reach each node in the CFG.
 * Converted from androguard.decompiler.dad.dataflow.BasicReachDef.
 */
public class BasicReachDef {

    private final Graph graph;

    /** Available definitions at exit of each node. */
    private final Map<Node, Set<Integer>> a = new LinkedHashMap<>();

    /** Reaching definitions at entry of each node. */
    private final Map<Node, Set<Integer>> r = new LinkedHashMap<>();

    /** Downward-exposed definitions in each node. */
    private final Map<Node, Set<Integer>> db = new LinkedHashMap<>();

    /** Definitions per node per variable: defs[node][var] = set of locs. */
    private final Map<Node, Map<Integer, Set<Integer>>> defs = new LinkedHashMap<>();

    /** All definition locations for each variable. */
    private final Map<Integer, Set<Integer>> defToLoc = new LinkedHashMap<>();

    public BasicReachDef(Graph graph, List<Object> params) {
        this.graph = graph;

        // Initialize entry node with parameter definitions
        Node entry = graph.getEntry();
        Set<Integer> entryA = new LinkedHashSet<>();
        for (int i = 0; i < params.size(); i++) {
            int loc = -(i + 1);
            entryA.add(loc);
            // Use parameter index as the variable key
            defs.computeIfAbsent(entry, k -> new LinkedHashMap<>())
                .computeIfAbsent(i, k -> new LinkedHashSet<>()).add(loc);
            defToLoc.computeIfAbsent(i, k -> new LinkedHashSet<>()).add(loc);
        }
        a.put(entry, entryA);

        // Process other nodes to collect definitions
        for (Node node : graph.getRpo()) {
            Map<Integer, Object> locWithIns = node.getLocWithIns();
            for (Map.Entry<Integer, Object> e : locWithIns.entrySet()) {
                int idx = e.getKey();
                Object ins = e.getValue();
                // Get LHS (defined variable) via reflection/interface
                Integer kill = getLhs(ins);
                if (kill != null) {
                    defs.computeIfAbsent(node, k -> new LinkedHashMap<>())
                        .computeIfAbsent(kill, k -> new LinkedHashSet<>()).add(idx);
                    defToLoc.computeIfAbsent(kill, k -> new LinkedHashSet<>()).add(idx);
                }
            }
            // Compute downward-exposed definitions (last def of each var in node)
            Map<Integer, Set<Integer>> nodeDefs = defs.getOrDefault(node, Collections.emptyMap());
            Set<Integer> nodeDB = new LinkedHashSet<>();
            for (Set<Integer> values : nodeDefs.values()) {
                if (!values.isEmpty()) {
                    nodeDB.add(Collections.max(values));
                }
            }
            db.put(node, nodeDB);
        }
    }

    /** Run the reaching definition fixpoint analysis. */
    public void run() {
        Deque<Node> nodes = new ArrayDeque<>(graph.getRpo());
        while (!nodes.isEmpty()) {
            Node node = nodes.poll();
            Set<Integer> newR = new LinkedHashSet<>();
            for (Node pred : graph.allPreds(node)) {
                newR.addAll(a.getOrDefault(pred, Collections.emptySet()));
            }
            if (!newR.isEmpty() && !newR.equals(r.get(node))) {
                r.put(node, newR);
                for (Node suc : graph.allSucs(node)) {
                    if (!nodes.contains(suc)) {
                        nodes.add(suc);
                    }
                }
            }

            // Kill: all locs for variables defined in this node
            Set<Integer> killedLocs = new LinkedHashSet<>();
            Map<Integer, Set<Integer>> nodeDefs = defs.getOrDefault(node, Collections.emptyMap());
            for (int reg : nodeDefs.keySet()) {
                killedLocs.addAll(defToLoc.getOrDefault(reg, Collections.emptySet()));
            }

            Set<Integer> surviving = new LinkedHashSet<>();
            for (int loc : r.getOrDefault(node, Collections.emptySet())) {
                if (!killedLocs.contains(loc)) {
                    surviving.add(loc);
                }
            }
            Set<Integer> newA = new LinkedHashSet<>(surviving);
            newA.addAll(db.getOrDefault(node, Collections.emptySet()));

            if (!newA.equals(a.get(node))) {
                a.put(node, newA);
                for (Node suc : graph.allSucs(node)) {
                    if (!nodes.contains(suc)) {
                        nodes.add(suc);
                    }
                }
            }
        }
    }

    // --- Accessors for build_def_use ---

    public Map<Node, Map<Integer, Set<Integer>>> getDefs() { return defs; }
    public Map<Integer, Set<Integer>> getDefToLoc() { return defToLoc; }
    public Map<Node, Set<Integer>> getR() { return r; }

    /**
     * Extract LHS variable from an instruction.
     * Delegates to the instruction's getLhs() method.
     */
    private static Integer getLhs(Object ins) {
        // Will be connected to instruction interface in Phase 6-3
        try {
            java.lang.reflect.Method m = ins.getClass().getMethod("getLhs");
            return (Integer) m.invoke(ins);
        } catch (Exception e) {
            return null;
        }
    }
}
