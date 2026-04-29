package com.jandroguard.core.analysis;

import com.jandroguard.core.dex.EncodedField;

import java.util.HashSet;
import java.util.Set;

/**
 * FieldAnalysis contains the XREFs for a class field.
 *
 * <p>Instead of XREF_FROM/XREF_TO, this object has methods for READ and WRITE
 * access to the field.</p>
 */
public class FieldAnalysis {

    private final EncodedField field;
    private final Set<FieldXrefEntry> xrefRead = new HashSet<>();
    private final Set<FieldXrefEntry> xrefWrite = new HashSet<>();

    public FieldAnalysis(EncodedField field) {
        this.field = field;
    }

    public String getName() {
        return field.getName();
    }

    public void addXrefRead(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefRead.add(new FieldXrefEntry(classObj, methodObj, offset));
    }

    public void addXrefWrite(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefWrite.add(new FieldXrefEntry(classObj, methodObj, offset));
    }

    public Set<FieldXrefEntry> getXrefRead() {
        return xrefRead;
    }

    public Set<FieldXrefEntry> getXrefWrite() {
        return xrefWrite;
    }

    public EncodedField getField() {
        return field;
    }

    @Override
    public String toString() {
        return "<FieldAnalysis " + field.getClassName() + "->" + field.getName() + ">";
    }

    /**
     * A single field cross-reference: class + method + offset.
     */
    public static class FieldXrefEntry {
        private final ClassAnalysis classObj;
        private final MethodAnalysis methodObj;
        private final int offset;

        public FieldXrefEntry(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
            this.classObj = classObj;
            this.methodObj = methodObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public MethodAnalysis getMethodObj() { return methodObj; }
        public int getOffset() { return offset; }
    }
}
