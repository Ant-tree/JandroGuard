package com.jandroguard.core.analysis;

/**
 * Stores the opcodes for the type of usage in an XREF.
 *
 * Used in {@link ClassAnalysis} to store the type of reference to the class.
 */
public enum RefType {

    REF_NEW_INSTANCE(0x22),
    REF_CLASS_USAGE(0x1C),
    INVOKE_VIRTUAL(0x6E),
    INVOKE_SUPER(0x6F),
    INVOKE_DIRECT(0x70),
    INVOKE_STATIC(0x71),
    INVOKE_INTERFACE(0x72),
    INVOKE_VIRTUAL_RANGE(0x74),
    INVOKE_SUPER_RANGE(0x75),
    INVOKE_DIRECT_RANGE(0x76),
    INVOKE_STATIC_RANGE(0x77),
    INVOKE_INTERFACE_RANGE(0x78);

    private final int opcode;

    RefType(int opcode) {
        this.opcode = opcode;
    }

    public int getOpcode() {
        return opcode;
    }

    /**
     * Look up a RefType by its opcode value.
     *
     * @param opcode the Dalvik opcode
     * @return the corresponding RefType
     * @throws IllegalArgumentException if the opcode does not match any RefType
     */
    public static RefType fromOpcode(int opcode) {
        for (RefType rt : values()) {
            if (rt.opcode == opcode) {
                return rt;
            }
        }
        throw new IllegalArgumentException("Unknown RefType opcode: 0x" + Integer.toHexString(opcode));
    }
}
