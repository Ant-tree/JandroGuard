package com.jandroguard.decompiler.dad;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/node.py Interval}.
 *
 * <p>An {@code Interval} groups a head node and the nodes it dominates
 * within a region of the CFG; intervals can themselves be nested
 * inside other intervals, so {@link #content} can hold both
 * {@link Node} and {@link Interval} objects.  We make this work
 * cleanly in Java by having {@code Interval} extend {@link Node} –
 * mirroring the Pythonic duck-typing where an interval is treated as a
 * node in higher-level passes.</p>
 *
 * <p>Constructor side effect (kept verbatim with Python): the head's
 * {@code interval} field is updated to point at the newly created
 * interval.</p>
 */
public class Interval extends Node {

    public Set<Node> content;
    public Node end;
    public Node head;

    public Interval(Node head) {
        super("Interval-" + head.name);
        this.head = head;
        this.content = new LinkedHashSet<>();
        this.content.add(head);
        this.end = null;
        this.in_catch = head.in_catch;
        head.interval = this;
    }

    /**
     * 1:1 port of {@code Interval.__contains__}.  Returns {@code true}
     * if {@code item} appears anywhere in this interval, including
     * recursively inside nested intervals.
     */
    public boolean contains(Node item) {
        if (content.contains(item)) return true;
        for (Node n : content) {
            if (n instanceof Interval) {
                if (((Interval) n).contains(item)) return true;
            }
        }
        return false;
    }

    /**
     * 1:1 port of {@code add_node}.  Returns {@code false} if the node
     * was already a member, {@code true} after a successful insertion.
     * Sets {@code node.interval} to {@code this} so subsequent passes
     * can navigate from a node back to its enclosing interval.
     */
    public boolean addNode(Node node) {
        if (content.contains(node)) return false;
        content.add(node);
        node.interval = this;
        return true;
    }

    /**
     * 1:1 port of {@code compute_end(graph)}.
     *
     * <p>Python's implementation re-assigns {@code self.end} on every
     * iteration that finds a successor outside the interval – the last
     * node visited wins – then falls back to {@code self.head} when no
     * such node exists.  Reproduce that behaviour exactly so the
     * structured-CFG passes get the same {@code end} they would on
     * Python.</p>
     */
    public void computeEnd(Util.SuccessorProvider<Node> graph) {
        for (Node n : content) {
            for (Node suc : graph.sucs(n)) {
                if (!content.contains(suc)) {
                    this.end = n;
                }
            }
        }
        if (this.end == null) this.end = this.head;
    }

    @Override public Node getEnd() {
        return end != null ? end.getEnd() : this;
    }

    @Override public Node getHead() {
        return head.getHead();
    }

    /** 1:1 port of {@code __len__}. */
    public int size() { return content.size(); }

    /** 1:1 port of {@code __repr__}: {@code 'Name(content_set)'}. */
    @Override public String toString() {
        return name + "(" + content + ")";
    }
}
