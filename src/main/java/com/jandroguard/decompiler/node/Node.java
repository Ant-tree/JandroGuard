package com.jandroguard.decompiler.node;

import java.util.*;

/**
 * Base node in the decompiler's control flow graph.
 * Extended by basic block types (StatementBlock, CondBlock, SwitchBlock, etc.).
 */
public class Node {

    private int num;
    private int po;  // post-order number
    private String name;
    private String catchType;
    private final Map<String, Node> follow = new LinkedHashMap<>();
    private LoopType loopType = new LoopType();
    private NodeType type = new NodeType();
    private Node latch;
    private final Set<Node> loopNodes = new LinkedHashSet<>();
    private boolean inCatch;
    private boolean startloop;
    private Interval interval;

    public Node() {}

    public Node(int num) {
        this.num = num;
    }

    public Node(String name) {
        this.name = name;
    }

    public int getNum() { return num; }
    public void setNum(int num) { this.num = num; }

    public int getPo() { return po; }
    public void setPo(int po) { this.po = po; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCatchType() { return catchType; }
    public void setCatchType(String catchType) {
        if (catchType != null) this.catchType = catchType;
    }

    public Map<String, Node> getFollow() { return follow; }
    public void setFollow(String key, Node node) { follow.put(key, node); }
    public Node getFollow(String key) { return follow.get(key); }

    public LoopType getLoopType() { return loopType; }
    public void setLoopType(LoopType loopType) { this.loopType = loopType; }

    public NodeType getType() { return type; }
    public void setType(NodeType type) { this.type = type; }

    public Node getLatch() { return latch; }
    public void setLatch(Node latch) { this.latch = latch; }

    public Set<Node> getLoopNodes() { return loopNodes; }
    public void addLoopNode(Node node) { loopNodes.add(node); }

    public boolean isInCatch() { return inCatch; }
    public void setInCatch(boolean inCatch) { this.inCatch = inCatch; }

    public boolean isStartloop() { return startloop; }
    public void setStartloop(boolean startloop) { this.startloop = startloop; }

    public Interval getInterval() { return interval; }
    public void setInterval(Interval interval) { this.interval = interval; }

    /**
     * Copy metadata from another node.
     */
    public void updateAttributeWith(Node other) {
        this.num = other.num;
        this.follow.putAll(other.follow);
        this.loopType = other.loopType.copy();
        this.type = other.type.copy();
        this.latch = other.latch;
        this.loopNodes.addAll(other.loopNodes);
        this.inCatch = other.inCatch;
    }

    /**
     * Update attributes using a node mapping (old node -> new node).
     * Subclasses override to remap their specific references (true/false branches, etc.).
     */
    public void updateAttributeWith(Map<Node, Node> nodeMap) {
        Map<String, Node> updatedFollow = new LinkedHashMap<>();
        for (Map.Entry<String, Node> entry : follow.entrySet()) {
            Node mapped = nodeMap.getOrDefault(entry.getValue(), entry.getValue());
            updatedFollow.put(entry.getKey(), mapped);
        }
        follow.clear();
        follow.putAll(updatedFollow);
        if (latch != null) {
            latch = nodeMap.getOrDefault(latch, latch);
        }
    }

    // --- Overridable methods for basic block subclasses ---

    /** Get the list of instructions in this node. */
    public List<Object> getIns() { return Collections.emptyList(); }

    /** Add instructions to this node. */
    public void addIns(List<Object> ins) {}

    /** Number instructions starting from the given offset. Returns next offset. */
    public int numberIns(int start) { return start; }

    /** Get a map of location -> instruction. */
    public Map<Integer, Object> getLocWithIns() { return Collections.emptyMap(); }

    /** Remove instruction at the given location. */
    public void removeIns(int loc, Object ins) {}

    /** Get variables to declare in this node. */
    public Set<Object> getVarToDeclare() { return Collections.emptySet(); }

    /** Add a variable declaration. */
    public void addVariableDeclaration(Object var) {}

    /** Copy properties from another node (used in split_if_nodes). */
    public void copyFrom(Node other) {
        this.inCatch = other.inCatch;
        this.catchType = other.catchType;
    }

    /** Add a switch case target. */
    public void addCase(Node target) {}

    /** Get the offset of the last instruction. */
    public int getOffLastIns() { return 0; }

    /** Get the list of IR instructions in this node. */
    @SuppressWarnings("unchecked")
    public List<com.jandroguard.decompiler.instruction.IRForm> getInstructions() {
        List<Object> ins = getIns();
        return (List<com.jandroguard.decompiler.instruction.IRForm>) (List<?>) ins;
    }

    /** Get successor nodes. */
    public List<Node> getSuccessors() { return Collections.emptyList(); }

    /** Get live variables at this node. */
    public Set<com.jandroguard.decompiler.instruction.Variable> getLiveVariables() { return Collections.emptySet(); }

    /** Accept a visitor. Subclasses override to dispatch to the correct visitor method. */
    public void visit(Object visitor) {}

    @Override
    public String toString() {
        return name != null ? name : "Node(" + num + ")";
    }
}
