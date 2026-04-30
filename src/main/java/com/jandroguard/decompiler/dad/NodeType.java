package com.jandroguard.decompiler.dad;

/**
 * 1:1 port of {@code androguard/decompiler/node.py NodeType}.
 *
 * <p>Five mutually-exclusive flags describing the structural role a
 * node plays in the structured CFG.  Same mutual-exclusion semantics
 * as {@link LoopType}: setting one to {@code true} clears the others,
 * setting any to {@code false} clears all five.</p>
 */
public class NodeType {

    public boolean is_cond;
    public boolean is_switch;
    public boolean is_stmt;
    public boolean is_return;
    public boolean is_throw;

    public NodeType() {
    }

    public boolean isCond()   { return is_cond;   }
    public boolean isSwitch() { return is_switch; }
    public boolean isStmt()   { return is_stmt;   }
    public boolean isReturn() { return is_return; }
    public boolean isThrow()  { return is_throw;  }

    public void setCond(boolean v)   { setOnly("is_cond",   v); }
    public void setSwitch(boolean v) { setOnly("is_switch", v); }
    public void setStmt(boolean v)   { setOnly("is_stmt",   v); }
    public void setReturn(boolean v) { setOnly("is_return", v); }
    public void setThrow(boolean v)  { setOnly("is_throw",  v); }

    /** Same {@code (field == name) && value} dispatch as {@link LoopType}. */
    private void setOnly(String name, boolean value) {
        is_cond   = "is_cond".equals(name)   && value;
        is_switch = "is_switch".equals(name) && value;
        is_stmt   = "is_stmt".equals(name)   && value;
        is_return = "is_return".equals(name) && value;
        is_throw  = "is_throw".equals(name)  && value;
    }

    /** 1:1 port of {@code copy()}. */
    public NodeType copy() {
        NodeType res = new NodeType();
        res.is_cond   = is_cond;
        res.is_switch = is_switch;
        res.is_stmt   = is_stmt;
        res.is_return = is_return;
        res.is_throw  = is_throw;
        return res;
    }
}
