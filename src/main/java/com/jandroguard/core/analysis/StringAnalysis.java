package com.jandroguard.core.analysis;

import java.util.HashSet;
import java.util.Set;

/**
 * StringAnalysis contains the XREFs of a string.
 *
 * <p>As strings are only used as a source, they only contain the XREF_FROM set,
 * i.e. where the string is used.</p>
 */
public class StringAnalysis {

    private String value;
    private final String origValue;
    private final Set<XrefEntry> xrefFrom = new HashSet<>();

    public StringAnalysis(String value) {
        this.value = value;
        this.origValue = value;
    }

    public void addXrefFrom(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefFrom.add(new XrefEntry(classObj, methodObj, offset));
    }

    public Set<XrefEntry> getXrefFrom() {
        return xrefFrom;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public String getOrigValue() {
        return origValue;
    }

    public boolean isOverwritten() {
        return !origValue.equals(value);
    }

    @Override
    public String toString() {
        if (value.length() > 20) {
            return "<StringAnalysis '" + value.substring(0, 20) + "'...>";
        }
        return "<StringAnalysis '" + value + "'>";
    }

    /**
     * A single cross-reference entry: class + method + offset.
     */
    public static class XrefEntry {
        private final ClassAnalysis classObj;
        private final MethodAnalysis methodObj;
        private final int offset;

        public XrefEntry(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
            this.classObj = classObj;
            this.methodObj = methodObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public MethodAnalysis getMethodObj() { return methodObj; }
        public int getOffset() { return offset; }
    }
}
