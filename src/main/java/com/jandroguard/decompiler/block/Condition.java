package com.jandroguard.decompiler.block;

import com.jandroguard.decompiler.node.Node;

import java.util.*;

/**
 * Represents a compound condition (short-circuit evaluation).
 * Holds two sub-conditions combined with AND or OR.
 * Converted from androguard.decompiler.dad.basic_blocks.Condition.
 */
public class Condition {

    private final Node cond1;
    private final Node cond2;
    private boolean isAnd;
    private boolean isNot;

    public Condition(Node cond1, Node cond2, boolean isAnd, boolean isNot) {
        this.cond1 = cond1;
        this.cond2 = cond2;
        this.isAnd = isAnd;
        this.isNot = isNot;
    }

    public Node getCond1() { return cond1; }
    public Node getCond2() { return cond2; }
    public boolean isAnd() { return isAnd; }
    public boolean isNot() { return isNot; }

    /** Negate this condition (flip AND/OR, negate sub-conditions). */
    public void neg() {
        isAnd = !isAnd;
        if (cond1 instanceof CondBlock) ((CondBlock) cond1).neg();
        if (cond2 instanceof CondBlock) ((CondBlock) cond2).neg();
    }

    /** Get all instructions from both sub-conditions. */
    public List<Object> getIns() {
        List<Object> result = new ArrayList<>();
        result.addAll(cond1.getIns());
        result.addAll(cond2.getIns());
        return result;
    }

    /** Get location-instruction pairs from both sub-conditions. */
    public Map<Integer, Object> getLocWithIns() {
        Map<Integer, Object> result = new LinkedHashMap<>();
        result.putAll(cond1.getLocWithIns());
        result.putAll(cond2.getLocWithIns());
        return result;
    }

    public void visit(Object visitor) {
        // Visitor dispatch - to be connected
    }

    @Override
    public String toString() {
        String op = isAnd ? "&&" : "||";
        if (isNot) {
            return "!" + cond1 + " " + op + " " + cond2;
        }
        return cond1 + " " + op + " " + cond2;
    }
}
