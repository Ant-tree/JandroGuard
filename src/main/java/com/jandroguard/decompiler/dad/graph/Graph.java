package com.jandroguard.decompiler.dad.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.GenInvokeRetName;
import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.basicblocks.BlockBuilder;
import com.jandroguard.decompiler.dad.basicblocks.BlockSource;
import com.jandroguard.decompiler.dad.basicblocks.CondBlock;
import com.jandroguard.decompiler.dad.basicblocks.StatementBlock;
import com.jandroguard.decompiler.dad.basicblocks.SwitchBlock;
import com.jandroguard.decompiler.dad.instruction.IRForm;

/**
 * 1:1 port of {@code androguard/decompiler/graph.py}.
 *
 * <p>The CFG datastructure plus the top-level static helpers Python
 * keeps as module functions: {@link #splitIfNodes}, {@link #simplify},
 * {@link #construct}, {@link #domLt}, {@link #bfs}, {@link #makeNode}.</p>
 *
 * <p>Python's {@code draw} (Graphviz PNG output) is dropped per
 * project policy (UI / pentest dep).</p>
 */
public class Graph implements Iterable<Node> {

    private static final Logger logger = LoggerFactory.getLogger(Graph.class);

    public Node entry;
    public Node exit;
    public List<Node> nodes;
    public Map<Node, List<Node>> edges;
    public List<Node> rpo;
    public Map<Node, List<Node>> catch_edges;
    public Map<Node, List<Node>> reverse_edges;
    public Map<Node, List<Node>> reverse_catch_edges;
    public Map<Integer, Object[]> loc_to_ins;          // (loc -> IRForm)
    public Map<int[], Node> loc_to_node;               // ((start,end) -> node)

    public Graph() {
        this.entry = null;
        this.exit = null;
        this.nodes = new ArrayList<>();
        this.edges = new LinkedHashMap<>();
        this.rpo = new ArrayList<>();
        this.catch_edges = new LinkedHashMap<>();
        this.reverse_edges = new LinkedHashMap<>();
        this.reverse_catch_edges = new LinkedHashMap<>();
        this.loc_to_ins = null;
        this.loc_to_node = null;
    }

    public List<Node> sucs(Node node) {
        return edges.getOrDefault(node, java.util.Collections.emptyList());
    }

    public List<Node> allSucs(Node node) {
        List<Node> out = new ArrayList<>(sucs(node));
        out.addAll(catch_edges.getOrDefault(node, java.util.Collections.emptyList()));
        return out;
    }

    /** {@code preds} excludes nodes whose {@code in_catch} is true (Python parity). */
    public List<Node> preds(Node node) {
        List<Node> out = new ArrayList<>();
        for (Node n : reverse_edges.getOrDefault(node, java.util.Collections.emptyList())) {
            if (!n.in_catch) out.add(n);
        }
        return out;
    }

    public List<Node> allPreds(Node node) {
        List<Node> out = new ArrayList<>(reverse_edges.getOrDefault(node, java.util.Collections.emptyList()));
        out.addAll(reverse_catch_edges.getOrDefault(node, java.util.Collections.emptyList()));
        return out;
    }

    public void addNode(Node node) {
        nodes.add(node);
    }

    public void addEdge(Node e1, Node e2) {
        List<Node> lsucs = edges.computeIfAbsent(e1, k -> new ArrayList<>());
        if (!lsucs.contains(e2)) lsucs.add(e2);
        List<Node> lpreds = reverse_edges.computeIfAbsent(e2, k -> new ArrayList<>());
        if (!lpreds.contains(e1)) lpreds.add(e1);
    }

    public void addCatchEdge(BasicBlock e1, BasicBlock e2) {
        // Python: ensure both endpoints share the same non-empty catch_type.
        String activeType = e1.catch_type != null ? e1.catch_type : e2.catch_type;
        e1.setCatchType(activeType);
        e2.setCatchType(activeType);
        List<Node> lsucs = catch_edges.computeIfAbsent(e1, k -> new ArrayList<>());
        if (!lsucs.contains(e2)) lsucs.add(e2);
        List<Node> lpreds = reverse_catch_edges.computeIfAbsent(e2, k -> new ArrayList<>());
        if (!lpreds.contains(e1)) lpreds.add(e1);
    }

    /** Overload kept open for non-BasicBlock node types that may appear post-structuring. */
    public void addCatchEdge(Node e1, Node e2) {
        if (e1 instanceof BasicBlock && e2 instanceof BasicBlock) {
            addCatchEdge((BasicBlock) e1, (BasicBlock) e2);
            return;
        }
        List<Node> lsucs = catch_edges.computeIfAbsent(e1, k -> new ArrayList<>());
        if (!lsucs.contains(e2)) lsucs.add(e2);
        List<Node> lpreds = reverse_catch_edges.computeIfAbsent(e2, k -> new ArrayList<>());
        if (!lpreds.contains(e1)) lpreds.add(e1);
    }

    public void removeNode(Node node) {
        for (Node pred : new ArrayList<>(reverse_edges.getOrDefault(node, java.util.Collections.emptyList()))) {
            edges.getOrDefault(pred, new ArrayList<>()).remove(node);
        }
        for (Node suc : new ArrayList<>(edges.getOrDefault(node, java.util.Collections.emptyList()))) {
            reverse_edges.getOrDefault(suc, new ArrayList<>()).remove(node);
        }
        List<Node> excPreds = reverse_catch_edges.remove(node);
        if (excPreds != null) {
            for (Node pred : excPreds) {
                catch_edges.getOrDefault(pred, new ArrayList<>()).remove(node);
            }
        }
        List<Node> excSucs = catch_edges.remove(node);
        if (excSucs != null) {
            for (Node suc : excSucs) {
                reverse_catch_edges.getOrDefault(suc, new ArrayList<>()).remove(node);
            }
        }
        nodes.remove(node);
        rpo.remove(node);
        // Python `del node` deallocates – Java leaves the object to GC; same
        // observable behaviour since nothing else holds a reference now.
    }

    /**
     * 1:1 port of {@code number_ins}.  Numbers each RPO-ordered node's
     * instructions and indexes them by location.
     */
    public void numberIns() {
        loc_to_ins = new LinkedHashMap<>();
        loc_to_node = new LinkedHashMap<>();
        int num = 0;
        for (Node node : rpo) {
            int startNode = num;
            if (node instanceof BasicBlock) {
                num = ((BasicBlock) node).numberIns(num);
                for (Object[] pair : ((BasicBlock) node).getLocWithIns()) {
                    loc_to_ins.put((Integer) pair[0], pair);
                }
            }
            int endNode = num - 1;
            loc_to_node.put(new int[]{startNode, endNode}, node);
        }
    }

    public Object[] getInsFromLoc(int loc) {
        return loc_to_ins != null ? loc_to_ins.get(loc) : null;
    }

    public Node getNodeFromLoc(int loc) {
        if (loc_to_node == null) return null;
        for (Map.Entry<int[], Node> e : loc_to_node.entrySet()) {
            int[] range = e.getKey();
            if (range[0] <= loc && loc <= range[1]) return e.getValue();
        }
        return null;
    }

    public void removeIns(int loc) {
        Object[] pair = getInsFromLoc(loc);
        if (pair == null) return;
        Node n = getNodeFromLoc(loc);
        if (n instanceof BasicBlock) {
            ((BasicBlock) n).removeIns(loc, (IRForm) pair[1]);
        }
        loc_to_ins.remove(loc);
    }

    /**
     * 1:1 port of {@code compute_rpo}.  Numbers nodes in reverse post
     * order (so a node's predecessors are visited before the node).
     */
    public void computeRpo() {
        int nb = nodes.size() + 1;
        for (Node node : postOrder()) {
            // node.po was set by postOrder; convert to RPO numbering.
            node.num = nb - node.po;
        }
        this.rpo = new ArrayList<>(nodes);
        rpo.sort((a, b) -> Integer.compare(a.num, b.num));
    }

    /**
     * 1:1 port of {@code post_order}.  Visits the entry node's children
     * before the node itself; assigns {@code po} to each visited node.
     * Iterative implementation – Python uses recursion with
     * {@code sys.setrecursionlimit(5000)}; Java would otherwise hit the
     * default stack limit on big methods.
     */
    public List<Node> postOrder() {
        List<Node> result = new ArrayList<>();
        Set<Node> visited = new LinkedHashSet<>();
        if (entry == null) return result;
        // Iterative DFS with state machine: each stack frame is (node, iterator).
        Deque<Object[]> stack = new ArrayDeque<>();
        stack.push(new Object[]{entry, allSucs(entry).iterator()});
        visited.add(entry);
        int[] cnt = {1};
        while (!stack.isEmpty()) {
            Object[] frame = stack.peek();
            Node node = (Node) frame[0];
            @SuppressWarnings("unchecked")
            java.util.Iterator<Node> it = (java.util.Iterator<Node>) frame[1];
            boolean descended = false;
            while (it.hasNext()) {
                Node suc = it.next();
                if (!visited.contains(suc)) {
                    visited.add(suc);
                    stack.push(new Object[]{suc, allSucs(suc).iterator()});
                    descended = true;
                    break;
                }
            }
            if (!descended) {
                node.po = cnt[0];
                result.add(node);
                cnt[0]++;
                stack.pop();
            }
        }
        return result;
    }

    public Map<Node, Node> immediateDominators() {
        return domLt(this);
    }

    public int size() { return nodes.size(); }

    @Override public String toString() { return nodes.toString(); }

    @Override public java.util.Iterator<Node> iterator() { return nodes.iterator(); }

    // =====================================================================
    //  Top-level helpers (Python module functions)
    // =====================================================================

    /**
     * 1:1 port of {@code split_if_nodes}.
     *
     * <p>Splits any if-block with more than one IR into a leading
     * {@link StatementBlock} (the pre-condition statements) and a tail
     * {@link CondBlock} carrying just the conditional.  Edges are
     * re-routed so predecessors land at the pre-block and successors
     * at the cond-block.</p>
     */
    public static void splitIfNodes(Graph graph) {
        Map<Node, Node> node_map = new LinkedHashMap<>();
        for (Node n : graph.nodes) node_map.put(n, n);
        Set<Node> to_update = new LinkedHashSet<>();
        for (Node node : new ArrayList<>(graph.nodes)) {
            if (node.type.is_cond) {
                BasicBlock bn = (BasicBlock) node;
                List<IRForm> bins = bn.ins;
                if (bins.size() > 1) {
                    List<IRForm> pre_ins = new ArrayList<>(bins.subList(0, bins.size() - 1));
                    IRForm last_ins = bins.get(bins.size() - 1);
                    StatementBlock pre_node = new StatementBlock(node.name + "-pre", pre_ins);
                    List<IRForm> condIns = new ArrayList<>();
                    condIns.add(last_ins);
                    CondBlock cond_node = new CondBlock(node.name + "-cond", condIns);
                    node_map.put(node, pre_node);
                    node_map.put(pre_node, pre_node);
                    node_map.put(cond_node, cond_node);

                    pre_node.copyFrom(node);
                    cond_node.copyFrom(node);
                    for (Object var : bn.var_to_declare) {
                        pre_node.addVariableDeclaration(var);
                    }
                    pre_node.type.setStmt(true);
                    cond_node.true_ = ((CondBlock) node).true_;
                    cond_node.false_ = ((CondBlock) node).false_;

                    for (Node pred : graph.allPreds(node)) {
                        Node pred_node = node_map.get(pred);
                        if (!graph.sucs(pred).contains(node)) {
                            graph.addCatchEdge(pred_node, pre_node);
                            continue;
                        }
                        if (pred == node) {
                            pred_node = cond_node;
                        }
                        if (pred.type.is_cond) {
                            CondBlock pcb = (CondBlock) pred;
                            CondBlock pn = (CondBlock) pred_node;
                            if (pcb.true_ == node)  pn.true_  = pre_node;
                            if (pcb.false_ == node) pn.false_ = pre_node;
                        }
                        graph.addEdge(pred_node, pre_node);
                    }
                    for (Node suc : graph.sucs(node)) {
                        graph.addEdge(cond_node, node_map.getOrDefault(suc, suc));
                    }
                    for (Node suc : graph.catch_edges.getOrDefault(node, java.util.Collections.emptyList())) {
                        graph.addCatchEdge(pre_node, (BasicBlock) node_map.getOrDefault(suc, suc));
                    }
                    if (node == graph.entry) {
                        graph.entry = pre_node;
                    }
                    graph.addNode(pre_node);
                    graph.addNode(cond_node);
                    graph.addEdge(pre_node, cond_node);
                    pre_node.updateAttributeWith(node_map);
                    cond_node.updateAttributeWith(node_map);
                    graph.removeNode(node);
                }
            } else {
                to_update.add(node);
            }
        }
        for (Node node : to_update) node.updateAttributeWith(node_map);
    }

    /**
     * 1:1 port of {@code simplify}.  Iteratively merges trivial
     * statement chains and drops empty pass-through statement nodes
     * (gotos / unreachable nops).
     */
    public static void simplify(Graph graph) {
        boolean redo = true;
        while (redo) {
            redo = false;
            Map<Node, Node> node_map = new LinkedHashMap<>();
            Set<Node> to_update = new LinkedHashSet<>();
            for (Node node : new ArrayList<>(graph.nodes)) {
                if (node.type.is_stmt && graph.nodes.contains(node)) {
                    List<Node> sucs = graph.allSucs(node);
                    if (sucs.size() != 1) continue;
                    Node suc = sucs.get(0);
                    BasicBlock bn = (BasicBlock) node;
                    if (bn.ins.isEmpty()) {
                        boolean anySwitchPred = false;
                        for (Node pred : graph.allPreds(node)) {
                            if (pred.type.is_switch) { anySwitchPred = true; break; }
                        }
                        if (anySwitchPred) continue;
                        if (node == suc) continue;
                        node_map.put(node, suc);
                        for (Node pred : graph.allPreds(node)) {
                            pred.updateAttributeWith(node_map);
                            if (!graph.sucs(pred).contains(node)) {
                                graph.addCatchEdge(pred, suc);
                                continue;
                            }
                            graph.addEdge(pred, suc);
                        }
                        redo = true;
                        if (node == graph.entry) graph.entry = suc;
                        graph.removeNode(node);
                    } else if (suc.type.is_stmt
                            && graph.allPreds(suc).size() == 1
                            && !graph.catch_edges.containsKey(suc)
                            && !(node == suc || suc == graph.entry)) {
                        BasicBlock bsuc = (BasicBlock) suc;
                        bn.addIns(bsuc.ins);
                        for (Object var : bsuc.var_to_declare) {
                            bn.addVariableDeclaration(var);
                        }
                        List<Node> sucSucs = graph.sucs(suc);
                        Node new_suc = sucSucs.isEmpty() ? null : sucSucs.get(0);
                        if (new_suc != null) graph.addEdge(node, new_suc);
                        for (Node ex : graph.catch_edges.getOrDefault(suc, java.util.Collections.emptyList())) {
                            graph.addCatchEdge(node, ex);
                        }
                        redo = true;
                        graph.removeNode(suc);
                    }
                } else {
                    to_update.add(node);
                }
            }
            for (Node n : to_update) n.updateAttributeWith(node_map);
        }
    }

    /**
     * 1:1 port of {@code dom_lt}: Lengauer-Tarjan dominator algorithm.
     *
     * <p>The original Python uses recursive {@code _dfs} / {@code _compress}.
     * We keep the same recursion shape (Java tolerates moderate depth) –
     * if a method's CFG outgrows the JVM stack the caller can either
     * raise {@code -Xss} or move to an iterative variant.</p>
     */
    public static Map<Node, Node> domLt(Graph graph) {
        DomLtState s = new DomLtState();
        for (Node v : graph.nodes) s.semi.put(v, 0);
        // Step 1: DFS numbering.
        s.dfs(graph, graph.entry, 0);

        for (int i = s.n; i > 1; i--) {
            Node w = s.vertex.get(i);
            // Step 2.
            int y = 0;
            for (Node v : s.pred.getOrDefault(w, new LinkedHashSet<>())) {
                Node u = s.eval(v);
                int candidate = Math.min(s.semi.get(w), s.semi.get(u));
                s.semi.put(w, candidate);
                y = candidate;
            }
            s.bucket.computeIfAbsent(s.vertex.get(y), k -> new LinkedHashSet<>()).add(w);
            Node pw = s.parent.get(w);
            s.link(pw, w);
            // Step 3.
            Set<Node> bpw = s.bucket.computeIfAbsent(pw, k -> new LinkedHashSet<>());
            while (!bpw.isEmpty()) {
                java.util.Iterator<Node> it = bpw.iterator();
                Node v = it.next();
                it.remove();
                Node u = s.eval(v);
                s.dom.put(v, s.semi.get(u) < s.semi.get(v) ? u : pw);
            }
        }
        // Step 4.
        for (int i = 2; i <= s.n; i++) {
            Node w = s.vertex.get(i);
            Node dw = s.dom.get(w);
            if (dw != s.vertex.get(s.semi.get(w))) {
                s.dom.put(w, s.dom.get(dw));
            }
        }
        s.dom.put(graph.entry, null);
        return s.dom;
    }

    /** Mutable scratch state for {@link #domLt}. */
    private static final class DomLtState {
        final Map<Node, Node> parent   = new LinkedHashMap<>();
        final Map<Node, Node> ancestor = new LinkedHashMap<>();
        final Map<Integer, Node> vertex= new LinkedHashMap<>();
        final Map<Node, Node> label    = new LinkedHashMap<>();
        final Map<Node, Node> dom      = new LinkedHashMap<>();
        final Map<Node, Set<Node>> pred= new LinkedHashMap<>();
        final Map<Node, Set<Node>> bucket = new LinkedHashMap<>();
        final Map<Node, Integer> semi  = new LinkedHashMap<>();
        int n = 0;

        int dfs(Graph graph, Node v, int n) {
            n = n + 1;
            this.n = Math.max(this.n, n);
            semi.put(v, n);
            vertex.put(n, v);
            label.put(v, v);
            ancestor.put(v, null);
            for (Node w : graph.allSucs(v)) {
                if (semi.getOrDefault(w, 0) == 0) {
                    parent.put(w, v);
                    n = dfs(graph, w, n);
                }
                pred.computeIfAbsent(w, k -> new LinkedHashSet<>()).add(v);
            }
            return n;
        }

        void compress(Node v) {
            Node u = ancestor.get(v);
            if (u != null && ancestor.get(u) != null) {
                compress(u);
                if (semi.get(label.get(u)) < semi.get(label.get(v))) {
                    label.put(v, label.get(u));
                }
                ancestor.put(v, ancestor.get(u));
            }
        }

        Node eval(Node v) {
            if (ancestor.get(v) != null) {
                compress(v);
                return label.get(v);
            }
            return v;
        }

        void link(Node v, Node w) {
            ancestor.put(w, v);
        }
    }

    /**
     * 1:1 port of {@code bfs(start)}.  Yields blocks reachable from
     * {@code start} via {@code childs} + {@code exception_analysis.exceptions}.
     */
    public static List<BlockSource> bfs(BlockSource start) {
        List<BlockSource> out = new ArrayList<>();
        Deque<BlockSource> toVisit = new ArrayDeque<>();
        Set<BlockSource> visited = new LinkedHashSet<>();
        toVisit.add(start);
        visited.add(start);
        while (!toVisit.isEmpty()) {
            BlockSource node = toVisit.pollFirst();
            out.add(node);
            BlockSource.ExceptionAnalysis ea = node.exceptionAnalysis();
            if (ea != null) {
                for (BlockSource.ExceptionEntry entry : ea.exceptions()) {
                    if (!visited.contains(entry.target)) {
                        toVisit.addLast(entry.target);
                        visited.add(entry.target);
                    }
                }
            }
            for (BlockSource.ChildEdge edge : node.childs()) {
                if (!visited.contains(edge.child)) {
                    toVisit.addLast(edge.child);
                    visited.add(edge.child);
                }
            }
        }
        return out;
    }

    /** 1:1 port of {@code make_node}. */
    public static BasicBlock makeNode(Graph graph, BlockSource block,
                                      Map<BlockSource, BasicBlock> blockToNode,
                                      Map<Object, IRForm> vmap,
                                      GenInvokeRetName gen_ret) {
        BasicBlock node = blockToNode.get(block);
        if (node == null) {
            node = BlockBuilder.buildNodeFromBlock(block, vmap, gen_ret);
            blockToNode.put(block, node);
        }
        BlockSource.ExceptionAnalysis ea = block.exceptionAnalysis();
        if (ea != null) {
            for (BlockSource.ExceptionEntry entry : ea.exceptions()) {
                BasicBlock excNode = blockToNode.get(entry.target);
                if (excNode == null) {
                    excNode = BlockBuilder.buildNodeFromBlock(entry.target, vmap, gen_ret, entry.type);
                    excNode.in_catch = true;
                    blockToNode.put(entry.target, excNode);
                }
                node.setCatchType(entry.type);
                excNode.setCatchType(entry.type);
                graph.addCatchEdge(node, excNode);
            }
        }
        for (BlockSource.ChildEdge edge : block.childs()) {
            BasicBlock childNode = blockToNode.get(edge.child);
            if (childNode == null) {
                childNode = BlockBuilder.buildNodeFromBlock(edge.child, vmap, gen_ret);
                blockToNode.put(edge.child, childNode);
            }
            graph.addEdge(node, childNode);
            if (node.type.is_switch) {
                ((SwitchBlock) node).addCase(childNode);
            }
            if (node.type.is_cond) {
                CondBlock cb = (CondBlock) node;
                int if_target = (block.getEnd() / 2) - (block.lastLength() / 2) + cb.off_last_ins;
                int child_addr = edge.child.getStart() / 2;
                if (if_target == child_addr) {
                    cb.true_ = childNode;
                } else {
                    cb.false_ = childNode;
                }
            }
        }
        // Both-branch fallback: if the if-block's false branch is unset
        // because both edges point to the same node, mirror Python by
        // duplicating the true branch.
        if (node.type.is_cond) {
            CondBlock cb = (CondBlock) node;
            if (cb.false_ == null) cb.false_ = cb.true_;
        }
        return node;
    }

    /** 1:1 port of {@code construct(start_block, vmap, exceptions)}. */
    public static Graph construct(BlockSource startBlock,
                                  Map<Object, IRForm> vmap,
                                  Iterable<BlockSource.ExceptionAnalysis> exceptions) {
        List<BlockSource> bfsBlocks = bfs(startBlock);
        Graph graph = new Graph();
        GenInvokeRetName gen_ret = new GenInvokeRetName();
        Map<BlockSource, BasicBlock> blockToNode = new HashMap<>();

        // Python builds an exceptions_start_block list but never uses it
        // outside the iteration; we keep the structure for fidelity.
        List<BlockSource> exceptionsStartBlock = new ArrayList<>();
        if (exceptions != null) {
            for (BlockSource.ExceptionAnalysis ea : exceptions) {
                for (BlockSource.ExceptionEntry e : ea.exceptions()) {
                    exceptionsStartBlock.add(e.target);
                }
            }
        }

        for (BlockSource block : bfsBlocks) {
            BasicBlock node = makeNode(graph, block, blockToNode, vmap, gen_ret);
            graph.addNode(node);
        }

        graph.entry = blockToNode.get(startBlock);

        graph.computeRpo();
        graph.numberIns();

        for (Node node : graph.rpo) {
            List<Node> preds = new ArrayList<>();
            for (Node pred : graph.allPreds(node)) {
                if (pred.num < node.num) preds.add(pred);
            }
            if (!preds.isEmpty()) {
                boolean allInCatch = true;
                for (Node pred : preds) {
                    if (!pred.in_catch) { allInCatch = false; break; }
                }
                if (allInCatch) node.in_catch = true;
            }
        }

        List<Node> lexitNodes = new ArrayList<>();
        for (Node node : graph) {
            if (node.type.is_return) lexitNodes.add(node);
        }
        if (lexitNodes.size() > 1) {
            // Demoted from error to debug: multi-return methods (and
            // throw-on-default switch arms) trip this on virtually every
            // non-trivial real-world class, so an ERROR-level log floods
            // the corpus runs without signalling a real problem.  The
            // structuring fall-back (pick the last RPO node as exit) is
            // working as intended; mirror the symmetric "No exit node
            // found" case below at debug.
            logger.debug("Multiple exit nodes found !");
            graph.exit = graph.rpo.get(graph.rpo.size() - 1);
        } else if (lexitNodes.isEmpty()) {
            logger.debug("No exit node found !");
        } else {
            graph.exit = lexitNodes.get(0);
        }

        return graph;
    }
}
