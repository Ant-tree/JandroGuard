package com.jandroguard.core.dex;

import java.util.*;

/**
 * Represents an encoded_method in a DEX file's class_data_item.
 * Methods are encoded using index diffs, access flags, and code offset.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#encoded-method
 */
public class EncodedMethod {

    private final ClassManager cm;
    private final int offset;
    private final int methodIdxDiff;
    private final int accessFlags;
    private final int codeOff;

    private int methodIdx;

    // Lazily resolved
    private String className;
    private String name;
    private String descriptor;
    private String accessFlagsString;
    private boolean loaded;

    // Parsed code (set after DalvikCode parsing)
    private DalvikCode code;

    public EncodedMethod(DexReader reader, ClassManager cm) {
        this.cm = cm;
        this.offset = reader.position();
        this.methodIdxDiff = reader.readULEB128();
        this.accessFlags = reader.readULEB128();
        this.codeOff = reader.readULEB128();
        this.loaded = false;
    }

    /**
     * Adjust the absolute method index (accumulated from diffs).
     */
    public void adjustIdx(int previousIdx) {
        this.methodIdx = methodIdxDiff + previousIdx;
    }

    private void load() {
        if (loaded) return;

        MethodIdItem method = cm.getMethod(methodIdx);
        if (method != null) {
            this.className = method.getClassName();
            this.name = method.getName();
            this.descriptor = method.getDescriptor();
        } else {
            this.className = "UNKNOWN";
            this.name = "UNKNOWN";
            this.descriptor = "()V";
        }
        loaded = true;
    }

    // --- Getters ---

    public int getMethodIdxDiff() { return methodIdxDiff; }
    public int getMethodIdx() { return methodIdx; }
    public int getAccessFlags() { return accessFlags; }
    public int getCodeOff() { return codeOff; }

    public String getClassName() {
        if (!loaded) load();
        return className;
    }

    public String getName() {
        if (!loaded) load();
        return name;
    }

    /**
     * Rename this method (in-memory only).
     */
    public void setName(String newName) {
        if (!loaded) load();
        this.name = newName;
    }

    public String getDescriptor() {
        if (!loaded) load();
        return descriptor;
    }

    /**
     * Get the full method name: ClassName->MethodName Descriptor
     */
    public String getFullName() {
        return getClassName() + "->" + getName() + getDescriptor();
    }

    public String getAccessFlagsString() {
        if (accessFlagsString == null) {
            if (accessFlags == 0) {
                accessFlagsString = "";
            } else {
                accessFlagsString = AccessFlags.formatFlags(accessFlags);
                if (accessFlagsString.isEmpty()) {
                    accessFlagsString = String.format("0x%06x", accessFlags);
                }
            }
        }
        return accessFlagsString;
    }

    // --- Code ---

    public DalvikCode getCode() { return code; }
    public void setCode(DalvikCode code) { this.code = code; }

    /** The {@link ClassManager} that owns this method's pool indexes. */
    public ClassManager getClassManager() { return cm; }

    /**
     * Check if this method is abstract or native (no code body).
     */
    public boolean hasCode() {
        return codeOff != 0;
    }

    /**
     * Check if the method is static.
     */
    public boolean isStatic() {
        return (accessFlags & AccessFlags.ACC_STATIC) != 0;
    }

    /**
     * Check if the method is abstract.
     */
    public boolean isAbstract() {
        return (accessFlags & AccessFlags.ACC_ABSTRACT) != 0;
    }

    /**
     * Check if the method is native.
     */
    public boolean isNative() {
        return (accessFlags & AccessFlags.ACC_NATIVE) != 0;
    }

    /**
     * Check if the method is a constructor.
     */
    public boolean isConstructor() {
        return (accessFlags & AccessFlags.ACC_CONSTRUCTOR) != 0;
    }

    /**
     * Get method information including registers and parameters.
     */
    public Map<String, Object> getInformation() {
        if (code == null) return null;

        Map<String, Object> info = new LinkedHashMap<>();
        int registersSize = code.getRegistersSize();
        int insSize = code.getInsSize();

        // Local registers range
        int localRegStart = 0;
        int localRegEnd = registersSize - insSize - 1;
        if (localRegEnd < 0) localRegEnd = 0;
        info.put("registers", new int[]{localRegStart, localRegEnd});

        // Parse parameters from descriptor
        if (!loaded) load();

        List<int[]> params = new ArrayList<>();
        int paramRegister = registersSize - insSize;

        // If not static, first param register is 'this'
        if (!isStatic()) {
            params.add(new int[]{paramRegister, 0}); // 0 = this
            paramRegister++;
        }

        // TODO: parse descriptor for parameter types and registers
        info.put("params", params);

        // Return type
        if (descriptor != null && descriptor.contains(")")) {
            info.put("return", descriptor.substring(descriptor.lastIndexOf(')') + 1));
        }

        return info;
    }

    public int getOffset() { return offset; }

    /**
     * Get all instructions of this method.
     */
    public List<Instruction> getInstructions() {
        if (code == null) return Collections.emptyList();
        return code.getInstructions(cm);
    }

    /**
     * Get instructions indexed by their bytecode offset.
     */
    public Map<Integer, Instruction> getInstructionsIdx() {
        Map<Integer, Instruction> result = new LinkedHashMap<>();
        int idx = 0;
        for (Instruction ins : getInstructions()) {
            result.put(idx, ins);
            idx += ins.getLength();
        }
        return result;
    }

    @Override
    public String toString() {
        return String.format("%s->%s%s [%s]",
                getClassName(), getName(), getDescriptor(), getAccessFlagsString());
    }
}
