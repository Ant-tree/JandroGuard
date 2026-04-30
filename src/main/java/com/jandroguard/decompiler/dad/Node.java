package com.jandroguard.decompiler.dad;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1:1 port of {@code androguard/decompiler/node.py Node}.
 *
 * <p>The base CFG-node type.  {@link Interval} extends this so the
 * structured-CFG passes that mix the two ({@code latch}, {@code follow},
 * {@code loop_nodes}, ...) can keep typing things as {@link Node}
 * exactly the way Python does duck-typed.</p>
 *
 * <p>Implements {@link Util.Numbered} so {@link Util#commonDom} can
 * walk dominator trees of nodes – the Python {@code cur.num} access
 * just works there.</p>
 *
 * <p>Field names track {@code node.py} verbatim (Python uses
 * snake_case): {@code num}, {@code follow}, {@code looptype},
 * {@code type}, {@code in_catch}, {@code interval}, {@code startloop},
 * {@code latch}, {@code loop_nodes}.  Camel-case getters / setters
 * are added on top for callers that want them.</p>
 */
public class Node implements Util.Numbered {

    public String name;
    public int num;
    public Map<String, Node> follow;
    public LoopType looptype;
    public NodeType type;
    public boolean in_catch;
    public Interval interval;
    public boolean startloop;
    public Node latch;
    public List<Node> loop_nodes;
    /**
     * Post-order index assigned by {@code Graph.postOrder()}.
     * Python dynamically attaches this attribute during the walk
     * ({@code n.po = cnt}); we declare it explicitly so Java's
     * type system can see the field.
     */
    public int po;

    public Node(String name) {
        this.name = name;
        this.num = 0;
        this.follow = new LinkedHashMap<>();
        // Python: {'if': None, 'loop': None, 'switch': None}
        this.follow.put("if", null);
        this.follow.put("loop", null);
        this.follow.put("switch", null);
        this.looptype = new LoopType();
        this.type = new NodeType();
        this.in_catch = false;
        this.interval = null;
        this.startloop = false;
        this.latch = null;
        this.loop_nodes = new ArrayList<>();
    }

    @Override public int getNum() { return num; }

    /** 1:1 port of {@code copy_from(node)}. */
    public void copyFrom(Node node) {
        this.num = node.num;
        this.looptype = node.looptype.copy();
        this.interval = node.interval;
        this.startloop = node.startloop;
        this.type = node.type.copy();
        // Python's dict.copy() is shallow; LinkedHashMap copy preserves order.
        this.follow = new LinkedHashMap<>(node.follow);
        this.latch = node.latch;
        this.loop_nodes = node.loop_nodes;
        this.in_catch = node.in_catch;
    }

    /**
     * 1:1 port of {@code update_attribute_with(n_map)}.
     *
     * <p>Rewrites {@code latch}, {@code follow.values()} and
     * {@code loop_nodes} through the supplied node map – any reference
     * that has an entry in the map is replaced; entries without a
     * mapping stay as-is.  {@code loop_nodes} is also de-duplicated by
     * Python's {@code set} comprehension.</p>
     */
    public void updateAttributeWith(Map<Node, Node> n_map) {
        this.latch = n_map.getOrDefault(this.latch, this.latch);
        for (Map.Entry<String, Node> entry : new ArrayList<>(this.follow.entrySet())) {
            Node value = entry.getValue();
            this.follow.put(entry.getKey(), n_map.getOrDefault(value, value));
        }
        // Python: list({n_map.get(n, n) for n in self.loop_nodes})
        // The set comprehension dedups; CPython's set order is hash-driven
        // and not portable.  LinkedHashSet keeps iteration deterministic
        // by insertion order, which is the closest faithful approximation.
        Set<Node> dedup = new LinkedHashSet<>();
        for (Node n : this.loop_nodes) {
            dedup.add(n_map.getOrDefault(n, n));
        }
        this.loop_nodes = new ArrayList<>(dedup);
    }

    public Node getHead() { return this; }
    public Node getEnd()  { return this; }

    /**
     * Python's {@code __repr__} reads {@code return '%s' % self} which
     * would recurse into {@code __str__} → {@code __repr__} ad infinitum
     * – clearly a typo for {@code self.name}.  We implement the obvious
     * intent so debug printouts are useful.
     */
    @Override public String toString() {
        return name;
    }
}
