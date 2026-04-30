package com.jandroguard.decompiler.dad.basicblocks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/** 1:1 port of {@code basic_blocks.py SwitchBlock}. */
public class SwitchBlock extends BasicBlock {

    public Object switch_;            // python: self.switch (raw payload)
    public List<Node> cases;
    public Node default_;
    public Map<Node, List<Object>> node_to_case;

    public SwitchBlock(String name, Object switch_, List<IRForm> block_ins) {
        super(name, block_ins);
        this.switch_ = switch_;
        this.cases = new ArrayList<>();
        this.default_ = null;
        this.node_to_case = new LinkedHashMap<>();
        this.type.setSwitch(true);
    }

    public void addCase(Node case_) { cases.add(case_); }

    public Object visit(Visitor visitor) { return visitor.visitSwitchNode(this); }

    @Override public void copyFrom(Node node) {
        super.copyFrom(node);
        SwitchBlock other = (SwitchBlock) node;
        this.cases = new ArrayList<>(other.cases);
        // Python: self.switch = node.switch[:]
        // For lists this is a shallow copy; for any other shape it's a
        // best-effort identity copy.
        if (other.switch_ instanceof List) {
            this.switch_ = new ArrayList<>((List<?>) other.switch_);
        } else {
            this.switch_ = other.switch_;
        }
    }

    @Override public void updateAttributeWith(Map<Node, Node> n_map) {
        super.updateAttributeWith(n_map);
        List<Node> newCases = new ArrayList<>(cases.size());
        for (Node n : cases) newCases.add(n_map.getOrDefault(n, n));
        this.cases = newCases;
        // Python iterates n_map.items() and re-keys node_to_case.
        for (Map.Entry<Node, Node> entry : new ArrayList<>(n_map.entrySet())) {
            Node from = entry.getKey();
            Node to = entry.getValue();
            if (node_to_case.containsKey(from)) {
                List<Object> v = node_to_case.remove(from);
                node_to_case.put(to, v);
            }
        }
    }

    /**
     * 1:1 port of {@code order_cases}.  Reads the switch payload's
     * {@code get_values()}; if there are fewer values than cases, the
     * first case is the default branch.  Each case-node ends up in
     * {@link #node_to_case} keyed by the case label values.
     */
    public void orderCases() {
        List<Object> values = getSwitchValues(switch_);
        if (values.size() < cases.size()) {
            this.default_ = cases.remove(0);
        }
        int n = Math.min(values.size(), cases.size());
        for (int i = 0; i < n; i++) {
            Object value = values.get(i);
            Node node = cases.get(i);
            node_to_case.computeIfAbsent(node, k -> new ArrayList<>()).add(value);
        }
    }

    /** Helper – accept either an Object with a {@code getValues()} method or a List. */
    @SuppressWarnings("unchecked")
    private static List<Object> getSwitchValues(Object switchPayload) {
        if (switchPayload instanceof List) return (List<Object>) switchPayload;
        try {
            return (List<Object>) switchPayload.getClass().getMethod("getValues").invoke(switchPayload);
        } catch (ReflectiveOperationException e) {
            return new ArrayList<>();
        }
    }

    @Override public String toString() {
        return num + "-Switch(" + name + ")";
    }
}
