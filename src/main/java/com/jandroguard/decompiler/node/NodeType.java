package com.jandroguard.decompiler.node;

/**
 * Tracks the structural type of a node.
 */
public class NodeType {

    private boolean cond;
    private boolean switchType;
    private boolean stmt;
    private boolean returnType;
    private boolean throwType;

    public NodeType() {}

    public boolean isCond() { return cond; }
    public void setCond(boolean cond) { this.cond = cond; }

    public boolean isSwitch() { return switchType; }
    public void setSwitch(boolean switchType) { this.switchType = switchType; }

    public boolean isStmt() { return stmt; }
    public void setStmt(boolean stmt) { this.stmt = stmt; }

    public boolean isReturn() { return returnType; }
    public void setReturn(boolean returnType) { this.returnType = returnType; }

    public boolean isThrow() { return throwType; }
    public void setThrow(boolean throwType) { this.throwType = throwType; }

    public NodeType copy() {
        NodeType nt = new NodeType();
        nt.cond = this.cond;
        nt.switchType = this.switchType;
        nt.stmt = this.stmt;
        nt.returnType = this.returnType;
        nt.throwType = this.throwType;
        return nt;
    }
}
