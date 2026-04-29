package com.jandroguard.core.dex;

import java.util.*;

/**
 * Enumeration used for DEX map_items.
 * https://source.android.com/devices/tech/dalvik/dex-format#type-codes
 */
public enum TypeMapItem {
    HEADER_ITEM(0x0000),
    STRING_ID_ITEM(0x0001),
    TYPE_ID_ITEM(0x0002),
    PROTO_ID_ITEM(0x0003),
    FIELD_ID_ITEM(0x0004),
    METHOD_ID_ITEM(0x0005),
    CLASS_DEF_ITEM(0x0006),
    CALL_SITE_ITEM(0x0007),
    METHOD_HANDLE_ITEM(0x0008),
    MAP_LIST(0x1000),
    TYPE_LIST(0x1001),
    ANNOTATION_SET_REF_LIST(0x1002),
    ANNOTATION_SET_ITEM(0x1003),
    CLASS_DATA_ITEM(0x2000),
    CODE_ITEM(0x2001),
    STRING_DATA_ITEM(0x2002),
    DEBUG_INFO_ITEM(0x2003),
    ANNOTATION_ITEM(0x2004),
    ENCODED_ARRAY_ITEM(0x2005),
    ANNOTATIONS_DIRECTORY_ITEM(0x2006),
    HIDDENAPI_CLASS_DATA_ITEM(0xF000);

    private final int value;

    TypeMapItem(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }

    public static TypeMapItem fromValue(int value) {
        for (TypeMapItem t : values()) {
            if (t.value == value) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unknown TypeMapItem value: 0x" + Integer.toHexString(value));
    }

    /**
     * Returns the dependency graph for DEX map items.
     */
    private static LinkedHashMap<TypeMapItem, Set<TypeMapItem>> getDependencies() {
        LinkedHashMap<TypeMapItem, Set<TypeMapItem>> deps = new LinkedHashMap<>();

        deps.put(HEADER_ITEM, new HashSet<>());
        deps.put(STRING_ID_ITEM, new HashSet<>(Set.of(STRING_DATA_ITEM)));
        deps.put(TYPE_ID_ITEM, new HashSet<>(Set.of(STRING_ID_ITEM)));
        deps.put(PROTO_ID_ITEM, new HashSet<>(Set.of(STRING_ID_ITEM, TYPE_ID_ITEM, TYPE_LIST)));
        deps.put(FIELD_ID_ITEM, new HashSet<>(Set.of(STRING_ID_ITEM, TYPE_ID_ITEM)));
        deps.put(METHOD_ID_ITEM, new HashSet<>(Set.of(STRING_ID_ITEM, TYPE_ID_ITEM, PROTO_ID_ITEM)));
        deps.put(CLASS_DEF_ITEM, new HashSet<>(Set.of(
                TYPE_ID_ITEM, TYPE_LIST, STRING_ID_ITEM, DEBUG_INFO_ITEM,
                ANNOTATIONS_DIRECTORY_ITEM, CLASS_DATA_ITEM, ENCODED_ARRAY_ITEM)));
        deps.put(CALL_SITE_ITEM, new HashSet<>(Set.of(METHOD_HANDLE_ITEM, STRING_ID_ITEM, METHOD_ID_ITEM)));
        deps.put(METHOD_HANDLE_ITEM, new HashSet<>(Set.of(FIELD_ID_ITEM, METHOD_ID_ITEM)));
        deps.put(MAP_LIST, new HashSet<>());
        deps.put(TYPE_LIST, new HashSet<>(Set.of(TYPE_ID_ITEM)));
        deps.put(ANNOTATION_SET_REF_LIST, new HashSet<>(Set.of(ANNOTATION_SET_ITEM)));
        deps.put(ANNOTATION_SET_ITEM, new HashSet<>(Set.of(ANNOTATION_ITEM)));
        deps.put(CLASS_DATA_ITEM, new HashSet<>(Set.of(FIELD_ID_ITEM, METHOD_ID_ITEM)));
        deps.put(CODE_ITEM, new HashSet<>(Set.of(DEBUG_INFO_ITEM, TYPE_ID_ITEM)));
        deps.put(STRING_DATA_ITEM, new HashSet<>());
        deps.put(DEBUG_INFO_ITEM, new HashSet<>(Set.of(STRING_ID_ITEM, TYPE_ID_ITEM)));
        deps.put(ANNOTATION_ITEM, new HashSet<>(Set.of(
                PROTO_ID_ITEM, STRING_ID_ITEM, TYPE_ID_ITEM, FIELD_ID_ITEM, METHOD_ID_ITEM)));
        deps.put(ENCODED_ARRAY_ITEM, new HashSet<>(Set.of(
                PROTO_ID_ITEM, STRING_ID_ITEM, TYPE_ID_ITEM, FIELD_ID_ITEM, METHOD_ID_ITEM)));
        deps.put(ANNOTATIONS_DIRECTORY_ITEM, new HashSet<>(Set.of(
                FIELD_ID_ITEM, METHOD_ID_ITEM, ANNOTATION_SET_ITEM)));
        deps.put(HIDDENAPI_CLASS_DATA_ITEM, new HashSet<>());

        return deps;
    }

    /**
     * Determine the topological load order based on dependencies.
     * Returns a map from TypeMapItem to its load order index.
     */
    public static Map<TypeMapItem, Integer> determineLoadOrder() {
        LinkedHashMap<TypeMapItem, Set<TypeMapItem>> dependencies = getDependencies();
        Map<TypeMapItem, Integer> ordered = new LinkedHashMap<>();

        while (!dependencies.isEmpty()) {
            TypeMapItem foundNext = null;
            for (Map.Entry<TypeMapItem, Set<TypeMapItem>> entry : dependencies.entrySet()) {
                if (entry.getValue().isEmpty()) {
                    foundNext = entry.getKey();
                    break;
                }
            }

            if (foundNext == null) {
                throw new IllegalStateException("Recursive loading dependency detected");
            }

            ordered.put(foundNext, ordered.size());
            dependencies.remove(foundNext);

            for (Set<TypeMapItem> unloaded : dependencies.values()) {
                unloaded.remove(foundNext);
            }
        }

        return ordered;
    }
}
