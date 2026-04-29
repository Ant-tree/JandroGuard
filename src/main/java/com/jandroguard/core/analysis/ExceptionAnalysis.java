package com.jandroguard.core.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Represents exception handler information for a range of bytecode.
 */
public class ExceptionAnalysis {

    private final int start;
    private final int end;
    private final List<ExceptionHandler> handlers;

    /**
     * Create from an exception entry.
     *
     * @param start       start address of the try block
     * @param end         end address of the try block
     * @param handlers    list of exception handler entries
     * @param basicBlocks the basic blocks to resolve handler targets
     */
    public ExceptionAnalysis(int start, int end, List<Object[]> handlers, BasicBlocks basicBlocks) {
        this.start = start;
        this.end = end;
        this.handlers = new ArrayList<>();

        for (Object[] handler : handlers) {
            String typeName = (String) handler[0];
            int addr = (int) handler[1];
            DEXBasicBlock bb = basicBlocks.getBasicBlock(addr);
            this.handlers.add(new ExceptionHandler(typeName, addr, bb));
        }
    }

    public int getStart() {
        return start;
    }

    public int getEnd() {
        return end;
    }

    public List<ExceptionHandler> getHandlers() {
        return handlers;
    }

    public String showBuff() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%x:%x\n", start, end));
        for (ExceptionHandler h : handlers) {
            String bbName = h.getBasicBlock() != null ? h.getBasicBlock().getName() : "null";
            sb.append(String.format("\t(%s -> %x %s)\n", h.getTypeName(), h.getAddr(), bbName));
        }
        return sb.toString();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("start", start);
        d.put("end", end);

        List<Map<String, Object>> list = new ArrayList<>();
        for (ExceptionHandler h : handlers) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", h.getTypeName());
            entry.put("idx", h.getAddr());
            if (h.getBasicBlock() != null) {
                entry.put("basic_block", h.getBasicBlock().getName());
            }
            list.add(entry);
        }
        d.put("list", list);
        return d;
    }

    /**
     * A single exception handler entry.
     */
    public static class ExceptionHandler {
        private final String typeName;
        private final int addr;
        private final DEXBasicBlock basicBlock;

        public ExceptionHandler(String typeName, int addr, DEXBasicBlock basicBlock) {
            this.typeName = typeName;
            this.addr = addr;
            this.basicBlock = basicBlock;
        }

        public String getTypeName() { return typeName; }
        public int getAddr() { return addr; }
        public DEXBasicBlock getBasicBlock() { return basicBlock; }
    }
}
