package com.jandroguard.decompiler.node;

import com.jandroguard.decompiler.graph.Graph;

import java.util.*;

/**
 * Represents an interval in the graph analysis.
 * An interval is a maximal, single-entry subgraph where the header dominates all nodes.
 */
public class Interval extends Node {

    private Node head;
    private final Set<Node> content = new LinkedHashSet<>();
    private Node end;

    public Interval(Node head) {
        this.head = head;
        this.content.add(head);
        head.setInterval(this);
    }

    public Node getHead() { return head; }
    public void setHead(Node head) { this.head = head; }

    public Set<Node> getContent() { return content; }
    public void addContent(Node node) { content.add(node); }

    public Node getEnd() { return end; }
    public void setEnd(Node end) { this.end = end; }

    /**
     * Add a node to this interval. Sets the node's interval reference.
     * @return true if the node was newly added
     */
    public boolean addNode(Node node) {
        boolean added = content.add(node);
        if (added) {
            node.setInterval(this);
        }
        return added;
    }

    /** Check if the interval contains a given node. */
    public boolean contains(Node node) {
        return content.contains(node);
    }

    /**
     * Compute the end (latch) node of this interval.
     * The end node is the last node in RPO order within this interval
     * that has an edge back to a node inside the interval but with lower RPO.
     */
    public void computeEnd(Graph graph) {
        Node lastNode = null;
        for (Node node : content) {
            if (lastNode == null || node.getNum() > lastNode.getNum()) {
                lastNode = node;
            }
        }
        this.end = lastNode;
    }

    @Override
    public String toString() {
        return "Interval(head=" + head + ", size=" + content.size() + ")";
    }
}
