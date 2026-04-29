package com.jandroguard.core.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.dex.ClassDefItem;
import com.jandroguard.core.dex.EncodedField;
import com.jandroguard.core.dex.EncodedMethod;

import java.util.*;

/**
 * ClassAnalysis contains the XREFs from a given class.
 *
 * <p>It wraps either a {@link ClassDefItem} (internal) or an {@link ExternalClass}
 * and provides cross-reference tracking.</p>
 */
public class ClassAnalysis {

    private static final Logger logger = LoggerFactory.getLogger(ClassAnalysis.class);

    private final boolean external;
    private final ClassDefItem internalClass;
    private final ExternalClass externalClass;

    private final Map<Object, MethodAnalysis> methods = new LinkedHashMap<>();
    private final Map<EncodedField, FieldAnalysis> fields = new LinkedHashMap<>();

    private final Map<ClassAnalysis, Set<ClassXrefEntry>> xrefTo = new LinkedHashMap<>();
    private final Map<ClassAnalysis, Set<ClassXrefEntry>> xrefFrom = new LinkedHashMap<>();
    private final Set<MethodXrefEntry> xrefNewInstance = new HashSet<>();
    private final Set<MethodXrefEntry> xrefConstClass = new HashSet<>();

    /**
     * Create analysis for an internal class.
     */
    public ClassAnalysis(ClassDefItem classObj) {
        this.internalClass = classObj;
        this.externalClass = null;
        this.external = false;
        logger.info("Adding new ClassAnalysis: {}", classObj);
    }

    /**
     * Create analysis for an external class.
     */
    public ClassAnalysis(ExternalClass classObj) {
        this.internalClass = null;
        this.externalClass = classObj;
        this.external = true;
        logger.info("Adding new ClassAnalysis: {}", classObj);
    }

    // ---- Properties ----

    public String getName() {
        return external ? externalClass.getName() : internalClass.getName();
    }

    public boolean isExternal() {
        return external;
    }

    public ClassDefItem getVmClass() {
        return internalClass;
    }

    public ExternalClass getExternalClassObj() {
        return externalClass;
    }

    public List<String> getImplements() {
        if (external) return Collections.emptyList();
        return internalClass.getInterfaces();
    }

    public String getExtends() {
        if (external) return "Ljava/lang/Object;";
        return internalClass.getSuperclassName();
    }

    // ---- Android API detection ----

    public boolean isAndroidApi() {
        if (!external) return false;

        String[] apiCandidates = {
            "Landroid/", "Lcom/android/internal/util", "Ldalvik/",
            "Ljava/", "Ljavax/", "Lorg/apache/", "Lorg/json/",
            "Lorg/w3c/dom/", "Lorg/xml/sax", "Lorg/xmlpull/v1/", "Ljunit/"
        };

        String className = getName();
        for (String candidate : apiCandidates) {
            if (className.startsWith(candidate)) {
                return true;
            }
        }
        return false;
    }

    // ---- Methods ----

    public void addMethod(MethodAnalysis methodAnalysis) {
        if (methodAnalysis.isExternal()) {
            methods.put(methodAnalysis.getExternalMethod(), methodAnalysis);
            if (external) {
                externalClass.addMethod(methodAnalysis.getExternalMethod());
            }
        } else {
            methods.put(methodAnalysis.getMethod(), methodAnalysis);
        }
    }

    public Collection<MethodAnalysis> getMethods() {
        return methods.values();
    }

    public int getNbMethods() {
        return methods.size();
    }

    public MethodAnalysis getMethodAnalysis(EncodedMethod method) {
        return methods.get(method);
    }

    // ---- Fields ----

    public void addField(FieldAnalysis fieldAnalysis) {
        fields.put(fieldAnalysis.getField(), fieldAnalysis);
    }

    public Collection<FieldAnalysis> getFields() {
        return fields.values();
    }

    public FieldAnalysis getFieldAnalysis(EncodedField field) {
        return fields.get(field);
    }

    // ---- Field XREFs ----

    public void addFieldXrefRead(MethodAnalysis method, ClassAnalysis classObj,
                                  EncodedField field, int offset) {
        if (!fields.containsKey(field)) {
            fields.put(field, new FieldAnalysis(field));
        }
        fields.get(field).addXrefRead(classObj, method, offset);
    }

    public void addFieldXrefWrite(MethodAnalysis method, ClassAnalysis classObj,
                                   EncodedField field, int offset) {
        if (!fields.containsKey(field)) {
            fields.put(field, new FieldAnalysis(field));
        }
        fields.get(field).addXrefWrite(classObj, method, offset);
    }

    // ---- Method XREFs ----

    public void addMethodXrefTo(MethodAnalysis method1, ClassAnalysis classObj,
                                 MethodAnalysis method2, int offset) {
        if (method1.getMethod() != null && !methods.containsKey(method1.getMethod())) {
            addMethod(method1);
        }
        MethodAnalysis ma = methods.get(method1.isExternal() ? method1.getExternalMethod() : method1.getMethod());
        if (ma != null) {
            ma.addXrefTo(classObj, method2, offset);
        }
    }

    public void addMethodXrefFrom(MethodAnalysis method1, ClassAnalysis classObj,
                                   MethodAnalysis method2, int offset) {
        if (method1.getMethod() != null && !methods.containsKey(method1.getMethod())) {
            addMethod(method1);
        }
        MethodAnalysis ma = methods.get(method1.isExternal() ? method1.getExternalMethod() : method1.getMethod());
        if (ma != null) {
            ma.addXrefFrom(classObj, method2, offset);
        }
    }

    // ---- Class-level XREFs ----

    public void addXrefTo(RefType refKind, ClassAnalysis classObj,
                           MethodAnalysis methodObj, int offset) {
        xrefTo.computeIfAbsent(classObj, k -> new HashSet<>())
               .add(new ClassXrefEntry(refKind, methodObj, offset));
    }

    public void addXrefFrom(RefType refKind, ClassAnalysis classObj,
                              MethodAnalysis methodObj, int offset) {
        xrefFrom.computeIfAbsent(classObj, k -> new HashSet<>())
                 .add(new ClassXrefEntry(refKind, methodObj, offset));
    }

    public Map<ClassAnalysis, Set<ClassXrefEntry>> getXrefTo() {
        return xrefTo;
    }

    public Map<ClassAnalysis, Set<ClassXrefEntry>> getXrefFrom() {
        return xrefFrom;
    }

    // ---- Instance / const-class XREFs ----

    public void addXrefNewInstance(MethodAnalysis methodObj, int offset) {
        xrefNewInstance.add(new MethodXrefEntry(methodObj, offset));
    }

    public Set<MethodXrefEntry> getXrefNewInstance() {
        return xrefNewInstance;
    }

    public void addXrefConstClass(MethodAnalysis methodObj, int offset) {
        xrefConstClass.add(new MethodXrefEntry(methodObj, offset));
    }

    public Set<MethodXrefEntry> getXrefConstClass() {
        return xrefConstClass;
    }

    @Override
    public String toString() {
        return "<ClassAnalysis " + getName() + (external ? " EXTERNAL" : "") + ">";
    }

    // ---- XREF entry types ----

    public static class ClassXrefEntry {
        private final RefType refKind;
        private final MethodAnalysis method;
        private final int offset;

        public ClassXrefEntry(RefType refKind, MethodAnalysis method, int offset) {
            this.refKind = refKind;
            this.method = method;
            this.offset = offset;
        }

        public RefType getRefKind() { return refKind; }
        public MethodAnalysis getMethod() { return method; }
        public int getOffset() { return offset; }
    }

    public static class MethodXrefEntry {
        private final MethodAnalysis method;
        private final int offset;

        public MethodXrefEntry(MethodAnalysis method, int offset) {
            this.method = method;
            this.offset = offset;
        }

        public MethodAnalysis getMethod() { return method; }
        public int getOffset() { return offset; }
    }
}
