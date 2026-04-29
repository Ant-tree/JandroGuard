package com.jandroguard.core.dex;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for TypeMapItem load order (topological sort of DEX item dependencies).
 * Ported from AndroGuard test_loadorder.py.
 */
@DisplayName("TypeMapItem Load Order Tests")
class TypeMapItemTest {

    @Test
    @DisplayName("Load order respects all dependencies")
    void testLoadOrder() {
        Map<TypeMapItem, Integer> loadOrder = TypeMapItem.determineLoadOrder();

        // Sort items by their load order
        List<TypeMapItem> ordered = new ArrayList<>(loadOrder.keySet());
        ordered.sort(Comparator.comparingInt(loadOrder::get));

        // Get dependencies via reflection or re-derive them
        // We verify: for each item, all its dependencies must appear earlier in the order
        LinkedHashMap<TypeMapItem, Set<TypeMapItem>> dependencies = getDependencies();

        Set<TypeMapItem> treated = new LinkedHashSet<>();
        for (TypeMapItem item : ordered) {
            Set<TypeMapItem> deps = dependencies.getOrDefault(item, Collections.emptySet());
            for (TypeMapItem dep : deps) {
                assertTrue(treated.contains(dep),
                        item + " loaded before its dependency " + dep);
            }
            treated.add(item);
        }
    }

    @Test
    @DisplayName("All TypeMapItem values are present in load order")
    void testAllItemsPresent() {
        Map<TypeMapItem, Integer> loadOrder = TypeMapItem.determineLoadOrder();
        for (TypeMapItem item : TypeMapItem.values()) {
            assertTrue(loadOrder.containsKey(item),
                    item + " is missing from load order");
        }
    }

    @Test
    @DisplayName("Load order indices are unique and sequential")
    void testUniqueSequentialOrder() {
        Map<TypeMapItem, Integer> loadOrder = TypeMapItem.determineLoadOrder();
        Set<Integer> indices = new HashSet<>(loadOrder.values());
        assertEquals(loadOrder.size(), indices.size(), "Load order indices should be unique");

        int max = Collections.max(indices);
        assertEquals(loadOrder.size() - 1, max, "Load order should be 0-based sequential");
    }

    /**
     * Re-derive the dependency graph for validation.
     * This mirrors TypeMapItem.getDependencies() which is private.
     */
    private LinkedHashMap<TypeMapItem, Set<TypeMapItem>> getDependencies() {
        LinkedHashMap<TypeMapItem, Set<TypeMapItem>> deps = new LinkedHashMap<>();

        deps.put(TypeMapItem.HEADER_ITEM, new HashSet<>());
        deps.put(TypeMapItem.STRING_ID_ITEM, new HashSet<>(Set.of(TypeMapItem.STRING_DATA_ITEM)));
        deps.put(TypeMapItem.TYPE_ID_ITEM, new HashSet<>(Set.of(TypeMapItem.STRING_ID_ITEM)));
        deps.put(TypeMapItem.PROTO_ID_ITEM, new HashSet<>(Set.of(
                TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM, TypeMapItem.TYPE_LIST)));
        deps.put(TypeMapItem.FIELD_ID_ITEM, new HashSet<>(Set.of(
                TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM)));
        deps.put(TypeMapItem.METHOD_ID_ITEM, new HashSet<>(Set.of(
                TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM, TypeMapItem.PROTO_ID_ITEM)));
        deps.put(TypeMapItem.CLASS_DEF_ITEM, new HashSet<>(Set.of(
                TypeMapItem.TYPE_ID_ITEM, TypeMapItem.TYPE_LIST, TypeMapItem.STRING_ID_ITEM,
                TypeMapItem.DEBUG_INFO_ITEM, TypeMapItem.ANNOTATIONS_DIRECTORY_ITEM,
                TypeMapItem.CLASS_DATA_ITEM, TypeMapItem.ENCODED_ARRAY_ITEM)));
        deps.put(TypeMapItem.CALL_SITE_ITEM, new HashSet<>(Set.of(
                TypeMapItem.METHOD_HANDLE_ITEM, TypeMapItem.STRING_ID_ITEM, TypeMapItem.METHOD_ID_ITEM)));
        deps.put(TypeMapItem.METHOD_HANDLE_ITEM, new HashSet<>(Set.of(
                TypeMapItem.FIELD_ID_ITEM, TypeMapItem.METHOD_ID_ITEM)));
        deps.put(TypeMapItem.MAP_LIST, new HashSet<>());
        deps.put(TypeMapItem.TYPE_LIST, new HashSet<>(Set.of(TypeMapItem.TYPE_ID_ITEM)));
        deps.put(TypeMapItem.ANNOTATION_SET_REF_LIST, new HashSet<>(Set.of(TypeMapItem.ANNOTATION_SET_ITEM)));
        deps.put(TypeMapItem.ANNOTATION_SET_ITEM, new HashSet<>(Set.of(TypeMapItem.ANNOTATION_ITEM)));
        deps.put(TypeMapItem.CLASS_DATA_ITEM, new HashSet<>(Set.of(
                TypeMapItem.FIELD_ID_ITEM, TypeMapItem.METHOD_ID_ITEM)));
        deps.put(TypeMapItem.CODE_ITEM, new HashSet<>(Set.of(
                TypeMapItem.DEBUG_INFO_ITEM, TypeMapItem.TYPE_ID_ITEM)));
        deps.put(TypeMapItem.STRING_DATA_ITEM, new HashSet<>());
        deps.put(TypeMapItem.DEBUG_INFO_ITEM, new HashSet<>(Set.of(
                TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM)));
        deps.put(TypeMapItem.ANNOTATION_ITEM, new HashSet<>(Set.of(
                TypeMapItem.PROTO_ID_ITEM, TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM,
                TypeMapItem.FIELD_ID_ITEM, TypeMapItem.METHOD_ID_ITEM)));
        deps.put(TypeMapItem.ENCODED_ARRAY_ITEM, new HashSet<>(Set.of(
                TypeMapItem.PROTO_ID_ITEM, TypeMapItem.STRING_ID_ITEM, TypeMapItem.TYPE_ID_ITEM,
                TypeMapItem.FIELD_ID_ITEM, TypeMapItem.METHOD_ID_ITEM)));
        deps.put(TypeMapItem.ANNOTATIONS_DIRECTORY_ITEM, new HashSet<>(Set.of(
                TypeMapItem.FIELD_ID_ITEM, TypeMapItem.METHOD_ID_ITEM, TypeMapItem.ANNOTATION_SET_ITEM)));
        deps.put(TypeMapItem.HIDDENAPI_CLASS_DATA_ITEM, new HashSet<>());

        return deps;
    }
}
