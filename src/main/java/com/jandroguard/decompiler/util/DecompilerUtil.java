package com.jandroguard.decompiler.util;

import com.jandroguard.decompiler.node.Node;

import java.util.*;

/**
 * Utility functions for the decompiler.
 * Type descriptor parsing, access flag formatting, and graph utilities.
 */
public final class DecompilerUtil {

    private DecompilerUtil() {}

    // Java type descriptors
    private static final Map<Character, String> TYPE_DESCRIPTOR = Map.of(
        'V', "void",
        'Z', "boolean",
        'B', "byte",
        'S', "short",
        'C', "char",
        'I', "int",
        'J', "long",
        'F', "float",
        'D', "double"
    );

    // Access flag mappings
    private static final Map<Integer, String> ACCESS_FLAGS_CLASSES = new LinkedHashMap<>();
    private static final Map<Integer, String> ACCESS_FLAGS_FIELDS = new LinkedHashMap<>();
    private static final Map<Integer, String> ACCESS_FLAGS_METHODS = new LinkedHashMap<>();

    static {
        ACCESS_FLAGS_CLASSES.put(0x0001, "public");
        ACCESS_FLAGS_CLASSES.put(0x0010, "final");
        ACCESS_FLAGS_CLASSES.put(0x0020, "super");
        ACCESS_FLAGS_CLASSES.put(0x0200, "interface");
        ACCESS_FLAGS_CLASSES.put(0x0400, "abstract");
        ACCESS_FLAGS_CLASSES.put(0x1000, "synthetic");
        ACCESS_FLAGS_CLASSES.put(0x2000, "annotation");
        ACCESS_FLAGS_CLASSES.put(0x4000, "enum");

        ACCESS_FLAGS_FIELDS.put(0x0001, "public");
        ACCESS_FLAGS_FIELDS.put(0x0002, "private");
        ACCESS_FLAGS_FIELDS.put(0x0004, "protected");
        ACCESS_FLAGS_FIELDS.put(0x0008, "static");
        ACCESS_FLAGS_FIELDS.put(0x0010, "final");
        ACCESS_FLAGS_FIELDS.put(0x0040, "volatile");
        ACCESS_FLAGS_FIELDS.put(0x0080, "transient");
        ACCESS_FLAGS_FIELDS.put(0x1000, "synthetic");
        ACCESS_FLAGS_FIELDS.put(0x4000, "enum");

        ACCESS_FLAGS_METHODS.put(0x0001, "public");
        ACCESS_FLAGS_METHODS.put(0x0002, "private");
        ACCESS_FLAGS_METHODS.put(0x0004, "protected");
        ACCESS_FLAGS_METHODS.put(0x0008, "static");
        ACCESS_FLAGS_METHODS.put(0x0010, "final");
        ACCESS_FLAGS_METHODS.put(0x0020, "synchronized");
        ACCESS_FLAGS_METHODS.put(0x0040, "bridge");
        ACCESS_FLAGS_METHODS.put(0x0080, "varargs");
        ACCESS_FLAGS_METHODS.put(0x0100, "native");
        ACCESS_FLAGS_METHODS.put(0x0400, "abstract");
        ACCESS_FLAGS_METHODS.put(0x0800, "strictfp");
        ACCESS_FLAGS_METHODS.put(0x1000, "synthetic");
        ACCESS_FLAGS_METHODS.put(0x10000, "constructor");
        ACCESS_FLAGS_METHODS.put(0x20000, "declared_synchronized");
    }

    /**
     * Convert a Dalvik type descriptor to a Java type name.
     */
    public static String getType(String typeDesc) {
        if (typeDesc == null || typeDesc.isEmpty()) return "void";

        int arrayDim = 0;
        int idx = 0;
        while (idx < typeDesc.length() && typeDesc.charAt(idx) == '[') {
            arrayDim++;
            idx++;
        }

        String baseType;
        if (idx < typeDesc.length()) {
            char c = typeDesc.charAt(idx);
            if (TYPE_DESCRIPTOR.containsKey(c)) {
                baseType = TYPE_DESCRIPTOR.get(c);
            } else if (c == 'L') {
                // Object type: Lcom/example/Foo; -> com.example.Foo
                int end = typeDesc.indexOf(';', idx);
                if (end > 0) {
                    baseType = typeDesc.substring(idx + 1, end).replace('/', '.');
                } else {
                    baseType = typeDesc.substring(idx + 1).replace('/', '.');
                }
            } else {
                baseType = typeDesc.substring(idx);
            }
        } else {
            baseType = "void";
        }

        StringBuilder sb = new StringBuilder(baseType);
        for (int i = 0; i < arrayDim; i++) {
            sb.append("[]");
        }
        return sb.toString();
    }

    /**
     * Parse parameter types from a method descriptor.
     */
    public static List<String> getParamsType(String descriptor) {
        List<String> params = new ArrayList<>();
        if (descriptor == null || !descriptor.startsWith("(")) return params;

        int idx = 1;
        int end = descriptor.indexOf(')');
        if (end < 0) end = descriptor.length();

        while (idx < end) {
            int arrayDim = 0;
            while (idx < end && descriptor.charAt(idx) == '[') {
                arrayDim++;
                idx++;
            }
            if (idx >= end) break;

            char c = descriptor.charAt(idx);
            String type;
            if (c == 'L') {
                int semi = descriptor.indexOf(';', idx);
                if (semi < 0) break;
                type = descriptor.substring(idx, semi + 1);
                idx = semi + 1;
            } else {
                type = String.valueOf(c);
                idx++;
            }

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arrayDim; i++) sb.append('[');
            sb.append(type);
            params.add(getType(sb.toString()));
        }
        return params;
    }

    /**
     * Get the size (in register slots) of a type.
     */
    public static int getTypeSize(String typeDesc) {
        if (typeDesc == null || typeDesc.isEmpty()) return 1;
        char first = typeDesc.charAt(0);
        // Array references are always single-slot regardless of element type
        if (first == '[') return 1;
        return (first == 'J' || first == 'D') ? 2 : 1;
    }

    /**
     * Get access flags string for a class.
     */
    public static String getAccessClass(int flags) {
        return getAccessString(flags, ACCESS_FLAGS_CLASSES);
    }

    /**
     * Get access flags string for a method.
     */
    public static String getAccessMethod(int flags) {
        return getAccessString(flags, ACCESS_FLAGS_METHODS);
    }

    /**
     * Get access flags string for a field.
     */
    public static String getAccessField(int flags) {
        return getAccessString(flags, ACCESS_FLAGS_FIELDS);
    }

    private static String getAccessString(int flags, Map<Integer, String> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, String> entry : map.entrySet()) {
            if ((flags & entry.getKey()) != 0) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(entry.getValue());
            }
        }
        return sb.toString();
    }

    /**
     * Build a path from start to end in a dominator tree.
     */
    public static List<Node> buildPath(Map<Node, Node> dominators, Node start, Node end) {
        List<Node> path = new ArrayList<>();
        Node current = start;
        while (current != null && !current.equals(end)) {
            path.add(current);
            current = dominators.get(current);
        }
        if (current != null) path.add(current);
        return path;
    }

    /**
     * Find common dominator of two nodes.
     */
    public static Node commonDom(Map<Node, Node> dominators, Node a, Node b) {
        Set<Node> pathA = new LinkedHashSet<>();
        Node cur = a;
        while (cur != null) {
            pathA.add(cur);
            cur = dominators.get(cur);
        }
        cur = b;
        while (cur != null) {
            if (pathA.contains(cur)) return cur;
            cur = dominators.get(cur);
        }
        return null;
    }
}
