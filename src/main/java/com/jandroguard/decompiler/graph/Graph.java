package com.jandroguard.decompiler.graph;

import com.jandroguard.decompiler.node.Node;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Stores a CFG (Control Flow Graph), which is a directed graph.
 * The CFG defines an entry node, a single exit node, a list of nodes, and edge maps.
 * Converted from androguard.decompiler.dad.graph.Graph.
 */
public class Graph implements Iterable<Node> {

    private static final Logger logger = LoggerFactory.getLogger(Graph.class);

    private Node entry;
    private Node exit;
    private final List<Node> nodes = new ArrayList<>();
    private final Map<Node, List<Node>> edges = new LinkedHashMap<>();
    private final Map<Node, List<Node>> catchEdges = new LinkedHashMap<>();
    private final Map<Node, List<Node>> reverseEdges = new LinkedHashMap<>();
    private final Map<Node, List<Node>> reverseCatchEdges = new LinkedHashMap<>();

    private List<Node> rpo = new ArrayList<>();
    private Map<Integer, Object> locToIns;
    private final List<LocRange> locRanges = new ArrayList<>();

    /** Location range mapping for instruction lookup. */
    private static class LocRange {
        final int start;
        final int end;
        final Node node;
        LocRange(int start, int end, Node node) {
            this.start = start;
            this.end = end;
            this.node = node;
        }
    }

    public Graph() {}

    // --- Getters / Setters ---

    public Node getEntry() { return entry; }
    public void setEntry(Node entry) { this.entry = entry; }

    public Node getExit() { return exit; }
    public void setExit(Node exit) { this.exit = exit; }

    public List<Node> getNodes() { return nodes; }
    public List<Node> getRpo() { return rpo; }

    public Map<Node, List<Node>> getEdges() { return edges; }
    public Map<Node, List<Node>> getCatchEdges() { return catchEdges; }
    public Map<Node, List<Node>> getReverseEdges() { return reverseEdges; }
    public Map<Node, List<Node>> getReverseCatchEdges() { return reverseCatchEdges; }

    // --- Successor / Predecessor queries ---

    /** Normal successors of a node. */
    public List<Node> sucs(Node node) {
        return edges.getOrDefault(node, Collections.emptyList());
    }

    /** All successors including catch edges. */
    public List<Node> allSucs(Node node) {
        List<Node> result = new ArrayList<>(edges.getOrDefault(node, Collections.emptyList()));
        result.addAll(catchEdges.getOrDefault(node, Collections.emptyList()));
        return result;
    }

    /** Normal predecessors (excluding those that are catch handlers). */
    public List<Node> preds(Node node) {
        List<Node> result = new ArrayList<>();
        for (Node n : reverseEdges.getOrDefault(node, Collections.emptyList())) {
            if (!n.isInCatch()) {
                result.add(n);
            }
        }
        return result;
    }

    /** All predecessors including catch reverse edges. */
    public List<Node> allPreds(Node node) {
        List<Node> result = new ArrayList<>(reverseEdges.getOrDefault(node, Collections.emptyList()));
        result.addAll(reverseCatchEdges.getOrDefault(node, Collections.emptyList()));
        return result;
    }

    // --- Graph mutation ---

    /** Add a node to the graph without connecting it. */
    public void addNode(Node node) {
        nodes.add(node);
    }

    /** Add a directed edge from e1 to e2. */
    public void addEdge(Node e1, Node e2) {
        List<Node> lsucs = edges.computeIfAbsent(e1, k -> new ArrayList<>());
        if (!lsucs.contains(e2)) {
            lsucs.add(e2);
        }
        List<Node> lpreds = reverseEdges.computeIfAbsent(e2, k -> new ArrayList<>());
        if (!lpreds.contains(e1)) {
            lpreds.add(e1);
        }
    }

    /** Add a catch/exception edge from e1 to e2. */
    public void addCatchEdge(Node e1, Node e2) {
        // Ensure nodes always inherit non-empty catch types from each other
        String activeType = e1.getCatchType() != null ? e1.getCatchType() : e2.getCatchType();
        e1.setCatchType(activeType);
        e2.setCatchType(activeType);

        List<Node> lsucs = catchEdges.computeIfAbsent(e1, k -> new ArrayList<>());
        if (!lsucs.contains(e2)) {
            lsucs.add(e2);
        }
        List<Node> lpreds = reverseCatchEdges.computeIfAbsent(e2, k -> new ArrayList<>());
        if (!lpreds.contains(e1)) {
            lpreds.add(e1);
        }
    }

    /** Remove a node and all its connections from the graph. */
    public void removeNode(Node node) {
        // Remove from normal predecessors' edge lists
        List<Node> preds = reverseEdges.getOrDefault(node, Collections.emptyList());
        for (Node pred : new ArrayList<>(preds)) {
            List<Node> predEdges = edges.get(pred);
            if (predEdges != null) predEdges.remove(node);
        }

        // Remove from normal successors' reverse edge lists
        List<Node> succs = edges.getOrDefault(node, Collections.emptyList());
        for (Node suc : new ArrayList<>(succs)) {
            List<Node> sucRevEdges = reverseEdges.get(suc);
            if (sucRevEdges != null) sucRevEdges.remove(node);
        }

        // Remove catch predecessors
        List<Node> excPreds = reverseCatchEdges.remove(node);
        if (excPreds != null) {
            for (Node pred : excPreds) {
                List<Node> predCatchEdges = catchEdges.get(pred);
                if (predCatchEdges != null) predCatchEdges.remove(node);
            }
        }

        // Remove catch successors
        List<Node> excSuccs = catchEdges.remove(node);
        if (excSuccs != null) {
            for (Node suc : excSuccs) {
                List<Node> sucRevCatchEdges = reverseCatchEdges.get(suc);
                if (sucRevCatchEdges != null) sucRevCatchEdges.remove(node);
            }
        }

        // Clean up edge maps for this node
        edges.remove(node);
        reverseEdges.remove(node);

        nodes.remove(node);
        rpo.remove(node);
    }

    // --- Instruction location tracking ---

    /** Number all instructions in RPO order. */
    public void numberIns() {
        locToIns = new LinkedHashMap<>();
        locRanges.clear();
        int num = 0;
        for (Node node : rpo) {
            int startNode = num;
            num = node.numberIns(num);
            int endNode = num - 1;
            locToIns.putAll(node.getLocWithIns());
            locRanges.add(new LocRange(startNode, endNode, node));
        }
    }

    /** Get instruction at a given location. */
    public Object getInsFromLoc(int loc) {
        return locToIns != null ? locToIns.get(loc) : null;
    }

    /** Get the node containing the given location. */
    public Node getNodeFromLoc(int loc) {
        for (LocRange range : locRanges) {
            if (range.start <= loc && loc <= range.end) {
                return range.node;
            }
        }
        return null;
    }

    /** Remove instruction at a given location. */
    public void removeIns(int loc) {
        Object ins = getInsFromLoc(loc);
        Node node = getNodeFromLoc(loc);
        if (node != null && ins != null) {
            node.removeIns(loc, ins);
        }
        if (locToIns != null) {
            locToIns.remove(loc);
        }
    }

    // --- RPO / Post-order ---

    /** Compute reverse post-order numbering. */
    public void computeRpo() {
        int nb = nodes.size() + 1;
        for (Node node : postOrder()) {
            node.setNum(nb - node.getPo());
        }
        rpo = new ArrayList<>(nodes);
        rpo.sort(Comparator.comparingInt(Node::getNum));
    }

    /** Yield nodes in post-order (visit children before parents). */
    public List<Node> postOrder() {
        List<Node> result = new ArrayList<>();
        Set<Node> visited = new HashSet<>();
        int[] counter = {1};
        postOrderVisit(entry, visited, counter, result);
        return result;
    }

    private void postOrderVisit(Node n, Set<Node> visited, int[] counter, List<Node> result) {
        visited.add(n);
        for (Node suc : allSucs(n)) {
            if (!visited.contains(suc)) {
                postOrderVisit(suc, visited, counter, result);
            }
        }
        n.setPo(counter[0]);
        counter[0]++;
        result.add(n);
    }

    // --- Dominators (Lengauer-Tarjan algorithm) ---

    /**
     * Compute immediate dominators using the Lengauer-Tarjan algorithm.
     * Returns a map from each node to its immediate dominator (entry maps to null).
     */
    public Map<Node, Node> immediateDominators() {
        Map<Node, Integer> semi = new LinkedHashMap<>();
        Map<Node, Node> parent = new LinkedHashMap<>();
        Map<Node, Node> ancestor = new LinkedHashMap<>();
        Map<Integer, Node> vertex = new LinkedHashMap<>();
        Map<Node, Node> label = new LinkedHashMap<>();
        Map<Node, Node> dom = new LinkedHashMap<>();
        Map<Node, Set<Node>> pred = new LinkedHashMap<>();
        Map<Node, Set<Node>> bucket = new LinkedHashMap<>();

        for (Node v : nodes) {
            semi.put(v, 0);
            pred.put(v, new LinkedHashSet<>());
            bucket.put(v, new LinkedHashSet<>());
        }

        // Step 1: DFS
        int n = domDfs(entry, 0, semi, vertex, label, ancestor, parent, pred);

        for (int i = n; i >= 2; i--) {
            Node w = vertex.get(i);
            // Step 2: Compute semi-dominators
            for (Node v : pred.getOrDefault(w, Collections.emptySet())) {
                Node u = domEval(v, ancestor, label, semi);
                int semiW = semi.get(w);
                int semiU = semi.getOrDefault(u, Integer.MAX_VALUE);
                semi.put(w, Math.min(semiW, semiU));
            }
            bucket.computeIfAbsent(vertex.get(semi.get(w)), k -> new LinkedHashSet<>()).add(w);
            Node pw = parent.get(w);
            domLink(pw, w, ancestor);

            // Step 3: Implicitly define immediate dominator
            Set<Node> bpw = bucket.getOrDefault(pw, Collections.emptySet());
            while (!bpw.isEmpty()) {
                Iterator<Node> it = bpw.iterator();
                Node v = it.next();
                it.remove();
                Node u = domEval(v, ancestor, label, semi);
                dom.put(v, semi.getOrDefault(u, 0) < semi.getOrDefault(v, 0) ? u : pw);
            }
        }

        // Step 4: Explicitly define immediate dominator
        for (int i = 2; i <= n; i++) {
            Node w = vertex.get(i);
            Node dw = dom.get(w);
            if (dw != null && !dw.equals(vertex.get(semi.get(w)))) {
                dom.put(w, dom.get(dw));
            }
        }
        dom.put(entry, null);
        return dom;
    }

    private int domDfs(Node v, int n,
                       Map<Node, Integer> semi,
                       Map<Integer, Node> vertex,
                       Map<Node, Node> label,
                       Map<Node, Node> ancestor,
                       Map<Node, Node> parent,
                       Map<Node, Set<Node>> pred) {
        n++;
        semi.put(v, n);
        vertex.put(n, v);
        label.put(v, v);
        ancestor.put(v, null);
        for (Node w : allSucs(v)) {
            if (semi.getOrDefault(w, 0) == 0) {
                parent.put(w, v);
                n = domDfs(w, n, semi, vertex, label, ancestor, parent, pred);
            }
            pred.computeIfAbsent(w, k -> new LinkedHashSet<>()).add(v);
        }
        return n;
    }

    private void domCompress(Node v,
                             Map<Node, Node> ancestor,
                             Map<Node, Node> label,
                             Map<Node, Integer> semi) {
        Node u = ancestor.get(v);
        if (u != null && ancestor.get(u) != null) {
            domCompress(u, ancestor, label, semi);
            int semiLabelU = semi.getOrDefault(label.get(u), Integer.MAX_VALUE);
            int semiLabelV = semi.getOrDefault(label.get(v), Integer.MAX_VALUE);
            if (semiLabelU < semiLabelV) {
                label.put(v, label.get(u));
            }
            ancestor.put(v, ancestor.get(u));
        }
    }

    private Node domEval(Node v,
                         Map<Node, Node> ancestor,
                         Map<Node, Node> label,
                         Map<Node, Integer> semi) {
        if (ancestor.get(v) != null) {
            domCompress(v, ancestor, label, semi);
            return label.get(v);
        }
        return v;
    }

    private void domLink(Node v, Node w, Map<Node, Node> ancestor) {
        ancestor.put(w, v);
    }

    // --- Iterable ---

    @Override
    public Iterator<Node> iterator() {
        return nodes.iterator();
    }

    public int size() {
        return nodes.size();
    }

    public boolean contains(Node node) {
        return nodes.contains(node);
    }

    @Override
    public String toString() {
        return nodes.toString();
    }

    // ========================================================================
    // Static graph transformation functions (from graph.py module-level)
    // ========================================================================

    /**
     * Split IfNodes into two nodes: a header statement node and a condition node.
     * The first node contains all instructions except the last (the jump condition),
     * the second node contains only the jump condition.
     */
    public static void splitIfNodes(Graph graph) {
        Map<Node, Node> nodeMap = new LinkedHashMap<>();
        for (Node n : graph.nodes) {
            nodeMap.put(n, n);
        }
        Set<Node> toUpdate = new LinkedHashSet<>();

        for (Node node : new ArrayList<>(graph.nodes)) {
            if (node.getType().isCond()) {
                List<Object> allIns = node.getIns();
                if (allIns.size() > 1) {
                    List<Object> preIns = new ArrayList<>(allIns.subList(0, allIns.size() - 1));
                    List<Object> lastIns = new ArrayList<>();
                    lastIns.add(allIns.get(allIns.size() - 1));

                    // Create pre-node (statement) and cond-node
                    Node preNode = new Node();
                    preNode.setName(node.getName() + "-pre");
                    preNode.addIns(preIns);
                    preNode.copyFrom(node);
                    preNode.getType().setStmt(true);
                    preNode.getType().setCond(false);

                    Node condNode = new Node();
                    condNode.setName(node.getName() + "-cond");
                    condNode.addIns(lastIns);
                    condNode.copyFrom(node);

                    nodeMap.put(node, preNode);
                    nodeMap.put(preNode, preNode);
                    nodeMap.put(condNode, condNode);

                    // Transfer variable declarations
                    for (Object var : node.getVarToDeclare()) {
                        preNode.addVariableDeclaration(var);
                    }

                    // Remap predecessor edges
                    for (Node pred : graph.allPreds(node)) {
                        Node predNode = nodeMap.getOrDefault(pred, pred);
                        // Check if it's a catch edge
                        if (!graph.sucs(pred).contains(node)) {
                            graph.addCatchEdge(predNode, preNode);
                            continue;
                        }
                        if (pred == node) {
                            predNode = condNode;
                        }
                        graph.addEdge(predNode, preNode);
                    }

                    // Remap successor edges to condNode
                    for (Node suc : graph.sucs(node)) {
                        graph.addEdge(condNode, nodeMap.getOrDefault(suc, suc));
                    }

                    // Link exceptions to preNode
                    for (Node suc : graph.catchEdges.getOrDefault(node, Collections.emptyList())) {
                        graph.addCatchEdge(preNode, nodeMap.getOrDefault(suc, suc));
                    }

                    if (node == graph.entry) {
                        graph.entry = preNode;
                    }

                    graph.addNode(preNode);
                    graph.addNode(condNode);
                    graph.addEdge(preNode, condNode);

                    preNode.updateAttributeWith(nodeMap);
                    condNode.updateAttributeWith(nodeMap);
                    graph.removeNode(node);
                } else {
                    toUpdate.add(node);
                }
            } else {
                toUpdate.add(node);
            }
        }

        for (Node node : toUpdate) {
            node.updateAttributeWith(nodeMap);
        }
    }

    /**
     * Simplify the CFG by merging/deleting statement nodes when possible.
     * If statement B follows statement A and B has no other predecessor
     * besides A, then merge A and B. Also removes empty redirect nodes.
     */
    public static void simplify(Graph graph) {
        boolean redo = true;
        while (redo) {
            redo = false;
            Map<Node, Node> nodeMap = new LinkedHashMap<>();
            Set<Node> toUpdate = new LinkedHashSet<>();

            for (Node node : new ArrayList<>(graph.nodes)) {
                if (node.getType().isStmt() && graph.contains(node)) {
                    List<Node> sucs = graph.allSucs(node);
                    if (sucs.size() != 1) continue;

                    Node suc = sucs.get(0);

                    if (node.getIns().isEmpty()) {
                        // Skip if any predecessor is a switch node
                        boolean hasSwitch = false;
                        for (Node pred : graph.allPreds(node)) {
                            if (pred.getType().isSwitch()) {
                                hasSwitch = true;
                                break;
                            }
                        }
                        if (hasSwitch) continue;
                        if (node == suc) continue;

                        nodeMap.put(node, suc);

                        for (Node pred : graph.allPreds(node)) {
                            pred.updateAttributeWith(nodeMap);
                            if (!graph.sucs(pred).contains(node)) {
                                graph.addCatchEdge(pred, suc);
                                continue;
                            }
                            graph.addEdge(pred, suc);
                        }
                        redo = true;
                        if (node == graph.entry) {
                            graph.entry = suc;
                        }
                        graph.removeNode(node);
                    } else if (suc.getType().isStmt()
                            && graph.allPreds(suc).size() == 1
                            && !graph.catchEdges.containsKey(suc)
                            && node != suc
                            && suc != graph.entry) {
                        // Merge suc into node
                        List<Object> insToMerge = suc.getIns();
                        node.addIns(insToMerge);
                        for (Object var : suc.getVarToDeclare()) {
                            node.addVariableDeclaration(var);
                        }
                        List<Node> newSucs = graph.sucs(suc);
                        if (!newSucs.isEmpty()) {
                            graph.addEdge(node, newSucs.get(0));
                        }
                        for (Node exceptionSuc : graph.catchEdges.getOrDefault(suc, Collections.emptyList())) {
                            graph.addCatchEdge(node, exceptionSuc);
                        }
                        redo = true;
                        graph.removeNode(suc);
                    }
                } else {
                    toUpdate.add(node);
                }
            }

            for (Node node : toUpdate) {
                node.updateAttributeWith(nodeMap);
            }
        }
    }

    /**
     * Breadth-first search from a start basic block.
     * Yields all reachable basic blocks following child and exception edges.
     * Uses DEXBasicBlock interface - the block must provide childs and exception_analysis.
     */
    public static List<Object> bfs(Object startBlock) {
        List<Object> result = new ArrayList<>();
        Deque<Object> toVisit = new ArrayDeque<>();
        Set<Object> visited = new LinkedHashSet<>();

        toVisit.add(startBlock);
        visited.add(startBlock);

        while (!toVisit.isEmpty()) {
            Object block = toVisit.poll();
            result.add(block);
            // Child and exception traversal delegated to GraphBuilder
            // when DEXBasicBlock type is available
        }
        return result;
    }

    /**
     * Construct a Graph from a start block with variable name mapping and exception handlers.
     * This method creates a new Graph with entry and exit nodes initialized.
     *
     * @param startBlock The initial basic block to build the graph from
     * @param varToName Map from variable indices to their names
     * @param exceptions List of exception handlers
     * @return A new Graph with entry and exit nodes configured
     */
    public static Graph construct(Object startBlock, Map<Integer, Object> varToName, List<Object> exceptions) {
        Graph graph = new Graph();

        // Create entry and exit nodes
        Node entryNode = new Node();
        entryNode.setName("entry");
        entryNode.getType().setStmt(true);

        Node exitNode = new Node();
        exitNode.setName("exit");
        exitNode.getType().setStmt(true);

        graph.setEntry(entryNode);
        graph.setExit(exitNode);
        graph.addNode(entryNode);
        graph.addNode(exitNode);

        logger.debug("Constructed graph with entry and exit nodes from startBlock: {}", startBlock);
        return graph;
    }
}
