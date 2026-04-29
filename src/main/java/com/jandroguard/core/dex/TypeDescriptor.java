package com.jandroguard.core.dex;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * DEX Type Descriptors.
 * https://source.android.com/devices/tech/dalvik/dex-format#typedescriptor
 */
public final class TypeDescriptor {
    private static final Map<Character, String> DESCRIPTORS;

    static {
        Map<Character, String> map = new HashMap<>();
        map.put('V', "void");
        map.put('Z', "boolean");
        map.put('B', "byte");
        map.put('S', "short");
        map.put('C', "char");
        map.put('I', "int");
        map.put('J', "long");
        map.put('F', "float");
        map.put('D', "double");
        DESCRIPTORS = Collections.unmodifiableMap(map);
    }

    private TypeDescriptor() {}

    /**
     * Get the Java type name for a single-character type descriptor.
     * Returns null if the character is not a primitive type descriptor.
     */
    public static String getTypeName(char descriptor) {
        return DESCRIPTORS.get(descriptor);
    }

    /**
     * Check if the character is a primitive type descriptor.
     */
    public static boolean isPrimitive(char descriptor) {
        return DESCRIPTORS.containsKey(descriptor);
    }

    /**
     * Get all primitive type descriptor mappings.
     */
    public static Map<Character, String> getAll() {
        return DESCRIPTORS;
    }
}
