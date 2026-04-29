package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.*;

/**
 * A basic block representing a switch statement.
 * Converted from androguard.decompiler.dad.basic_blocks.SwitchBlock.
 */
public class SwitchBlock extends BasicBlock {

    private Object switchData;  // switch payload (packed/sparse)
    private final List<Node> cases = new ArrayList<>();
    private Node defaultCase;
    private final Map<Node, List<Integer>> nodeToCase = new LinkedHashMap<>();

    public SwitchBlock(String name, Object switchData, List<Object> blockIns) {
        super(name, blockIns);
        this.switchData = switchData;
        getType().setSwitch(true);
    }

    @Override
    public void addCase(Node caseNode) {
        cases.add(caseNode);
    }

    public List<Node> getCases() { return cases; }

    public Node getDefaultCase() { return defaultCase; }
    public void setDefaultCase(Node defaultCase) { this.defaultCase = defaultCase; }

    public Map<Node, List<Integer>> getNodeToCase() { return nodeToCase; }

    public Object getSwitchData() { return switchData; }

    /** Get the switch variable from the instruction list. */
    public com.jandroguard.decompiler.instruction.IRForm getSwitchVar() {
        if (ins != null && ins.size() > 0) {
            Object first = ins.get(0);
            if (first instanceof com.jandroguard.decompiler.instruction.IRForm) {
                return (com.jandroguard.decompiler.instruction.IRForm) first;
            }
        }
        return null;
    }

    /** Get the follow node (single node after switch). */
    public Node getFollowNode() {
        Map<String, Node> followMap = getFollow();
        if (followMap != null && !followMap.isEmpty()) {
            return followMap.values().iterator().next();
        }
        return null;
    }

    @Override
    public void copyFrom(Node other) {
        super.copyFrom(other);
        if (other instanceof SwitchBlock) {
            SwitchBlock sb = (SwitchBlock) other;
            this.cases.addAll(sb.cases);
            this.switchData = sb.switchData;
        }
    }

    @Override
    public void updateAttributeWith(Map<Node, Node> nodeMap) {
        super.updateAttributeWith(nodeMap);
        for (int i = 0; i < cases.size(); i++) {
            Node c = cases.get(i);
            cases.set(i, nodeMap.getOrDefault(c, c));
        }
        Map<Node, List<Integer>> updated = new LinkedHashMap<>();
        for (Map.Entry<Node, List<Integer>> entry : nodeToCase.entrySet()) {
            Node mapped = nodeMap.getOrDefault(entry.getKey(), entry.getKey());
            updated.put(mapped, entry.getValue());
        }
        nodeToCase.clear();
        nodeToCase.putAll(updated);
    }

    /** Order the switch cases based on the switch payload values. */
    public void orderCases() {
        // Switch values ordering - will be connected to switch payload type
        // For now, if cases > values, first case is default
        if (!cases.isEmpty()) {
            // Default case handling will be refined when switch payload type is available
        }
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        return getNum() + "-Switch(" + getName() + ")";
    }
}
