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
     * Pick the {@code end} node of this interval — the latch candidate
     * for any loop that closes back to {@link #head}.
     *
     * <p>Upstream androguard's implementation iterates the interval's
     * content {@link java.util.Set} (un-ordered) and overwrites
     * {@code self.end} on every node that has an out-of-interval
     * successor – the <em>last</em> winner is whatever Python's hash
     * iteration happens to leave standing.  That ordering is
     * non-deterministic (depends on {@code PYTHONHASHSEED}), but on
     * the corpus runs we compared against it consistently picks a
     * {@code CondBlock} when one is available – which is the natural
     * latch for a {@code do { … } while (cond)} loop and the only
     * shape {@link com.jandroguard.decompiler.dad.control.ControlFlow#loopType}
     * classifies as {@code posttest}.  When Java's
     * {@link java.util.LinkedHashSet} insertion order happened to put
     * a non-conditional sibling after the CondBlock the same loop
     * came out as {@code endless} and the writer fell back to
     * {@code while(true) { … }}, dropping line-parity by tens of
     * lines per affected method.
     *
     * <p>Make the choice deterministic instead of replaying the hash
     * coincidence: prefer the highest-num CondBlock with an external
     * successor, otherwise fall back to the highest-num node with one,
     * otherwise the head.  Reproduces the upstream "happy path" while
     * remaining stable across runs / platforms.</p>
     */
    public void computeEnd(Util.SuccessorProvider<Node> graph) {
        Node bestCond = null;
        Node bestAny = null;
        for (Node n : content) {
            boolean hasExternal = false;
            for (Node suc : graph.sucs(n)) {
                if (!content.contains(suc)) { hasExternal = true; break; }
            }
            if (!hasExternal) continue;
            if (n.type != null && n.type.is_cond) {
                if (bestCond == null || n.num > bestCond.num) bestCond = n;
            }
            if (bestAny == null || n.num > bestAny.num) bestAny = n;
        }
        this.end = bestCond != null ? bestCond
                : (bestAny != null ? bestAny : this.head);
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
