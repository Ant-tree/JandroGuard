package com.jandroguard.decompiler.dad.dataflow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.graph.Graph;
import com.jandroguard.decompiler.dad.instruction.IRForm;

/**
 * 1:1 port of {@code dataflow.py BasicReachDef}.
 *
 * <p>Classic reaching-definitions fix-point iteration: for every node
 * compute the set of definition locations that may reach its entry
 * ({@link #R}) and exit ({@link #A}).  Method parameters get the
 * synthetic locations {@code -1, -2, …} so the analysis can treat
 * them uniformly with body-defined registers.</p>
 *
 * <p>The Python implementation uses {@code defaultdict(set)} +
 * {@code defaultdict(lambda: defaultdict(set))}; in Java we open-code
 * the nesting via {@link Map#computeIfAbsent} so the on-demand
 * insertion semantics match.</p>
 */
public class BasicReachDef {

    public final Graph g;
    /** Per-node out-set (definition locations live at the node's exit). */
    public final Map<Node, Set<Integer>> A = new HashMap<>();
    /** Per-node in-set (definition locations reaching the node's entry). */
    public final Map<Node, Set<Integer>> R = new HashMap<>();
    /** Per-node "definitions born here" – sources of the out-set's contribution. */
    public final Map<Node, Set<Integer>> DB = new HashMap<>();
    /** node → reg → locations the reg is defined at within that node. */
    public final Map<Node, Map<Object, Set<Integer>>> defs = new HashMap<>();
    /** reg → all locations the reg is ever defined at (across the whole graph). */
    public final Map<Object, Set<Integer>> def_to_loc = new HashMap<>();

    public BasicReachDef(Graph graph, List<? extends IRForm> params) {
        this.g = graph;
        Node entry = graph.entry;
        // Initialise the {@code A[entry]} set with synthetic param locations
        // {-1, -2, ..., -len(params)} – Python's
        // {@code set(range(-1, -len(params) - 1, -1))}.
        Set<Integer> aEntry = A.computeIfAbsent(entry, k -> new HashSet<>());
        for (int loc = 1; loc <= params.size(); loc++) {
            aEntry.add(-loc);
        }
        // For each param, register its def location in defs[entry][paramKey]
        // and def_to_loc[paramKey].  Python's `lparams` is a list of
        // register ints (DvMethod.lparams.append(start)), so the
        // resulting def_to_loc[reg_int] = {-loc}.  We get IRForm
        // wrappers (ThisParam / Param) instead, but the rest of the
        // pipeline (buildDefUse's `ins.getUsedVars()`, splitVariables)
        // keys off register ints – so we extract the underlying
        // register int via {@code IRForm.getV()} and use that as the
        // key here.  Mismatch was visible as missing this/parameter
        // registers in def_to_loc – e.g. method `b()` showing only
        // [0] instead of [0, 1] – which then made buildDefUse skip
        // every {@code (this_reg, loc)} use, dropping subsequent
        // splitVariables nversions counts by 1 across the corpus.
        for (int i = 0; i < params.size(); i++) {
            IRForm param = params.get(i);
            Object paramKey = param.getV();
            int loc = -(i + 1);
            defs.computeIfAbsent(entry, k -> new HashMap<>())
                .computeIfAbsent(paramKey, k -> new HashSet<>())
                .add(loc);
            def_to_loc.computeIfAbsent(paramKey, k -> new HashSet<>()).add(loc);
        }
        // For each non-entry node, walk its instructions and record the
        // {@code lhs}s as def locations.
        for (Node node : graph.rpo) {
            if (!(node instanceof BasicBlock)) continue;
            BasicBlock bb = (BasicBlock) node;
            for (Object[] pair : bb.getLocWithIns()) {
                int i = (Integer) pair[0];
                IRForm ins = (IRForm) pair[1];
                Object kill = ins.getLhs();
                if (kill != null) {
                    defs.computeIfAbsent(node, k -> new HashMap<>())
                        .computeIfAbsent(kill, k -> new HashSet<>())
                        .add(i);
                    def_to_loc.computeIfAbsent(kill, k -> new HashSet<>()).add(i);
                }
            }
            // {@code DB[node].add(max(values))} – the most recent def loc
            // for each register at the node's exit feeds its out-set.
            Map<Object, Set<Integer>> nodeDefs = defs.getOrDefault(node, java.util.Collections.emptyMap());
            for (Set<Integer> values : nodeDefs.values()) {
                int max = Integer.MIN_VALUE;
                for (int v : values) if (v > max) max = v;
                if (max != Integer.MIN_VALUE) {
                    DB.computeIfAbsent(node, k -> new HashSet<>()).add(max);
                }
            }
        }
    }

    /** 1:1 port of {@code BasicReachDef.run()}. */
    public void run() {
        // Worklist seeded with the RPO order; nodes get re-queued when
        // their R / A sets change.
        Deque<Node> nodes = new ArrayDeque<>(g.rpo);
        while (!nodes.isEmpty()) {
            Node node = nodes.pollFirst();
            Set<Integer> newR = new HashSet<>();
            for (Node pred : g.allPreds(node)) {
                newR.addAll(A.getOrDefault(pred, java.util.Collections.emptySet()));
            }
            Set<Integer> currentR = R.computeIfAbsent(node, k -> new HashSet<>());
            if (!newR.isEmpty() && !newR.equals(currentR)) {
                R.put(node, newR);
                for (Node suc : g.allSucs(node)) {
                    if (!nodes.contains(suc)) nodes.addLast(suc);
                }
            }

            Set<Integer> killed_locs = new HashSet<>();
            for (Object reg : defs.getOrDefault(node, java.util.Collections.emptyMap()).keySet()) {
                killed_locs.addAll(def_to_loc.getOrDefault(reg, java.util.Collections.emptySet()));
            }

            Set<Integer> A_new = new HashSet<>();
            for (Integer loc : R.getOrDefault(node, java.util.Collections.emptySet())) {
                if (!killed_locs.contains(loc)) A_new.add(loc);
            }
            // {@code newA = A.union(self.DB[node])}.
            Set<Integer> newA = new HashSet<>(A_new);
            newA.addAll(DB.getOrDefault(node, java.util.Collections.emptySet()));
            Set<Integer> currentA = A.computeIfAbsent(node, k -> new HashSet<>());
            if (!newA.equals(currentA)) {
                A.put(node, newA);
                for (Node suc : g.allSucs(node)) {
                    if (!nodes.contains(suc)) nodes.addLast(suc);
                }
            }
        }
    }
}
