package com.jandroguard.decompiler.dad.dataflow;

import java.util.Collections;
import java.util.List;

import com.jandroguard.decompiler.dad.Node;

/**
 * 1:1 port of {@code dataflow.py DummyNode}.
 *
 * <p>Synthetic entry/exit sentinel inserted into the CFG before the
 * reaching-definitions fix-point iteration so the analysis has clear
 * boundary nodes.  The sentinel is removed once the analysis settles.</p>
 */
public class DummyNode extends Node {

    public DummyNode(String name) {
        super(name);
    }

    /** Sentinels carry no instructions of their own. */
    public List<Object[]> getLocWithIns() {
        return Collections.emptyList();
    }

    @Override public String toString() {
        return name + "-dummynode";
    }
}
