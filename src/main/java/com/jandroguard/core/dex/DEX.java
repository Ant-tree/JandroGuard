package com.jandroguard.core.dex;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Main DEX file parser and container.
 * This is the primary entry point for parsing Android DEX files.
 *
 * Usage:
 * <pre>
 *   byte[] data = Files.readAllBytes(Path.of("classes.dex"));
 *   DEX dex = new DEX(data);
 *   for (ClassDefItem cls : dex.getClasses()) {
 *       System.out.println(cls.getName());
 *   }
 * </pre>
 */
public class DEX {

    private static final Logger logger = LoggerFactory.getLogger(DEX.class);

    private final byte[] raw;
    private final DexReader reader;
    private final ClassManager cm;

    private HeaderItem header;
    private ClassDefItem[] classDefs;

    // Caches
    private Map<String, ClassDefItem> classNameCache;
    private List<String> classNames;

    /**
     * Parse a DEX file from raw bytes.
     *
     * @param raw the DEX file content
     * @throws IllegalArgumentException if the file is not a valid DEX
     */
    public DEX(byte[] raw) {
        this.raw = raw;
        this.reader = new DexReader(raw);
        this.cm = new ClassManager(reader);

        load();
    }

    /**
     * Load and parse the DEX file structure.
     */
    private void load() {
        // 1. Parse header
        reader.seek(0);
        this.header = new HeaderItem(reader);
        logger.debug("Parsed DEX header: {}", header);

        // 2. Parse string ID table
        StringIdItem[] stringIds = new StringIdItem[header.getStringIdsSize()];
        reader.seek(header.getStringIdsOff());
        for (int i = 0; i < stringIds.length; i++) {
            stringIds[i] = new StringIdItem(reader);
        }
        cm.setStringIds(stringIds);

        // 3. Parse string data items
        StringDataItem[] stringDataItems = new StringDataItem[stringIds.length];
        for (int i = 0; i < stringIds.length; i++) {
            reader.seek(stringIds[i].getStringDataOff());
            stringDataItems[i] = new StringDataItem(reader);
        }
        cm.setStringDataItems(stringDataItems);

        // 4. Parse type ID table
        TypeIdItem[] typeIds = new TypeIdItem[header.getTypeIdsSize()];
        reader.seek(header.getTypeIdsOff());
        for (int i = 0; i < typeIds.length; i++) {
            typeIds[i] = new TypeIdItem(reader);
        }
        cm.setTypeIds(typeIds);

        // 5. Parse proto ID table
        ProtoIdItem[] protoIds = new ProtoIdItem[header.getProtoIdsSize()];
        reader.seek(header.getProtoIdsOff());
        for (int i = 0; i < protoIds.length; i++) {
            protoIds[i] = new ProtoIdItem(reader);
        }
        cm.setProtoIds(protoIds);

        // 6. Parse field ID table
        FieldIdItem[] fieldIds = new FieldIdItem[header.getFieldIdsSize()];
        reader.seek(header.getFieldIdsOff());
        for (int i = 0; i < fieldIds.length; i++) {
            fieldIds[i] = new FieldIdItem(reader);
        }
        cm.setFieldIds(fieldIds);

        // 7. Parse method ID table
        MethodIdItem[] methodIds = new MethodIdItem[header.getMethodIdsSize()];
        reader.seek(header.getMethodIdsOff());
        for (int i = 0; i < methodIds.length; i++) {
            methodIds[i] = new MethodIdItem(reader);
        }
        cm.setMethodIds(methodIds);

        // 8. Resolve cross-references
        cm.resolveAll();

        // 9. Parse class definitions
        classDefs = new ClassDefItem[header.getClassDefsSize()];
        reader.seek(header.getClassDefsOff());
        for (int i = 0; i < classDefs.length; i++) {
            classDefs[i] = new ClassDefItem(reader, cm);
        }

        // 10. Load class data for each class
        for (ClassDefItem cd : classDefs) {
            cd.loadClassData();
        }

        // 11. Load code items for methods
        loadCodeItems();

        logger.info("Loaded DEX: {} strings, {} types, {} protos, {} fields, {} methods, {} classes",
                stringIds.length, typeIds.length, protoIds.length,
                fieldIds.length, methodIds.length, classDefs.length);
    }

    /**
     * Load DalvikCode for all methods that have code.
     */
    private void loadCodeItems() {
        for (ClassDefItem cd : classDefs) {
            ClassDataItem data = cd.getClassData();
            if (data == null) continue;

            for (EncodedMethod m : data.getMethods()) {
                if (m.getCodeOff() != 0) {
                    try {
                        reader.seek(m.getCodeOff());
                        DalvikCode code = new DalvikCode(reader, cm);
                        m.setCode(code);
                    } catch (Exception e) {
                        logger.warn("Failed to parse code for method at offset 0x{}: {}",
                                Integer.toHexString(m.getCodeOff()), e.getMessage());
                    }
                }
            }
        }
    }

    // --- Public API ---

    /**
     * Get the DEX version number (e.g., 35, 37, 38, 39).
     */
    public int getVersion() {
        return header.getDexVersion();
    }

    /**
     * Get the parsed header.
     */
    public HeaderItem getHeader() {
        return header;
    }

    /**
     * Get the ClassManager for low-level access.
     */
    public ClassManager getClassManager() {
        return cm;
    }

    /**
     * Get all class definitions.
     */
    public ClassDefItem[] getClasses() {
        return classDefs;
    }

    /**
     * Get the number of classes.
     */
    public int getClassCount() {
        return classDefs.length;
    }

    /**
     * Get a class by its fully qualified name (e.g., "Ljava/lang/Object;").
     */
    public ClassDefItem getClass(String name) {
        if (classNameCache == null) {
            classNameCache = new HashMap<>(classDefs.length);
            for (ClassDefItem cd : classDefs) {
                classNameCache.put(cd.getName(), cd);
            }
        }
        return classNameCache.get(name);
    }

    /**
     * Get all class names.
     */
    public List<String> getClassNames() {
        if (classNames == null) {
            classNames = new ArrayList<>(classDefs.length);
            for (ClassDefItem cd : classDefs) {
                classNames.add(cd.getName());
            }
        }
        return classNames;
    }

    /**
     * Get all methods across all classes.
     */
    public List<EncodedMethod> getAllMethods() {
        List<EncodedMethod> all = new ArrayList<>();
        for (ClassDefItem cd : classDefs) {
            all.addAll(cd.getMethods());
        }
        return all;
    }

    /**
     * Get all fields across all classes.
     */
    public List<EncodedField> getAllFields() {
        List<EncodedField> all = new ArrayList<>();
        for (ClassDefItem cd : classDefs) {
            all.addAll(cd.getFields());
        }
        return all;
    }

    /**
     * Get all strings in the DEX string pool.
     */
    public List<String> getStrings() {
        List<String> strings = new ArrayList<>(cm.getStringCount());
        for (int i = 0; i < cm.getStringCount(); i++) {
            strings.add(cm.getString(i));
        }
        return strings;
    }

    /**
     * Look up a string by index from the class manager.
     */
    public String getString(int idx) {
        return cm.getString(idx);
    }

    /**
     * Look up a type by index from the class manager.
     */
    public String getType(int idx) {
        return cm.getType(idx);
    }

    /**
     * Get the raw DEX bytes.
     */
    public byte[] getRaw() {
        return raw;
    }

    /**
     * Get the format type string.
     */
    public String getFormatType() {
        return "DEX";
    }

    // ---- Convenience methods for Analysis ----

    /**
     * Get the type name by type index (alias for getType).
     */
    public String getCmType(int idx) {
        return cm.getType(idx);
    }

    /**
     * Get method info [className, methodName, descriptor] by method index.
     */
    public String[] getCmMethod(int idx) {
        MethodIdItem m = cm.getMethod(idx);
        if (m == null) return null;
        return new String[]{
            m.getClassName() != null ? m.getClassName() : cm.getType(m.getClassIdx()),
            m.getName() != null ? m.getName() : cm.getString(m.getNameIdx()),
            m.getDescriptor() != null ? m.getDescriptor() : ""
        };
    }

    /**
     * Get string by index (alias for getString).
     */
    public String getCmString(int idx) {
        return cm.getString(idx);
    }

    /**
     * Get an EncodedField by field index.
     * Searches all classes for the matching field.
     */
    public EncodedField getEncodedFieldByIdx(int idx) {
        FieldIdItem fieldId = cm.getField(idx);
        if (fieldId == null) return null;
        String className = cm.getType(fieldId.getClassIdx());

        for (ClassDefItem cls : classDefs) {
            if (cls.getName().equals(className)) {
                ClassDataItem data = cls.getClassData();
                if (data == null) continue;
                for (EncodedField f : data.getStaticFields()) {
                    if (f.getName().equals(cm.getString(fieldId.getNameIdx()))) {
                        return f;
                    }
                }
                for (EncodedField f : data.getInstanceFields()) {
                    if (f.getName().equals(cm.getString(fieldId.getNameIdx()))) {
                        return f;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Search for encoded methods whose name matches the given regex pattern.
     *
     * @param namePattern regex pattern to match against method names
     * @return list of matching EncodedMethod objects
     */
    public List<EncodedMethod> getEncodedMethod(String namePattern) {
        java.util.regex.Pattern pat = java.util.regex.Pattern.compile(namePattern);
        List<EncodedMethod> result = new java.util.ArrayList<>();
        for (EncodedMethod m : getAllMethods()) {
            if (pat.matcher(m.getName()).matches()) {
                result.add(m);
            }
        }
        return result;
    }

    /**
     * Search for encoded fields whose name matches the given regex pattern.
     *
     * @param namePattern regex pattern to match against field names
     * @return list of matching EncodedField objects
     */
    public List<EncodedField> getEncodedField(String namePattern) {
        java.util.regex.Pattern pat = java.util.regex.Pattern.compile(namePattern);
        List<EncodedField> result = new java.util.ArrayList<>();
        for (EncodedField f : getAllFields()) {
            if (pat.matcher(f.getName()).matches()) {
                result.add(f);
            }
        }
        return result;
    }

    @Override
    public String toString() {
        return String.format("DEX[version=%d, classes=%d, methods=%d, fields=%d, strings=%d]",
                getVersion(), classDefs.length,
                cm.getMethodCount(), cm.getFieldCount(), cm.getStringCount());
    }
}
