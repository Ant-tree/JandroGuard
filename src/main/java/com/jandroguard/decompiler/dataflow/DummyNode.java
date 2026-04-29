package com.jandroguard.decompiler.dataflow;

import com.jandroguard.decompiler.node.Node;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A dummy node used as entry/exit placeholder during reaching definition analysis.
 * Converted from androguard.decompiler.dad.dataflow.DummyNode.
 */
public class DummyNode extends Node {

    public DummyNode(String name) {
        super(name);
    }

    @Override
    public List<Object> getIns() {
        return Collections.emptyList();
    }

    @Override
    public Map<Integer, Object> getLocWithIns() {
        return Collections.emptyMap();
    }

    @Override
    public String toString() {
        return getName() + "-dummynode";
    }
}
