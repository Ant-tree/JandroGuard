package com.jandroguard.decompiler.graph;

/**
 * Generator for temporary return variable names used during CFG construction.
 * Each call to {@link #next()} produces a new variable name (tmp1, tmp2, ...).
 * Converted from androguard.decompiler.dad.graph.GenInvokeRetName.
 */
public class GenInvokeRetName {

    private int num;
    private String ret;

    public GenInvokeRetName() {
        this.num = 0;
        this.ret = null;
    }

    /**
     * Generate a new temporary variable name.
     * @return the variable name, e.g. "tmp1", "tmp2", etc.
     */
    public String next() {
        num++;
        ret = "tmp" + num;
        return ret;
    }

    /**
     * Manually set the current return variable.
     */
    public void setTo(String ret) {
        this.ret = ret;
    }

    /**
     * Get the last generated (or set) return variable.
     */
    public String last() {
        return ret;
    }
}
