package com.jandroguard.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Collection of exception handler analyses for a method.
 */
public class Exceptions {

    private final List<ExceptionAnalysis> exceptions = new ArrayList<>();

    /**
     * Add exception entries, resolving them against basic blocks.
     *
     * @param exceptionEntries list of exception data (start, end, handlers...)
     * @param basicBlocks      the basic blocks collection
     */
    public void add(List<Object[]> exceptionEntries, BasicBlocks basicBlocks) {
        for (Object[] entry : exceptionEntries) {
            int start = (int) entry[0];
            int end = (int) entry[1];
            @SuppressWarnings("unchecked")
            List<Object[]> handlers = (List<Object[]>) entry[2];
            exceptions.add(new ExceptionAnalysis(start, end, handlers, basicBlocks));
        }
    }

    /**
     * Find the exception analysis covering the given address range.
     */
    public ExceptionAnalysis getException(int addrStart, int addrEnd) {
        for (ExceptionAnalysis ea : exceptions) {
            if (ea.getStart() >= addrStart && ea.getEnd() <= addrEnd) {
                return ea;
            }
            if (addrEnd <= ea.getEnd() && addrStart >= ea.getStart()) {
                return ea;
            }
        }
        return null;
    }

    public List<ExceptionAnalysis> getAll() {
        return Collections.unmodifiableList(exceptions);
    }
}
