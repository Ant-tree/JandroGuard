package com.jandroguard.core.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;

import java.util.*;

/**
 * Analyzes a method in detail by wrapping an {@link EncodedMethod} and enhancing it
 * with basic blocks and cross-references.
 */
public class MethodAnalysis {

    private static final Logger logger = LoggerFactory.getLogger(MethodAnalysis.class);

    private final DEX vm;
    private final EncodedMethod method;
    private final ExternalMethod externalMethod;
    private final boolean external;

    private final BasicBlocks basicBlocks = new BasicBlocks();
    private final Exceptions exceptions = new Exceptions();

    // Cross-references
    private final Set<MethodXref> xrefTo = new HashSet<>();
    private final Set<MethodXref> xrefFrom = new HashSet<>();
    private final Set<FieldXref> xrefRead = new HashSet<>();
    private final Set<FieldXref> xrefWrite = new HashSet<>();
    private final Set<ClassXref> xrefNewInstance = new HashSet<>();
    private final Set<ClassXref> xrefConstClass = new HashSet<>();

    /**
     * Create a MethodAnalysis wrapping an EncodedMethod.
     */
    public MethodAnalysis(DEX vm, EncodedMethod method) {
        this.vm = vm;
        this.method = method;
        this.externalMethod = null;
        this.external = false;

        if (vm != null && method != null && method.getCodeOff() > 0) {
            createBasicBlocks();
        }
    }

    /**
     * Create a MethodAnalysis wrapping an ExternalMethod.
     */
    public MethodAnalysis(ExternalMethod externalMethod) {
        this.vm = null;
        this.method = null;
        this.externalMethod = externalMethod;
        this.external = true;
    }

    // ---- Properties ----

    public String getName() {
        return external ? externalMethod.getName() : method.getName();
    }

    public String getDescriptor() {
        return external ? externalMethod.getDescriptor() : method.getDescriptor();
    }

    public String getAccessFlagsString() {
        return external ? externalMethod.getAccessFlagsString() : method.getAccessFlagsString();
    }

    public String getClassName() {
        return external ? externalMethod.getClassName() : method.getClassName();
    }

    public String getFullName() {
        return external ? externalMethod.getFullName() : method.getFullName();
    }

    public boolean isExternal() {
        return external;
    }

    public EncodedMethod getMethod() {
        return method;
    }

    public ExternalMethod getExternalMethod() {
        return externalMethod;
    }

    public DEX getVm() {
        return vm;
    }

    public BasicBlocks getBasicBlocks() {
        return basicBlocks;
    }

    // ---- XREF: method calls ----

    public void addXrefTo(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefTo.add(new MethodXref(classObj, methodObj, offset));
    }

    public void addXrefFrom(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefFrom.add(new MethodXref(classObj, methodObj, offset));
    }

    public Set<MethodXref> getXrefTo() {
        return xrefTo;
    }

    public Set<MethodXref> getXrefFrom() {
        return xrefFrom;
    }

    // ---- XREF: field access ----

    public void addXrefRead(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
        xrefRead.add(new FieldXref(classObj, fieldObj, offset));
    }

    public void addXrefWrite(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
        xrefWrite.add(new FieldXref(classObj, fieldObj, offset));
    }

    public Set<FieldXref> getXrefRead() {
        return xrefRead;
    }

    public Set<FieldXref> getXrefWrite() {
        return xrefWrite;
    }

    // ---- XREF: class usage ----

    public void addXrefNewInstance(ClassAnalysis classObj, int offset) {
        xrefNewInstance.add(new ClassXref(classObj, offset));
    }

    public void addXrefConstClass(ClassAnalysis classObj, int offset) {
        xrefConstClass.add(new ClassXref(classObj, offset));
    }

    public Set<ClassXref> getXrefNewInstance() {
        return xrefNewInstance;
    }

    public Set<ClassXref> getXrefConstClass() {
        return xrefConstClass;
    }

    // ---- Android API detection ----

    public boolean isAndroidApi() {
        if (!isExternal()) return false;

        String[] apiCandidates = {
            "Landroid/", "Lcom/android/internal/util", "Ldalvik/",
            "Ljava/", "Ljavax/", "Lorg/apache/", "Lorg/json/",
            "Lorg/w3c/dom/", "Lorg/xml/sax", "Lorg/xmlpull/v1/", "Ljunit/"
        };

        String className = getClassName();
        for (String candidate : apiCandidates) {
            if (className.startsWith(candidate)) {
                return true;
            }
        }
        return false;
    }

    // ---- Basic block creation ----

    private void createBasicBlocks() {
        // Simplified basic block creation
        // Full implementation would parse instructions and split at branch points
        logger.debug("Creating basic blocks for method {}", getName());
    }

    @Override
    public String toString() {
        if (external) {
            return "<MethodAnalysis " + externalMethod + ">";
        }
        return "<MethodAnalysis " + method + ">";
    }

    // ---- XREF record types ----

    public static class MethodXref {
        private final ClassAnalysis classObj;
        private final MethodAnalysis methodObj;
        private final int offset;

        public MethodXref(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
            this.classObj = classObj;
            this.methodObj = methodObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public MethodAnalysis getMethodObj() { return methodObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MethodXref)) return false;
            MethodXref that = (MethodXref) o;
            return offset == that.offset && classObj == that.classObj && methodObj == that.methodObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj),
                    System.identityHashCode(methodObj), offset);
        }
    }

    public static class FieldXref {
        private final ClassAnalysis classObj;
        private final FieldAnalysis fieldObj;
        private final int offset;

        public FieldXref(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
            this.classObj = classObj;
            this.fieldObj = fieldObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public FieldAnalysis getFieldObj() { return fieldObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FieldXref)) return false;
            FieldXref that = (FieldXref) o;
            return offset == that.offset && classObj == that.classObj && fieldObj == that.fieldObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj),
                    System.identityHashCode(fieldObj), offset);
        }
    }

    public static class ClassXref {
        private final ClassAnalysis classObj;
        private final int offset;

        public ClassXref(ClassAnalysis classObj, int offset) {
            this.classObj = classObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ClassXref)) return false;
            ClassXref that = (ClassXref) o;
            return offset == that.offset && classObj == that.classObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj), offset);
        }
    }
}
