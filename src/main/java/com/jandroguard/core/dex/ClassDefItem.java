package com.jandroguard.core.dex;

import java.util.Collections;
import java.util.List;

/**
 * Represents a class_def_item in the DEX file.
 * Defines a single class with its metadata, fields, and methods.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#class-def-item
 */
public class ClassDefItem {

    private int offset;

    // Raw fields from DEX
    private int classIdx;
    private int accessFlags;
    private int superclassIdx;
    private int interfacesOff;
    private int sourceFileIdx;
    private int annotationsOff;
    private int classDataOff;
    private int staticValuesOff;

    // Resolved references
    private final ClassManager cm;
    private ClassDataItem classDataItem;
    private AnnotationsDirectoryItem annotationsDirectoryItem;

    // Cached names
    private String name;
    private String superclassName;
    private String accessFlagsString;

    public ClassDefItem(DexReader reader, ClassManager cm) {
        this.cm = cm;
        this.offset = reader.position();

        this.classIdx = reader.readInt();
        this.accessFlags = reader.readInt();
        this.superclassIdx = reader.readInt();
        this.interfacesOff = reader.readInt();
        this.sourceFileIdx = reader.readInt();
        this.annotationsOff = reader.readInt();
        this.classDataOff = reader.readInt();
        this.staticValuesOff = reader.readInt();
    }

    /**
     * Load the class data (fields and methods) if present.  Also
     * dispatches the class's {@code static_values_off} encoded array
     * (when present) onto the parsed static fields so consumers like
     * the dad/ writer can emit {@code = <constant>} initialisers –
     * the array is parallel to the static fields in field-index order
     * and may be SHORTER than the static-field count (trailing fields
     * with type-default values are omitted by the DEX format).
     */
    public void loadClassData() {
        if (classDataOff != 0 && classDataItem == null) {
            DexReader reader = cm.getReader();
            int saved = reader.position();
            reader.seek(classDataOff);
            classDataItem = new ClassDataItem(reader, cm);
            reader.seek(saved);

            if (staticValuesOff != 0) {
                EncodedArrayItem staticValues =
                        EncodedArrayItem.readAt(reader, cm, staticValuesOff);
                if (staticValues != null) {
                    List<EncodedField> sfs = classDataItem.getStaticFields();
                    int n = Math.min(sfs.size(), staticValues.size());
                    for (int i = 0; i < n; i++) {
                        sfs.get(i).setInitValue(staticValues.getValues().get(i));
                    }
                }
            }
        }
    }

    // --- Name resolution ---

    public String getName() {
        if (name == null) {
            name = cm.getType(classIdx);
        }
        return name;
    }

    /**
     * Rename this class (in-memory only).
     */
    public void setName(String newName) {
        this.name = newName;
    }

    public String getSuperclassName() {
        if (superclassName == null) {
            if (superclassIdx == DexConstants.NO_INDEX || superclassIdx < 0) {
                superclassName = "";
            } else {
                superclassName = cm.getType(superclassIdx);
            }
        }
        return superclassName;
    }

    public String getSourceFile() {
        if (sourceFileIdx == DexConstants.NO_INDEX || sourceFileIdx < 0) {
            return "";
        }
        return cm.getString(sourceFileIdx);
    }

    /**
     * Get the list of implemented interfaces.
     */
    public List<String> getInterfaces() {
        if (interfacesOff == 0) return Collections.emptyList();
        TypeList tl = cm.getTypeList(interfacesOff);
        if (tl == null) return Collections.emptyList();
        return tl.getTypeStrings(cm);
    }

    // --- Class data access ---

    public ClassDataItem getClassData() {
        if (classDataItem == null) {
            loadClassData();
        }
        return classDataItem;
    }

    /**
     * Load and parse the annotations directory if present.
     */
    private void loadAnnotationsDirectory() {
        if (annotationsOff != 0 && annotationsDirectoryItem == null) {
            DexReader reader = cm.getReader();
            int saved = reader.position();
            reader.seek(annotationsOff);
            annotationsDirectoryItem = new AnnotationsDirectoryItem(reader, cm);
            reader.seek(saved);
        }
    }

    /**
     * Get the list of class-level annotation type names.
     *
     * @return list of annotation type names (e.g. "Landroid/support/annotation/RequiresApi;")
     */
    public List<String> getAnnotations() {
        loadAnnotationsDirectory();
        if (annotationsDirectoryItem == null) {
            return Collections.emptyList();
        }
        return annotationsDirectoryItem.getClassAnnotations(cm.getReader());
    }

    /**
     * Get all methods of this class.
     */
    public List<EncodedMethod> getMethods() {
        ClassDataItem data = getClassData();
        return data != null ? data.getMethods() : Collections.emptyList();
    }

    /**
     * Get all fields of this class.
     */
    public List<EncodedField> getFields() {
        ClassDataItem data = getClassData();
        return data != null ? data.getFields() : Collections.emptyList();
    }

    // --- Raw field getters ---

    public int getClassIdx() { return classIdx; }
    public int getAccessFlags() { return accessFlags; }
    public int getSuperclassIdx() { return superclassIdx; }
    public int getInterfacesOff() { return interfacesOff; }
    public int getSourceFileIdx() { return sourceFileIdx; }
    public int getAnnotationsOff() { return annotationsOff; }
    public int getClassDataOff() { return classDataOff; }
    public int getStaticValuesOff() { return staticValuesOff; }

    public String getAccessFlagsString() {
        if (accessFlagsString == null) {
            accessFlagsString = AccessFlags.formatFlags(accessFlags);
        }
        return accessFlagsString;
    }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    public static final int ITEM_SIZE = 32;

    @Override
    public String toString() {
        return String.format("ClassDefItem[%s extends %s, flags=%s]",
                getName(), getSuperclassName(), getAccessFlagsString());
    }
}
