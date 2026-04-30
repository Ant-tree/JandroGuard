package com.jandroguard.decompiler.dad.instruction;

/**
 * 1:1 port of {@code androguard/decompiler/instruction.py
 * MonitorEnterExpression}.  Visit dispatches to {@code visit_monitor_enter}.
 */
public class MonitorEnterExpression extends RefExpression {

    public MonitorEnterExpression(IRForm ref) {
        super(ref);
    }

    @Override public Object visit(Visitor visitor) {
        return visitor.visitMonitorEnter(var_map.get(ref));
    }
}
