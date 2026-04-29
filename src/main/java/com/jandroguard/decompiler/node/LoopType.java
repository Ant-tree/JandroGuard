package com.jandroguard.decompiler.node;

/**
 * Tracks loop properties for a node.
 */
public class LoopType {

    private boolean pretest;
    private boolean posttest;
    private boolean endless;

    public LoopType() {}

    public boolean isPretest() { return pretest; }
    public void setPretest(boolean pretest) { this.pretest = pretest; }

    public boolean isPosttest() { return posttest; }
    public void setPosttest(boolean posttest) { this.posttest = posttest; }

    public boolean isEndless() { return endless; }
    public void setEndless(boolean endless) { this.endless = endless; }

    public LoopType copy() {
        LoopType lt = new LoopType();
        lt.pretest = this.pretest;
        lt.posttest = this.posttest;
        lt.endless = this.endless;
        return lt;
    }

    @Override
    public String toString() {
        if (pretest) return "PRETEST";
        if (posttest) return "POSTTEST";
        if (endless) return "ENDLESS";
        return "UNKNOWN";
    }
}
