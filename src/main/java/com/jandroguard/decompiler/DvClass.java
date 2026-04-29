package com.jandroguard.decompiler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.reflect.Field;
import java.util.*;
import java.util.stream.Collectors;

/**
 * DvClass represents a decompiled class from androguard ClassDefItem.
 * Manages decompilation of all methods in a class and aggregates source code output.
 */
public class DvClass {
    private static final Logger logger = LoggerFactory.getLogger(DvClass.class);

    // Class metadata
    private String packageName;
    private String name;
    private String thisclass;
    private String superclass;
    private String prototype;

    // References
    private Object vma;  // Analysis object

    // Class members
    private List<Object> methods;
    private List<Object> fields;
    private List<String> interfaces;
    private List<String> access;

    // Output
    private List<String> code;
    private Map<String, Object> classAst;
    private boolean inner;

    /**
     * Initialize DvClass from androguard ClassDefItem.
     */
    public DvClass(Object dvclass, Object vma) {
        this.vma = vma;
        this.methods = new ArrayList<>();
        this.fields = new ArrayList<>();
        this.interfaces = new ArrayList<>();
        this.access = new ArrayList<>();
        this.code = new ArrayList<>();
        this.classAst = new HashMap<>();

        extractClassMetadata(dvclass);
        buildClassPrototype();
    }

    /**
     * Extract class metadata from ClassDefItem via reflection.
     */
    private void extractClassMetadata(Object dvclass) {
        try {
            // Extract basic class info
            this.name = getFieldValue(dvclass, "name", String.class);
            this.thisclass = getFieldValue(dvclass, "thisclass", String.class);
            this.superclass = getFieldValue(dvclass, "superclass", String.class);

            // Split package and class name
            if (name != null && name.contains(".")) {
                int lastDot = name.lastIndexOf('.');
                this.packageName = name.substring(0, lastDot);
                String simpleName = name.substring(lastDot + 1);
                this.name = simpleName;
            } else {
                this.packageName = "";
                if (name == null) {
                    this.name = "UnknownClass";
                }
            }

            // Extract access flags
            Integer accessFlags = getFieldValue(dvclass, "accessFlags", Integer.class);
            if (accessFlags != null) {
                this.access = parseAccessFlags(accessFlags);
            }

            // Extract interfaces
            Object interfacesList = getFieldValue(dvclass, "interfaces", Object.class);
            if (interfacesList != null) {
                this.interfaces = castToList(interfacesList);
            }

            // Extract methods
            Object methodsList = getFieldValue(dvclass, "methods", Object.class);
            if (methodsList != null) {
                this.methods = castToListObject(methodsList);
            }

            // Extract fields
            Object fieldsList = getFieldValue(dvclass, "fields", Object.class);
            if (fieldsList != null) {
                this.fields = castToListObject(fieldsList);
            }

            // Detect if inner class
            this.inner = name != null && name.contains("$");

            logger.debug("Extracted class: {}.{} with {} methods and {} fields",
                packageName, name, methods.size(), fields.size());
        } catch (Exception e) {
            logger.warn("Failed to extract class metadata via reflection", e);
        }
    }

    /**
     * Build class prototype string (e.g., "public class Foo extends Bar").
     */
    private void buildClassPrototype() {
        StringBuilder sb = new StringBuilder();

        // Access modifiers
        for (String acc : access) {
            sb.append(acc).append(" ");
        }

        // Class keyword
        if (inner) {
            sb.append("static class ");
        } else {
            sb.append("class ");
        }

        // Class name
        sb.append(name);

        // Superclass
        if (superclass != null && !"java/lang/Object".equals(superclass)) {
            String superName = extractClassName(superclass);
            sb.append(" extends ").append(superName);
        }

        // Interfaces
        if (!interfaces.isEmpty()) {
            sb.append(" implements ");
            sb.append(interfaces.stream()
                .map(this::extractClassName)
                .collect(Collectors.joining(", ")));
        }

        this.prototype = sb.toString();
        logger.debug("Built class prototype: {}", prototype);
    }

    /**
     * Decompile a specific method by index.
     */
    public void processMethod(int num, boolean doAST) {
        if (num < 0 || num >= methods.size()) {
            logger.warn("Method index {} out of range", num);
            return;
        }

        try {
            Object methodObj = methods.get(num);
            DvMethod dvMethod = new DvMethod(methodObj);
            dvMethod.process(doAST);

            if (doAST) {
                String methodKey = "method_" + num;
                classAst.put(methodKey, dvMethod.getAst());
            } else {
                code.add(dvMethod.getSource());
            }

            logger.debug("Processed method {} in class {}.{}", num, packageName, name);
        } catch (Exception e) {
            logger.error("Failed to process method {} in class {}.{}",
                num, packageName, name, e);
        }
    }

    /**
     * Decompile all methods in the class.
     */
    public void process(boolean doAST) {
        try {
            logger.info("Decompiling class: {}.{}", packageName, name);

            // Decompile each method
            for (int i = 0; i < methods.size(); i++) {
                processMethod(i, doAST);
            }

            // Build class-level AST or source
            if (doAST) {
                buildClassAst();
            } else {
                buildClassSource();
            }

            logger.info("Successfully decompiled class: {}.{}", packageName, name);
        } catch (Exception e) {
            logger.error("Failed to decompile class: {}.{}", packageName, name, e);
            throw new RuntimeException("Class decompilation failed", e);
        }
    }

    /**
     * Build complete class AST from method ASTs.
     */
    private void buildClassAst() {
        classAst.put("package", packageName);
        classAst.put("class", name);
        classAst.put("prototype", prototype);
        classAst.put("superclass", superclass);
        classAst.put("interfaces", interfaces);
        classAst.put("access", access);
        classAst.put("inner", inner);
        classAst.put("methods", new ArrayList<>(classAst.values()).stream()
            .filter(v -> v instanceof Map)
            .collect(Collectors.toList()));
    }

    /**
     * Build complete class source code.
     */
    private void buildClassSource() {
        StringBuilder sb = new StringBuilder();

        // Package declaration
        if (packageName != null && !packageName.isEmpty()) {
            sb.append("package ").append(packageName).append(";\n\n");
        }

        // Class declaration
        sb.append(prototype).append(" {\n\n");

        // Method implementations
        for (String methodSource : code) {
            sb.append(methodSource).append("\n\n");
        }

        sb.append("}\n");
        code.clear();
        code.add(sb.toString());
    }

    /**
     * Get the class-level AST.
     */
    public Map<String, Object> getAst() {
        return new HashMap<>(classAst);
    }

    /**
     * Get the complete decompiled class source code.
     */
    public String getSource() {
        if (!code.isEmpty()) {
            return code.get(0);
        }
        return "";
    }

    /**
     * Get extended source with metadata tuples.
     */
    public List<Object[]> getSourceExt() {
        List<Object[]> result = new ArrayList<>();

        // Class info tuple
        result.add(new Object[]{
            "class", name, packageName, prototype
        });

        // Method source tuples
        for (int i = 0; i < code.size(); i++) {
            result.add(new Object[]{
                "method", i, code.get(i)
            });
        }

        return result;
    }

    /**
     * Print the decompiled source to stdout.
     */
    public void showSource() {
        System.out.println(getSource());
    }

    // ============ Helper Methods ============

    /**
     * Extract field value from object via reflection.
     */
    @SuppressWarnings("unchecked")
    private <T> T getFieldValue(Object obj, String fieldName, Class<T> type) throws Exception {
        Field field = findField(obj.getClass(), fieldName);
        if (field != null) {
            field.setAccessible(true);
            return (T) field.get(obj);
        }
        return null;
    }

    /**
     * Find field by name, checking superclasses.
     */
    private Field findField(Class<?> clazz, String fieldName) {
        while (clazz != null) {
            try {
                return clazz.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    /**
     * Parse access flags integer to list of flag names.
     */
    private List<String> parseAccessFlags(int flags) {
        List<String> result = new ArrayList<>();
        if ((flags & 0x0001) != 0) result.add("public");
        if ((flags & 0x0002) != 0) result.add("private");
        if ((flags & 0x0004) != 0) result.add("protected");
        if ((flags & 0x0008) != 0) result.add("static");
        if ((flags & 0x0010) != 0) result.add("final");
        if ((flags & 0x0200) != 0) result.add("interface");
        if ((flags & 0x0400) != 0) result.add("abstract");
        if ((flags & 0x1000) != 0) result.add("synthetic");
        if ((flags & 0x4000) != 0) result.add("enum");
        return result;
    }

    /**
     * Extract simple class name from descriptor (e.g., "Ljava/lang/Object;" -> "Object").
     */
    private String extractClassName(String descriptor) {
        if (descriptor == null) {
            return "Object";
        }
        // Remove array brackets
        descriptor = descriptor.replaceAll("\\[", "");
        // Remove leading 'L' and trailing ';'
        if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
            descriptor = descriptor.substring(1, descriptor.length() - 1);
        }
        // Get last component after '/'
        int lastSlash = descriptor.lastIndexOf('/');
        if (lastSlash >= 0) {
            descriptor = descriptor.substring(lastSlash + 1);
        }
        return descriptor;
    }

    /**
     * Cast object to List<String>.
     */
    @SuppressWarnings("unchecked")
    private List<String> castToList(Object obj) {
        if (obj instanceof List) {
            return (List<String>) obj;
        }
        return new ArrayList<>();
    }

    /**
     * Cast object to List<Object>.
     */
    @SuppressWarnings("unchecked")
    private List<Object> castToListObject(Object obj) {
        if (obj instanceof List) {
            return (List<Object>) obj;
        }
        return new ArrayList<>();
    }

    // ============ Accessors ============

    public String getPackageName() {
        return packageName;
    }

    public String getName() {
        return name;
    }

    public String getPrototype() {
        return prototype;
    }

    public List<String> getInterfaces() {
        return new ArrayList<>(interfaces);
    }

    public String getSuperclass() {
        return superclass;
    }

    public List<Object> getMethods() {
        return new ArrayList<>(methods);
    }

    public List<Object> getFields() {
        return new ArrayList<>(fields);
    }

    public boolean isInner() {
        return inner;
    }
}
