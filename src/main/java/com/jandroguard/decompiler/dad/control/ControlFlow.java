package com.jandroguard.decompiler.dad.control;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Interval;
import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.basicblocks.CatchBlock;
import com.jandroguard.decompiler.dad.basicblocks.CondBlock;
import com.jandroguard.decompiler.dad.basicblocks.Condition;
import com.jandroguard.decompiler.dad.basicblocks.LoopBlock;
import com.jandroguard.decompiler.dad.basicblocks.ShortCircuitBlock;
import com.jandroguard.decompiler.dad.basicblocks.SwitchBlock;
import com.jandroguard.decompiler.dad.basicblocks.TryBlock;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.graph.Graph;

/**
 * 1:1 port of {@code androguard/decompiler/control_flow.py}.
 *
 * <p>Top-level driver: {@link #identifyStructures}.  Sub-passes:
 * {@link #intervals}, {@link #derivedSequence}, {@link #markLoop},
 * {@link #loopType}, {@link #loopFollow}, {@link #loopStruct},
 * {@link #ifStruct}, {@link #switchStruct},
 * {@link #shortCircuitStruct}, {@link #whileBlockStruct},
 * {@link #catchStruct}, {@link #updateDom}.</p>
 */
public final class ControlFlow {

    private static final Logger logger = LoggerFactory.getLogger(ControlFlow.class);

    private ControlFlow() {}

    // -----------------------------------------------------------------
    //  Interval analysis
    // -----------------------------------------------------------------

    /**
     * 1:1 port of {@code intervals(graph)}.  Returns the interval-graph
     * paired with the {@code header → Interval} map.
     */
    public static Object[] intervals(Graph graph) {
        Graph intervalGraph = new Graph();
        List<Node> heads = new ArrayList<>();
        heads.add(graph.entry);
        Map<Node, Interval> intervHeads = new LinkedHashMap<>();
        Map<Node, Boolean> processed = new HashMap<>();
        for (Node n : graph) processed.put(n, false);
        Map<Interval, List<Node>> edges = new LinkedHashMap<>();

        while (!heads.isEmpty()) {
            Node head = heads.remove(0);
            if (Boolean.TRUE.equals(processed.get(head))) continue;
            processed.put(head, true);
            Interval iv = new Interval(head);
            intervHeads.put(head, iv);

            // Add nodes whose predecessors are all already in the interval.
            boolean change = true;
            while (change) {
                change = false;
                List<Node> rpoTail = new ArrayList<>(graph.rpo);
                if (!rpoTail.isEmpty()) rpoTail.remove(0);
                for (Node node : rpoTail) {
                    boolean allIn = true;
                    for (Node p : graph.allPreds(node)) {
                        if (!iv.contains(p)) { allIn = false; break; }
                    }
                    if (allIn) {
                        change |= iv.addNode(node);
                    }
                }
            }

            // Any node not in the interval but with at least one pred in it
            // is the header of a successor interval.
            for (Node node : graph) {
                if (!iv.contains(node) && !heads.contains(node)) {
                    boolean anyIn = false;
                    for (Node p : graph.allPreds(node)) {
                        if (iv.contains(p)) { anyIn = true; break; }
                    }
                    if (anyIn) {
                        edges.computeIfAbsent(iv, k -> new ArrayList<>()).add(node);
                        if (heads.contains(node)) {
                            throw new IllegalStateException(
                                    "intervals(): node already in heads: " + node);
                        }
                        heads.add(node);
                    }
                }
            }

            intervalGraph.addNode(iv);
            iv.computeEnd(graph::sucs);
        }

        for (Map.Entry<Interval, List<Node>> e : edges.entrySet()) {
            for (Node h : e.getValue()) {
                Interval target = intervHeads.get(h);
                if (target != null) intervalGraph.addEdge(e.getKey(), target);
            }
        }
        intervalGraph.entry = graph.entry.interval;
        if (graph.exit != null) intervalGraph.exit = graph.exit.interval;
        return new Object[]{intervalGraph, intervHeads};
    }

    /** 1:1 port of {@code derived_sequence(graph)}. */
    @SuppressWarnings("unchecked")
    public static Object[] derivedSequence(Graph graph) {
        List<Graph> derivSeq = new ArrayList<>();
        derivSeq.add(graph);
        List<Map<Node, Interval>> derivInterv = new ArrayList<>();
        boolean singleNode = false;
        while (!singleNode) {
            Object[] res = intervals(graph);
            Graph intervGraph = (Graph) res[0];
            Map<Node, Interval> intervHeads = (Map<Node, Interval>) res[1];
            derivInterv.add(intervHeads);
            singleNode = intervGraph.size() == 1;
            if (!singleNode) derivSeq.add(intervGraph);
            graph = intervGraph;
            graph.computeRpo();
        }
        return new Object[]{derivSeq, derivInterv};
    }

    // -----------------------------------------------------------------
    //  Loop identification
    // -----------------------------------------------------------------

    /** 1:1 port of {@code mark_loop_rec}. */
    public static void markLoopRec(Graph graph, Node node, int s_num, int e_num,
                                   Interval interval, List<Node> nodesInLoop) {
        if (nodesInLoop.contains(node)) return;
        nodesInLoop.add(node);
        for (Node pred : graph.allPreds(node)) {
            if (s_num < pred.num && pred.num <= e_num && interval.contains(pred)) {
                markLoopRec(graph, pred, s_num, e_num, interval, nodesInLoop);
            }
        }
    }

    /** 1:1 port of {@code mark_loop}. */
    public static List<Node> markLoop(Graph graph, Node start, Node end, Interval interval) {
        logger.debug("MARKLOOP : {} END : {}", start, end);
        Node head = start.getHead();
        Node latch = end.getEnd();
        List<Node> nodesInLoop = new ArrayList<>();
        nodesInLoop.add(head);
        markLoopRec(graph, latch, head.num, latch.num, interval, nodesInLoop);
        head.startloop = true;
        head.latch = latch;
        if (Boolean.getBoolean("dadMarkLoopTrace")) {
            String latchCond = (latch.type != null) ? String.valueOf(latch.type.is_cond) : "null";
            String headCond = (head.type != null) ? String.valueOf(head.type.is_cond) : "null";
            System.out.printf(java.util.Locale.ROOT,
                    "  [cfg-java-markloop] start=%s(num=%d,is_cond=%s) end=%s "
                            + "head=%s(num=%d) latch=%s(num=%d,is_cond=%s)%n",
                    start.getClass().getSimpleName(), start.num, headCond,
                    end.getClass().getSimpleName(),
                    head.getClass().getSimpleName(), head.num,
                    latch.getClass().getSimpleName(), latch.num, latchCond);
        }
        return nodesInLoop;
    }

    /** 1:1 port of {@code loop_type}. */
    public static void loopType(Node start, Node end, List<Node> nodesInLoop) {
        if (end.type.is_cond) {
            if (start.type.is_cond) {
                CondBlock sb = (CondBlock) start;
                if (nodesInLoop.contains(sb.true_) && nodesInLoop.contains(sb.false_)) {
                    start.looptype.setPosttest(true);
                } else {
                    start.looptype.setPretest(true);
                }
            } else {
                start.looptype.setPosttest(true);
            }
        } else {
            if (start.type.is_cond) {
                CondBlock sb = (CondBlock) start;
                if (nodesInLoop.contains(sb.true_) && nodesInLoop.contains(sb.false_)) {
                    start.looptype.setEndless(true);
                } else {
                    start.looptype.setPretest(true);
                }
            } else {
                start.looptype.setEndless(true);
            }
        }
    }

    /** 1:1 port of {@code loop_follow}. */
    public static void loopFollow(Node start, Node end, List<Node> nodesInLoop) {
        Node follow = null;
        if (start.looptype.is_pretest) {
            CondBlock sb = (CondBlock) start;
            follow = nodesInLoop.contains(sb.true_) ? sb.false_ : sb.true_;
        } else if (start.looptype.is_posttest) {
            CondBlock eb = (CondBlock) end;
            follow = nodesInLoop.contains(eb.true_) ? eb.false_ : eb.true_;
        } else {
            int numNext = Integer.MAX_VALUE;
            for (Node node : nodesInLoop) {
                if (node.type.is_cond) {
                    CondBlock cb = (CondBlock) node;
                    if (cb.true_ != null && cb.true_.num < numNext && !nodesInLoop.contains(cb.true_)) {
                        follow = cb.true_;
                        numNext = follow.num;
                    } else if (cb.false_ != null && cb.false_.num < numNext && !nodesInLoop.contains(cb.false_)) {
                        follow = cb.false_;
                        numNext = follow.num;
                    }
                }
            }
        }
        start.follow.put("loop", follow);
        for (Node node : nodesInLoop) node.follow.put("loop", follow);
        logger.debug("Start of loop {}", start);
        logger.debug("Follow of loop: {}", follow);
    }

    /** 1:1 port of {@code loop_struct}. */
    @SuppressWarnings("unchecked")
    public static void loopStruct(List<Graph> graphsList, List<Map<Node, Interval>> intervalsList) {
        Graph firstGraph = graphsList.get(0);
        for (int i = 0; i < graphsList.size(); i++) {
            Graph graph = graphsList.get(i);
            Map<Node, Interval> interval = intervalsList.get(i);
            // Sort header nodes by num for deterministic iteration.
            List<Node> sortedHeads = new ArrayList<>(interval.keySet());
            sortedHeads.sort(Comparator.comparingInt(n -> n.num));
            for (Node head : sortedHeads) {
                List<Node> loopNodes = new ArrayList<>();
                for (Node node : graph.allPreds(head)) {
                    if (node.interval == head.interval) {
                        List<Node> lnodes = markLoop(firstGraph, head, node, head.interval);
                        for (Node lnode : lnodes) {
                            if (!loopNodes.contains(lnode)) loopNodes.add(lnode);
                        }
                    }
                }
                head.getHead().loop_nodes = loopNodes;
            }
        }
    }

    // -----------------------------------------------------------------
    //  Conditional / switch / short-circuit structuring
    // -----------------------------------------------------------------

    /** 1:1 port of {@code if_struct}. */
    public static Set<Node> ifStruct(Graph graph, Map<Node, Node> idoms) {
        Set<Node> unresolved = new LinkedHashSet<>();
        for (Node node : graph.postOrder()) {
            if (node.type.is_cond) {
                List<Node> ldominates = new ArrayList<>();
                for (Map.Entry<Node, Node> e : idoms.entrySet()) {
                    Node n = e.getKey();
                    Node idom = e.getValue();
                    if (node == idom && graph.reverse_edges.getOrDefault(n, java.util.Collections.emptyList()).size() > 1) {
                        ldominates.add(n);
                    }
                }
                if (!ldominates.isEmpty()) {
                    Node n = ldominates.stream().max(Comparator.comparingInt(x -> x.num)).orElseThrow();
                    node.follow.put("if", n);
                    for (Node x : new ArrayList<>(unresolved)) {
                        if (node.num < x.num && x.num < n.num) {
                            x.follow.put("if", n);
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

    /** 1:1 port of {@code switch_struct}. */
    public static void switchStruct(Graph graph, Map<Node, Node> idoms) {
        Set<Node> unresolved = new LinkedHashSet<>();
        for (Node node : graph.postOrder()) {
            if (node.type.is_switch) {
                Node m = node;
                for (Node suc : graph.sucs(node)) {
                    if (idoms.get(suc) != node) {
                        // Wrap idoms as Map<Numbered,Numbered> to satisfy commonDom.
                        Map<Util.Numbered, Util.Numbered> view = new HashMap<>();
                        for (Map.Entry<Node, Node> e : idoms.entrySet()) view.put(e.getKey(), e.getValue());
                        m = (Node) Util.commonDom(view, (Util.Numbered) node, (Util.Numbered) suc);
                    }
                }
                List<Node> ldominates = new ArrayList<>();
                for (Map.Entry<Node, Node> e : idoms.entrySet()) {
                    Node n = e.getKey();
                    Node dom = e.getValue();
                    if (m == dom && graph.allPreds(n).size() > 1) {
                        ldominates.add(n);
                    }
                }
                if (!ldominates.isEmpty()) {
                    Node n = ldominates.stream().max(Comparator.comparingInt(x -> x.num)).orElseThrow();
                    node.follow.put("switch", n);
                    for (Node x : unresolved) x.follow.put("switch", n);
                    unresolved = new LinkedHashSet<>();
                } else {
                    unresolved.add(node);
                }
                ((SwitchBlock) node).orderCases();
            }
        }
    }

    /** 1:1 port of {@code short_circuit_struct}. */
    public static void shortCircuitStruct(Graph graph, Map<Node, Node> idom, Map<Node, Node> nodeMap) {
        boolean change = true;
        while (change) {
            change = false;
            Set<Node> done = new LinkedHashSet<>();
            for (Node node : graph.postOrder()) {
                if (node.type.is_cond && !done.contains(node)) {
                    CondBlock cb = (CondBlock) node;
                    Node then_ = cb.true_;
                    Node els = cb.false_;
                    if (node == then_ || node == els) continue;
                    if (then_ != null && then_.type.is_cond && graph.preds(then_).size() == 1) {
                        CondBlock thenCb = (CondBlock) then_;
                        if (node == thenCb.true_ || node == thenCb.false_) continue;
                        if (thenCb.false_ == els) {
                            // node && t
                            change = true;
                            ShortCircuitBlock merged = mergeNodes(graph, idom, nodeMap, done,
                                    node, then_, true, false);
                            merged.true_ = thenCb.true_;
                            merged.false_ = els;
                        } else if (thenCb.true_ == els) {
                            // !node || t
                            change = true;
                            ShortCircuitBlock merged = mergeNodes(graph, idom, nodeMap, done,
                                    node, then_, false, true);
                            merged.true_ = els;
                            merged.false_ = thenCb.false_;
                        }
                    } else if (els != null && els.type.is_cond && graph.preds(els).size() == 1) {
                        CondBlock elsCb = (CondBlock) els;
                        if (node == elsCb.false_ || node == elsCb.true_) continue;
                        if (elsCb.false_ == then_) {
                            // !node && e
                            change = true;
                            ShortCircuitBlock merged = mergeNodes(graph, idom, nodeMap, done,
                                    node, els, true, true);
                            merged.true_ = elsCb.true_;
                            merged.false_ = then_;
                        } else if (elsCb.true_ == then_) {
                            // node || e
                            change = true;
                            ShortCircuitBlock merged = mergeNodes(graph, idom, nodeMap, done,
                                    node, els, false, false);
                            merged.true_ = then_;
                            merged.false_ = elsCb.false_;
                        }
                    }
                }
                done.add(node);
            }
            if (change) graph.computeRpo();
        }
    }

    /** Inner helper for {@link #shortCircuitStruct} – the {@code MergeNodes} closure. */
    private static ShortCircuitBlock mergeNodes(Graph graph,
                                                Map<Node, Node> idom,
                                                Map<Node, Node> nodeMap,
                                                Set<Node> done,
                                                Node node1, Node node2,
                                                boolean isAnd, boolean isNot) {
        Set<Node> lpreds = new LinkedHashSet<>();
        Set<Node> ldests = new LinkedHashSet<>();
        for (Node n : new Node[]{node1, node2}) {
            lpreds.addAll(graph.preds(n));
            ldests.addAll(graph.sucs(n));
            graph.removeNode(n);
            done.add(n);
        }
        lpreds.remove(node1); lpreds.remove(node2);
        ldests.remove(node1); ldests.remove(node2);
        boolean entry = (graph.entry == node1 || graph.entry == node2);

        String newName = node1.name + "+" + node2.name;
        Condition condition = new Condition(node1, node2, isAnd, isNot);
        ShortCircuitBlock newNode = new ShortCircuitBlock(newName, condition);

        for (Map.Entry<Node, Node> e : new ArrayList<>(nodeMap.entrySet())) {
            if (e.getValue() == node1 || e.getValue() == node2) {
                nodeMap.put(e.getKey(), newNode);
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
        if (entry) graph.entry = newNode;
        return newNode;
    }

    /** 1:1 port of {@code while_block_struct}. */
    public static void whileBlockStruct(Graph graph, Map<Node, Node> nodeMap) {
        boolean change = false;
        for (Node node : new ArrayList<>(graph.rpo)) {
            if (node.startloop) {
                change = true;
                // Python: new_node = LoopBlock(node.name, node) — the original
                // block becomes the loop's cond (duck-typed; the LoopBlock
                // delegating methods now instanceof-dispatch on Condition vs
                // Node so a CondBlock here works out of the box).  The earlier
                // port stored null which NPE'd in updateAttributeWith.
                LoopBlock newNode = new LoopBlock(node.name, node);
                nodeMap.put(node, newNode);
                newNode.copyFrom(node);
                boolean entry = (node == graph.entry);
                List<Node> lpreds = graph.preds(node);
                List<Node> lsuccs = graph.sucs(node);
                for (Node pred : lpreds) {
                    graph.addEdge(nodeMap.getOrDefault(pred, pred), newNode);
                }
                for (Node suc : lsuccs) {
                    graph.addEdge(newNode, nodeMap.getOrDefault(suc, suc));
                }
                if (entry) graph.entry = newNode;
                if (node.type.is_cond) {
                    CondBlock cb = (CondBlock) node;
                    newNode.true_ = cb.true_;
                    newNode.false_ = cb.false_;
                }
                graph.addNode(newNode);
                graph.removeNode(node);
            }
        }
        if (change) graph.computeRpo();
    }

    /** 1:1 port of {@code catch_struct}. */
    public static void catchStruct(Graph graph, Map<Node, Node> idoms) {
        Map<Node, TryBlock> blockTryNodes = new LinkedHashMap<>();
        Map<Node, Node> nodeMap = new LinkedHashMap<>();
        for (Node catchBlock : new ArrayList<>(graph.reverse_catch_edges.keySet())) {
            if (graph.catch_edges.containsKey(catchBlock)) continue;
            CatchBlock catchNode = new CatchBlock((BasicBlock) catchBlock);
            Node tryBlock = idoms.get(catchBlock);
            TryBlock tryNode = blockTryNodes.get(tryBlock);
            if (tryNode == null) {
                tryNode = new TryBlock(tryBlock);
                blockTryNodes.put(tryBlock, tryNode);
                nodeMap.put(tryBlock, tryNode);
                for (Node pred : graph.allPreds(tryBlock)) {
                    pred.updateAttributeWith(nodeMap);
                    if (graph.sucs(pred).contains(tryBlock)) {
                        graph.edges.getOrDefault(pred, java.util.Collections.emptyList()).remove(tryBlock);
                    }
                    graph.addEdge(pred, tryNode);
                }
                if (tryBlock.type.is_stmt) {
                    List<Node> follow = graph.sucs(tryBlock);
                    if (!follow.isEmpty()) {
                        // Python: try_node.follow = graph.sucs(try_block)[0]
                        // Java: TryBlock.follow is inherited from Node as Map<String,Node>;
                        // Python uses a single Node attribute on TryBlock.  We approximate
                        // by storing under the "if" key – downstream control_flow / writer
                        // doesn't read the structured-try follow directly today.
                        tryNode.follow.put("if", follow.get(0));
                    }
                } else if (tryBlock.type.is_cond) {
                    Node loopFollow = tryBlock.follow.get("loop");
                    if (loopFollow != null) {
                        tryNode.follow.put("if", loopFollow);
                    } else {
                        tryNode.follow.put("if", tryBlock.follow.get("if"));
                    }
                } else if (tryBlock.type.is_switch) {
                    tryNode.follow.put("if", tryBlock.follow.get("switch"));
                }
                // return / throw → leave follow null.
            }
            tryNode.addCatchNode(catchNode);
        }
        for (Node node : graph.nodes) node.updateAttributeWith(nodeMap);
        if (nodeMap.containsKey(graph.entry)) graph.entry = nodeMap.get(graph.entry);
    }

    /** 1:1 port of {@code update_dom}. */
    public static void updateDom(Map<Node, Node> idoms, Map<Node, Node> nodeMap) {
        for (Map.Entry<Node, Node> e : new ArrayList<>(idoms.entrySet())) {
            idoms.put(e.getKey(), nodeMap.getOrDefault(e.getValue(), e.getValue()));
        }
    }

    /** 1:1 port of the top-level {@code identify_structures(graph, idoms)}. */
    @SuppressWarnings("unchecked")
    public static void identifyStructures(Graph graph, Map<Node, Node> idoms) {
        Object[] derived = derivedSequence(graph);
        List<Graph> Gi = (List<Graph>) derived[0];
        List<Map<Node, Interval>> Li = (List<Map<Node, Interval>>) derived[1];
        switchStruct(graph, idoms);
        loopStruct(Gi, Li);
        Map<Node, Node> nodeMap = new LinkedHashMap<>();
        shortCircuitStruct(graph, idoms, nodeMap);
        updateDom(idoms, nodeMap);
        Set<Node> ifUnresolved = ifStruct(graph, idoms);
        whileBlockStruct(graph, nodeMap);
        updateDom(idoms, nodeMap);
        List<Node> loopStarts = new ArrayList<>();
        for (Node node : graph.rpo) {
            node.updateAttributeWith(nodeMap);
            if (node.startloop) loopStarts.add(node);
        }
        for (Node node : loopStarts) {
            loopType(node, node.latch, node.loop_nodes);
            loopFollow(node, node.latch, node.loop_nodes);
        }
        for (Node node : ifUnresolved) {
            List<Node> follows = new ArrayList<>();
            Node loopF = node.follow.get("loop");
            Node switchF = node.follow.get("switch");
            if (loopF != null) follows.add(loopF);
            if (switchF != null) follows.add(switchF);
            if (!follows.isEmpty()) {
                Node follow = follows.stream().min(Comparator.comparingInt(n -> n.num)).orElseThrow();
                node.follow.put("if", follow);
            }
        }
        catchStruct(graph, idoms);
    }
}
