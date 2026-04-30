package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * MonitorExitExpression}.  Visit dispatches to {@code visit_monitor_exit}.
 */
public class MonitorExitExpression extends RefExpression {

    public MonitorExitExpression(IRForm ref) {
        super(ref);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitMonitorExit(var_map.get(ref));
    }
}
