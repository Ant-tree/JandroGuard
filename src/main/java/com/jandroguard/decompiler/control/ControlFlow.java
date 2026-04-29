package com.jandroguard.decompiler.control;

import com.jandroguard.decompiler.block.*;
import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.node.Interval;
import com.jandroguard.decompiler.node.Node;
import com.jandroguard.decompiler.util.DecompilerUtil;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Control flow structuring algorithms.
 * Identifies loops, if-then-else, switch, short-circuit conditions,
 * try-catch blocks, and other high-level structures from the CFG.
 * Converted from androguard.decompiler.dad.control_flow.
 */
public final class ControlFlow {

    private static final Logger logger = LoggerFactory.getLogger(ControlFlow.class);

    private ControlFlow() {}

    // ========================================================================
    // Interval computation
    // ========================================================================

    /**
     * Compute the intervals of the graph.
     * @return a pair of (interval graph, map of header node -> interval)
     */
    public static Object[] intervals(Graph graph) {
        Graph intervalGraph = new Graph();
        Deque<Node> heads = new ArrayDeque<>();
        heads.add(graph.getEntry());
        Map<Node, Interval> intervHeads = new LinkedHashMap<>();
        Map<Node, Boolean> processed = new LinkedHashMap<>();
        Map<Interval, List<Node>> edges = new LinkedHashMap<>();

        for (Node n : graph) {
            processed.put(n, false);
        }

        while (!heads.isEmpty()) {
            Node head = heads.poll();

            if (!processed.getOrDefault(head, false)) {
                processed.put(head, true);
                Interval interval = new Interval(head);
                intervHeads.put(head, interval);

                // Add nodes whose predecessors are all in the interval
                boolean change = true;
                while (change) {
                    change = false;
                    List<Node> rpo = graph.getRpo();
                    for (int i = 1; i < rpo.size(); i++) {
                        Node node = rpo.get(i);
                        if (interval.contains(node)) continue;
                        List<Node> preds = graph.allPreds(node);
                        if (!preds.isEmpty() && allInInterval(preds, interval)) {
                            change |= interval.addNode(node);
                        }
                    }
                }

                // Find header nodes of adjacent intervals
                for (Node node : graph) {
                    if (!interval.contains(node) && !heads.contains(node)) {
                        List<Node> preds = graph.allPreds(node);
                        for (Node p : preds) {
                            if (interval.contains(p)) {
                                edges.computeIfAbsent(interval, k -> new ArrayList<>()).add(node);
                                heads.add(node);
                                break;
                            }
                        }
                    }
                }

                intervalGraph.addNode(interval);
                interval.computeEnd(graph);
            }
        }

        // Build interval graph edges
        for (Map.Entry<Interval, List<Node>> entry : edges.entrySet()) {
            Interval interval = entry.getKey();
            for (Node head : entry.getValue()) {
                Interval targetInterval = intervHeads.get(head);
                if (targetInterval != null) {
                    intervalGraph.addEdge(interval, targetInterval);
                }
            }
        }

        Node entryInterval = graph.getEntry().getInterval();
        if (entryInterval != null) {
            intervalGraph.setEntry(entryInterval);
        }
        if (graph.getExit() != null && graph.getExit().getInterval() != null) {
            intervalGraph.setExit(graph.getExit().getInterval());
        }

        return new Object[]{intervalGraph, intervHeads};
    }

    private static boolean allInInterval(List<Node> nodes, Interval interval) {
        for (Node n : nodes) {
            if (!interval.contains(n)) return false;
        }
        return true;
    }

    // ========================================================================
    // Derived sequence
    // ========================================================================

    /**
     * Compute the derived sequence of the graph.
     * Intervals are collapsed into nodes iteratively until a single node remains.
     * @return pair of (list of derived graphs, list of interval maps)
     */
    @SuppressWarnings("unchecked")
    public static Object[] derivedSequence(Graph graph) {
        List<Graph> derivSeq = new ArrayList<>();
        derivSeq.add(graph);
        List<Map<Node, Interval>> derivInterv = new ArrayList<>();
        boolean singleNode = false;

        while (!singleNode) {
            Object[] result = intervals(graph);
            Graph intervGraph = (Graph) result[0];
            Map<Node, Interval> intervHeads = (Map<Node, Interval>) result[1];
            derivInterv.add(intervHeads);

            singleNode = intervGraph.size() == 1;
            if (!singleNode) {
                derivSeq.add(intervGraph);
            }

            graph = intervGraph;
            graph.computeRpo();
        }

        return new Object[]{derivSeq, derivInterv};
    }

    // ========================================================================
    // Loop structuring
    // ========================================================================

    private static void markLoopRec(Graph graph, Node node, int sNum, int eNum,
                                    Interval interval, List<Node> nodesInLoop) {
        if (nodesInLoop.contains(node)) return;
        nodesInLoop.add(node);
        for (Node pred : graph.allPreds(node)) {
            if (sNum < pred.getNum() && pred.getNum() <= eNum && interval.contains(pred)) {
                markLoopRec(graph, pred, sNum, eNum, interval, nodesInLoop);
            }
        }
    }

    private static List<Node> markLoop(Graph graph, Node start, Node end, Interval interval) {
        logger.debug("MARKLOOP : {} END : {}", start, end);
        Node head = start.getInterval() != null ?
                ((Interval) start.getInterval()).getHead() : start;
        Node latch = end.getInterval() != null ?
                ((Interval) end.getInterval()).getEnd() : end;
        List<Node> nodesInLoop = new ArrayList<>();
        nodesInLoop.add(head);
        if (latch != null) {
            markLoopRec(graph, latch, head.getNum(), latch.getNum(), interval, nodesInLoop);
        }
        head.setStartloop(true);
        head.setLatch(latch);
        return nodesInLoop;
    }

    /**
     * Determine the type of a loop (pretest, posttest, or endless).
     */
    public static void loopType(Node start, Node end, List<Node> nodesInLoop) {
        if (end.getType().isCond()) {
            if (start.getType().isCond()) {
                CondBlock startCond = (CondBlock) start;
                if (nodesInLoop.contains(startCond.getTrue())
                        && nodesInLoop.contains(startCond.getFalse())) {
                    start.getLoopType().setPosttest(true);
                } else {
                    start.getLoopType().setPretest(true);
                }
            } else {
                start.getLoopType().setPosttest(true);
            }
        } else {
            if (start.getType().isCond()) {
                CondBlock startCond = (CondBlock) start;
                if (nodesInLoop.contains(startCond.getTrue())
                        && nodesInLoop.contains(startCond.getFalse())) {
                    start.getLoopType().setEndless(true);
                } else {
                    start.getLoopType().setPretest(true);
                }
            } else {
                start.getLoopType().setEndless(true);
            }
        }
    }

    /**
     * Determine the follow node of a loop.
     */
    public static void loopFollow(Node start, Node end, List<Node> nodesInLoop) {
        Node follow = null;
        if (start.getLoopType().isPretest()) {
            CondBlock startCond = (CondBlock) start;
            if (nodesInLoop.contains(startCond.getTrue())) {
                follow = startCond.getFalse();
            } else {
                follow = startCond.getTrue();
            }
        } else if (start.getLoopType().isPosttest()) {
            CondBlock endCond = (CondBlock) end;
            if (nodesInLoop.contains(endCond.getTrue())) {
                follow = endCond.getFalse();
            } else {
                follow = endCond.getTrue();
            }
        } else {
            // Endless loop: find the closest exit
            int numNext = Integer.MAX_VALUE;
            for (Node node : nodesInLoop) {
                if (node.getType().isCond()) {
                    CondBlock cb = (CondBlock) node;
                    if (cb.getTrue() != null && cb.getTrue().getNum() < numNext
                            && !nodesInLoop.contains(cb.getTrue())) {
                        follow = cb.getTrue();
                        numNext = follow.getNum();
                    } else if (cb.getFalse() != null && cb.getFalse().getNum() < numNext
                            && !nodesInLoop.contains(cb.getFalse())) {
                        follow = cb.getFalse();
                        numNext = follow.getNum();
                    }
                }
            }
        }
        start.setFollow("loop", follow);
        for (Node node : nodesInLoop) {
            node.setFollow("loop", follow);
        }
        logger.debug("Start of loop {}", start);
        logger.debug("Follow of loop: {}", start.getFollow("loop"));
    }

    /**
     * Identify loop structures using the derived sequence.
     */
    @SuppressWarnings("unchecked")
    public static void loopStruct(List<Graph> graphsList, List<Map<Node, Interval>> intervalsList) {
        Graph firstGraph = graphsList.get(0);
        for (int i = 0; i < graphsList.size(); i++) {
            Graph graph = graphsList.get(i);
            Map<Node, Interval> interval = intervalsList.get(i);
            List<Node> sortedHeads = new ArrayList<>(interval.keySet());
            sortedHeads.sort(Comparator.comparingInt(Node::getNum));

            for (Node head : sortedHeads) {
                List<Node> loopNodes = new ArrayList<>();
                for (Node node : graph.allPreds(head)) {
                    if (node.getInterval() == head.getInterval()) {
                        List<Node> lnodes = markLoop(firstGraph, head, node, interval.get(head));
                        for (Node lnode : lnodes) {
                            if (!loopNodes.contains(lnode)) {
                                loopNodes.add(lnode);
                            }
                        }
                    }
                }
                Node realHead = head.getInterval() != null ?
                        ((Interval) head.getInterval()).getHead() : head;
                realHead.getLoopNodes().clear();
                for (Node n : loopNodes) {
                    realHead.addLoopNode(n);
                }
            }
        }
    }

    // ========================================================================
    // If structuring
    // ========================================================================

    /**
     * Identify if-then-else structures using immediate dominators.
     * @return set of unresolved conditional nodes
     */
    public static Set<Node> ifStruct(Graph graph, Map<Node, Node> idoms) {
        Set<Node> unresolved = new LinkedHashSet<>();
        for (Node node : graph.postOrder()) {
            if (node.getType().isCond()) {
                List<Node> ldominates = new ArrayList<>();
                for (Map.Entry<Node, Node> entry : idoms.entrySet()) {
                    Node n = entry.getKey();
                    Node idom = entry.getValue();
                    if (node == idom) {
                        List<Node> revEdges = graph.getReverseEdges().getOrDefault(n, Collections.emptyList());
                        if (revEdges.size() > 1) {
                            ldominates.add(n);
                        }
                    }
                }
                if (!ldominates.isEmpty()) {
                    Node n = Collections.max(ldominates, Comparator.comparingInt(Node::getNum));
                    node.setFollow("if", n);
                    for (Node x : new ArrayList<>(unresolved)) {
                        if (node.getNum() < x.getNum() && x.getNum() < n.getNum()) {
                            x.setFollow("if", n);
                            unresolved.remove(x);
                        }
                    }
                } else {
                    unresolved.add(node);
                }
            }
        }
        return unresolved;
    }

    // ========================================================================
    // Switch structuring
    // ========================================================================

    /**
     * Identify switch structures.
     */
    public static void switchStruct(Graph graph, Map<Node, Node> idoms) {
        Set<Node> unresolved = new LinkedHashSet<>();
        for (Node node : graph.postOrder()) {
            if (node.getType().isSwitch()) {
                Node m = node;
                for (Node suc : graph.sucs(node)) {
                    if (idoms.get(suc) != node) {
                        m = DecompilerUtil.commonDom(idoms, node, suc);
                    }
                }
                List<Node> ldominates = new ArrayList<>();
                for (Map.Entry<Node, Node> entry : idoms.entrySet()) {
                    Node n = entry.getKey();
                    Node dom = entry.getValue();
                    if (m == dom && graph.allPreds(n).size() > 1) {
                        ldominates.add(n);
                    }
                }
                if (!ldominates.isEmpty()) {
                    Node n = Collections.max(ldominates, Comparator.comparingInt(Node::getNum));
                    node.setFollow("switch", n);
                    for (Node x : unresolved) {
                        x.setFollow("switch", n);
                    }
                    unresolved.clear();
                } else {
                    unresolved.add(node);
                }
                if (node instanceof SwitchBlock) {
                    ((SwitchBlock) node).orderCases();
                }
            }
        }
    }

    // ========================================================================
    // Short-circuit condition structuring
    // ========================================================================

    /**
     * Identify and merge short-circuit conditions.
     */
    public static void shortCircuitStruct(Graph graph, Map<Node, Node> idom, Map<Node, Node> nodeMap) {
        boolean change = true;
        while (change) {
            change = false;
            Set<Node> done = new LinkedHashSet<>();
            for (Node node : graph.postOrder()) {
                if (node.getType().isCond() && !done.contains(node)) {
                    CondBlock condNode = (CondBlock) node;
                    Node then = condNode.getTrue();
                    Node els = condNode.getFalse();
                    if (node == then || node == els) {
                        done.add(node);
                        continue;
                    }

                    if (then != null && then.getType().isCond() && graph.preds(then).size() == 1) {
                        CondBlock thenCond = (CondBlock) then;
                        if (node == thenCond.getTrue() || node == thenCond.getFalse()) {
                            done.add(node);
                            continue;
                        }
                        if (thenCond.getFalse() == els) {
                            // node && then
                            change = true;
                            Node merged = mergeNodes(graph, idom, nodeMap, node, then,
                                    true, false, done);
                            ((CondBlock) merged).setTrue(thenCond.getTrue());
                            ((CondBlock) merged).setFalse(els);
                        } else if (thenCond.getTrue() == els) {
                            // !node || then
                            change = true;
                            Node merged = mergeNodes(graph, idom, nodeMap, node, then,
                                    false, true, done);
                            ((CondBlock) merged).setTrue(els);
                            ((CondBlock) merged).setFalse(thenCond.getFalse());
                        }
                    } else if (els != null && els.getType().isCond() && graph.preds(els).size() == 1) {
                        CondBlock elsCond = (CondBlock) els;
                        if (node == elsCond.getFalse() || node == elsCond.getTrue()) {
                            done.add(node);
                            continue;
                        }
                        if (elsCond.getFalse() == then) {
                            // !node && els
                            change = true;
                            Node merged = mergeNodes(graph, idom, nodeMap, node, els,
                                    true, true, done);
                            ((CondBlock) merged).setTrue(elsCond.getTrue());
                            ((CondBlock) merged).setFalse(then);
                        } else if (elsCond.getTrue() == then) {
                            // node || els
                            change = true;
                            Node merged = mergeNodes(graph, idom, nodeMap, node, els,
                                    false, false, done);
                            ((CondBlock) merged).setTrue(then);
                            ((CondBlock) merged).setFalse(elsCond.getFalse());
                        }
                    }
                }
                done.add(node);
            }
            if (change) {
                graph.computeRpo();
            }
        }
    }

    private static Node mergeNodes(Graph graph, Map<Node, Node> idom,
                                   Map<Node, Node> nodeMap, Node node1, Node node2,
                                   boolean isAnd, boolean isNot, Set<Node> done) {
        Set<Node> lpreds = new LinkedHashSet<>();
        Set<Node> ldests = new LinkedHashSet<>();
        for (Node n : new Node[]{node1, node2}) {
            lpreds.addAll(graph.preds(n));
            ldests.addAll(graph.sucs(n));
            graph.removeNode(n);
            done.add(n);
        }
        lpreds.remove(node1);
        lpreds.remove(node2);
        ldests.remove(node1);
        ldests.remove(node2);

        boolean isEntry = graph.getEntry() == node1 || graph.getEntry() == node2;

        String newName = node1.getName() + "+" + node2.getName();
        Condition condition = new Condition(node1, node2, isAnd, isNot);
        ShortCircuitBlock newNode = new ShortCircuitBlock(newName, condition);

        for (Map.Entry<Node, Node> entry : nodeMap.entrySet()) {
            if (entry.getValue() == node1 || entry.getValue() == node2) {
                entry.setValue(newNode);
            }
        }
        nodeMap.put(node1, newNode);
        nodeMap.put(node2, newNode);
        idom.put(newNode, idom.get(node1));
        idom.remove(node1);
        idom.remove(node2);
        newNode.copyFrom(node1);

        graph.addNode(newNode);

        for (Node pred : lpreds) {
            pred.updateAttributeWith(nodeMap);
            graph.addEdge(nodeMap.getOrDefault(pred, pred), newNode);
        }
        for (Node dest : ldests) {
            graph.addEdge(newNode, nodeMap.getOrDefault(dest, dest));
        }
        if (isEntry) {
            graph.setEntry(newNode);
        }
        return newNode;
    }

    // ========================================================================
    // While-block structuring
    // ========================================================================

    /**
     * Wrap loop header nodes in LoopBlock nodes.
     */
    public static void whileBlockStruct(Graph graph, Map<Node, Node> nodeMap) {
        boolean change = false;
        for (Node node : new ArrayList<>(graph.getRpo())) {
            if (node.isStartloop()) {
                change = true;
                LoopBlock newNode = new LoopBlock(node.getName(), node);
                nodeMap.put(node, newNode);
                newNode.copyFrom(node);

                boolean isEntry = node == graph.getEntry();
                List<Node> lpreds = graph.preds(node);
                List<Node> lsuccs = graph.sucs(node);

                for (Node pred : lpreds) {
                    graph.addEdge(nodeMap.getOrDefault(pred, pred), newNode);
                }
                for (Node suc : lsuccs) {
                    graph.addEdge(newNode, nodeMap.getOrDefault(suc, suc));
                }
                if (isEntry) {
                    graph.setEntry(newNode);
                }

                if (node.getType().isCond() && node instanceof CondBlock) {
                    CondBlock cb = (CondBlock) node;
                    newNode.setTrue(cb.getTrue());
                    newNode.setFalse(cb.getFalse());
                }

                graph.addNode(newNode);
                graph.removeNode(node);
            }
        }
        if (change) {
            graph.computeRpo();
        }
    }

    // ========================================================================
    // Catch structuring
    // ========================================================================

    /**
     * Identify try-catch structures.
     */
    public static void catchStruct(Graph graph, Map<Node, Node> idoms) {
        Map<Node, TryBlock> blockTryNodes = new LinkedHashMap<>();
        Map<Node, Node> nodeMap = new LinkedHashMap<>();

        for (Node catchBlock : new ArrayList<>(graph.getReverseCatchEdges().keySet())) {
            if (graph.getCatchEdges().containsKey(catchBlock)) {
                continue;
            }
            CatchBlock catchNode = new CatchBlock(catchBlock);

            Node tryBlock = idoms.get(catchBlock);
            TryBlock tryNode = blockTryNodes.get(tryBlock);
            if (tryNode == null) {
                tryNode = new TryBlock(tryBlock);
                blockTryNodes.put(tryBlock, tryNode);

                nodeMap.put(tryBlock, tryNode);
                for (Node pred : graph.allPreds(tryBlock)) {
                    pred.updateAttributeWith(nodeMap);
                    List<Node> predSucs = graph.sucs(pred);
                    if (predSucs.contains(tryBlock)) {
                        List<Node> edgeList = graph.getEdges().get(pred);
                        if (edgeList != null) edgeList.remove(tryBlock);
                    }
                    graph.addEdge(pred, tryNode);
                }

                // Determine follow node
                if (tryBlock.getType().isStmt()) {
                    List<Node> follow = graph.sucs(tryBlock);
                    tryNode.setFollowNode(!follow.isEmpty() ? follow.get(0) : null);
                } else if (tryBlock.getType().isCond()) {
                    Node loopFollow = tryBlock.getFollow("loop");
                    if (loopFollow != null) {
                        tryNode.setFollowNode(loopFollow);
                    } else {
                        tryNode.setFollowNode(tryBlock.getFollow("if"));
                    }
                } else if (tryBlock.getType().isSwitch()) {
                    tryNode.setFollowNode(tryBlock.getFollow("switch"));
                } else {
                    tryNode.setFollowNode(null);
                }
            }
            tryNode.addCatchNode(catchNode);
        }

        for (Node node : graph.getNodes()) {
            node.updateAttributeWith(nodeMap);
        }
        if (nodeMap.containsKey(graph.getEntry())) {
            graph.setEntry(nodeMap.get(graph.getEntry()));
        }
    }

    // ========================================================================
    // Dominator update
    // ========================================================================

    /**
     * Update the immediate dominator map after node remapping.
     */
    public static void updateDom(Map<Node, Node> idoms, Map<Node, Node> nodeMap) {
        for (Map.Entry<Node, Node> entry : idoms.entrySet()) {
            Node dom = entry.getValue();
            if (dom != null) {
                entry.setValue(nodeMap.getOrDefault(dom, dom));
            }
        }
    }

    // ========================================================================
    // Main entry point
    // ========================================================================

    /**
     * Identify all high-level structures in the graph.
     */
    @SuppressWarnings("unchecked")
    public static void identifyStructures(Graph graph, Map<Node, Node> idoms) {
        Object[] derived = derivedSequence(graph);
        List<Graph> gi = (List<Graph>) derived[0];
        List<Map<Node, Interval>> li = (List<Map<Node, Interval>>) derived[1];

        switchStruct(graph, idoms);
        loopStruct(gi, li);

        Map<Node, Node> nodeMap = new LinkedHashMap<>();

        shortCircuitStruct(graph, idoms, nodeMap);
        updateDom(idoms, nodeMap);

        Set<Node> ifUnresolved = ifStruct(graph, idoms);

        whileBlockStruct(graph, nodeMap);
        updateDom(idoms, nodeMap);

        List<Node> loopStarts = new ArrayList<>();
        for (Node node : graph.getRpo()) {
            node.updateAttributeWith(nodeMap);
            if (node.isStartloop()) {
                loopStarts.add(node);
            }
        }
        for (Node node : loopStarts) {
            loopType(node, node.getLatch(), new ArrayList<>(node.getLoopNodes()));
            loopFollow(node, node.getLatch(), new ArrayList<>(node.getLoopNodes()));
        }

        for (Node node : ifUnresolved) {
            List<Node> follows = new ArrayList<>();
            Node loopFollow = node.getFollow("loop");
            Node switchFollow = node.getFollow("switch");
            if (loopFollow != null) follows.add(loopFollow);
            if (switchFollow != null) follows.add(switchFollow);
            if (!follows.isEmpty()) {
                Node follow = Collections.min(follows, Comparator.comparingInt(Node::getNum));
                node.setFollow("if", follow);
            }
        }

        catchStruct(graph, idoms);
    }
}
