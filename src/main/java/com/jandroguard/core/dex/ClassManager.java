package com.jandroguard.core.dex;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Central manager for all DEX file elements.
 * Provides indexed access to strings, types, protos, fields, methods, and classes.
 *
 * Converted from androguard ClassManager.
 */
public class ClassManager {

    private static final Logger logger = LoggerFactory.getLogger(ClassManager.class);

    private final DexReader reader;

    // Pools parsed from the DEX file
    private StringIdItem[] stringIds;
    private StringDataItem[] stringDataItems;
    private TypeIdItem[] typeIds;
    private ProtoIdItem[] protoIds;
    private FieldIdItem[] fieldIds;
    private MethodIdItem[] methodIds;

    // Caches
    private final Map<Integer, TypeList> typeListCache = new HashMap<>();
    private final Map<Integer, String> stringCache = new HashMap<>();
    private final Map<Integer, String> typeCache = new HashMap<>();

    public ClassManager(DexReader reader) {
        this.reader = reader;
    }

    // --- Pool setters (called during DEX loading) ---

    public void setStringIds(StringIdItem[] stringIds) {
        this.stringIds = stringIds;
    }

    public void setStringDataItems(StringDataItem[] items) {
        this.stringDataItems = items;
    }

    /**
     * Get all StringDataItems (one per string_id_item).  Useful when the
     * caller needs the raw MUTF-8 byte sequence for each string, which is
     * the only representation that survives MUTF-8 decoder differences
     * across implementations (notably the Python {@code mutf8} module's
     * supplementary-codepoint bug).
     */
    public StringDataItem[] getStringDataItems() {
        return stringDataItems;
    }

    public void setTypeIds(TypeIdItem[] typeIds) {
        this.typeIds = typeIds;
    }

    public void setProtoIds(ProtoIdItem[] protoIds) {
        this.protoIds = protoIds;
    }

    public void setFieldIds(FieldIdItem[] fieldIds) {
        this.fieldIds = fieldIds;
    }

    public void setMethodIds(MethodIdItem[] methodIds) {
        this.methodIds = methodIds;
    }

    // --- String access ---

    /**
     * Get a string by its string_ids index.
     */
    public String getString(int idx) {
        if (idx < 0 || stringIds == null || idx >= stringIds.length) {
            return "";
        }
        String cached = stringCache.get(idx);
        if (cached != null) return cached;

        if (stringDataItems != null && idx < stringDataItems.length) {
            String s = stringDataItems[idx].getString();
            stringCache.put(idx, s);
            return s;
        }

        // Fallback: read from offset
        int off = stringIds[idx].getStringDataOff();
        int savedPos = reader.position();
        reader.seek(off);
        StringDataItem sdi = new StringDataItem(reader);
        reader.seek(savedPos);
        String s = sdi.getString();
        stringCache.put(idx, s);
        return s;
    }

    /**
     * Get the raw string by index (same as getString for Java).
     */
    public String getRawString(int idx) {
        return getString(idx);
    }

    // --- Type access ---

    /**
     * Get a type descriptor string by its type_ids index.
     */
    public String getType(int idx) {
        if (idx < 0 || typeIds == null || idx >= typeIds.length) {
            return "UNKNOWN_TYPE";
        }
        String cached = typeCache.get(idx);
        if (cached != null) return cached;

        String t = getString(typeIds[idx].getDescriptorIdx());
        typeCache.put(idx, t);
        return t;
    }

    // --- Proto access ---

    /**
     * Get the raw ProtoIdItem by index.
     */
    public ProtoIdItem getProtoRaw(int idx) {
        if (idx < 0 || protoIds == null || idx >= protoIds.length) {
            return null;
        }
        return protoIds[idx];
    }

    /**
     * Get the parameter types string for a proto, concatenated.
     */
    public String getProtoParamsString(int idx) {
        ProtoIdItem proto = getProtoRaw(idx);
        if (proto == null || proto.getParametersOff() == 0) {
            return "";
        }
        TypeList typeList = getTypeList(proto.getParametersOff());
        if (typeList == null) return "";
        return typeList.toDescriptorString(this);
    }

    /**
     * Get the parameter types as a list of strings.
     */
    public List<String> getProtoParams(int idx) {
        ProtoIdItem proto = getProtoRaw(idx);
        if (proto == null || proto.getParametersOff() == 0) {
            return Collections.emptyList();
        }
        TypeList typeList = getTypeList(proto.getParametersOff());
        if (typeList == null) return Collections.emptyList();
        return typeList.getTypeStrings(this);
    }

    // --- Field access ---

    /**
     * Get a FieldIdItem by index.
     */
    public FieldIdItem getField(int idx) {
        if (idx < 0 || fieldIds == null || idx >= fieldIds.length) {
            return null;
        }
        return fieldIds[idx];
    }

    // --- Method access ---

    /**
     * Get a MethodIdItem by index.
     */
    public MethodIdItem getMethod(int idx) {
        if (idx < 0 || methodIds == null || idx >= methodIds.length) {
            return null;
        }
        return methodIds[idx];
    }

    // --- TypeList access ---

    /**
     * Get or parse a TypeList at the given offset.
     */
    public TypeList getTypeList(int offset) {
        if (offset == 0) return null;

        TypeList cached = typeListCache.get(offset);
        if (cached != null) return cached;

        int savedPos = reader.position();
        reader.seek(offset);
        TypeList tl = new TypeList(reader);
        reader.seek(savedPos);
        typeListCache.put(offset, tl);
        return tl;
    }

    // --- Pool sizes ---

    public int getStringCount() { return stringIds != null ? stringIds.length : 0; }
    public int getTypeCount() { return typeIds != null ? typeIds.length : 0; }
    public int getProtoCount() { return protoIds != null ? protoIds.length : 0; }
    public int getFieldCount() { return fieldIds != null ? fieldIds.length : 0; }
    public int getMethodCount() { return methodIds != null ? methodIds.length : 0; }

    /**
     * Get the underlying reader.
     */
    public DexReader getReader() { return reader; }

    /**
     * Resolve all cross-references after all pools are loaded.
     */
    public void resolveAll() {
        if (fieldIds != null) {
            for (FieldIdItem f : fieldIds) {
                f.resolve(this);
            }
        }
        if (methodIds != null) {
            for (MethodIdItem m : methodIds) {
                m.resolve(this);
            }
        }
    }
}
