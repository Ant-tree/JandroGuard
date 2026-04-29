package com.jandroguard.core.dex;

import java.util.HashMap;
import java.util.Map;

/**
 * Complete Dalvik opcode table.
 * Maps opcode values to instruction format, name, and optional Kind.
 *
 * Converted from DALVIK_OPCODES_FORMAT in androguard/core/dex/__init__.py.
 */
public final class DalvikOpcodes {

    private DalvikOpcodes() {}

    /**
     * Instruction format types.
     * The naming follows the Dalvik spec: first digit = 16-bit code units,
     * second digit = max registers, letter = extra data type.
     */
    public enum Format {
        F10x(2), F12x(2), F11n(2), F11x(2), F10t(2),
        F20t(4), F20bc(4), F22x(4), F21t(4), F21s(4), F21h(4), F21c(4),
        F23x(4),
        F22t(4), F22s(4), F22c(4), F22cs(4), F22b(4),
        F30t(6), F32x(6), F31i(6), F31t(6), F31c(6),
        F35c(6), F35mi(6), F35ms(6), F3rc(6), F3rmi(6), F3rms(6),
        F45cc(8), F4rcc(8),
        F51l(10),
        F41c(8), F40sc(8), F52c(10), F5rc(10),
        F00x(0); // unused / invalid

        /** Length in bytes */
        public final int length;
        Format(int length) { this.length = length; }
    }

    /**
     * An opcode definition.
     */
    public static class OpcodeInfo {
        public final int opcode;
        public final String name;
        public final Format format;
        public final Kind kind; // null if no kind reference

        public OpcodeInfo(int opcode, String name, Format format, Kind kind) {
            this.opcode = opcode;
            this.name = name;
            this.format = format;
            this.kind = kind;
        }
    }

    private static final Map<Integer, OpcodeInfo> OPCODES = new HashMap<>(300);
    private static final Map<Integer, OpcodeInfo> PAYLOAD_OPCODES = new HashMap<>(4);

    static {
        // Register all opcodes
        reg(0x00, "nop", Format.F10x);
        reg(0x01, "move", Format.F12x);
        reg(0x02, "move/from16", Format.F22x);
        reg(0x03, "move/16", Format.F32x);
        reg(0x04, "move-wide", Format.F12x);
        reg(0x05, "move-wide/from16", Format.F22x);
        reg(0x06, "move-wide/16", Format.F32x);
        reg(0x07, "move-object", Format.F12x);
        reg(0x08, "move-object/from16", Format.F22x);
        reg(0x09, "move-object/16", Format.F32x);
        reg(0x0A, "move-result", Format.F11x);
        reg(0x0B, "move-result-wide", Format.F11x);
        reg(0x0C, "move-result-object", Format.F11x);
        reg(0x0D, "move-exception", Format.F11x);
        reg(0x0E, "return-void", Format.F10x);
        reg(0x0F, "return", Format.F11x);
        reg(0x10, "return-wide", Format.F11x);
        reg(0x11, "return-object", Format.F11x);
        reg(0x12, "const/4", Format.F11n);
        reg(0x13, "const/16", Format.F21s);
        reg(0x14, "const", Format.F31i);
        reg(0x15, "const/high16", Format.F21h);
        reg(0x16, "const-wide/16", Format.F21s);
        reg(0x17, "const-wide/32", Format.F31i);
        reg(0x18, "const-wide", Format.F51l);
        reg(0x19, "const-wide/high16", Format.F21h);
        reg(0x1A, "const-string", Format.F21c, Kind.STRING);
        reg(0x1B, "const-string/jumbo", Format.F31c, Kind.STRING);
        reg(0x1C, "const-class", Format.F21c, Kind.TYPE);
        reg(0x1D, "monitor-enter", Format.F11x);
        reg(0x1E, "monitor-exit", Format.F11x);
        reg(0x1F, "check-cast", Format.F21c, Kind.TYPE);
        reg(0x20, "instance-of", Format.F22c, Kind.TYPE);
        reg(0x21, "array-length", Format.F12x);
        reg(0x22, "new-instance", Format.F21c, Kind.TYPE);
        reg(0x23, "new-array", Format.F22c, Kind.TYPE);
        reg(0x24, "filled-new-array", Format.F35c, Kind.TYPE);
        reg(0x25, "filled-new-array/range", Format.F3rc, Kind.TYPE);
        reg(0x26, "fill-array-data", Format.F31t);
        reg(0x27, "throw", Format.F11x);
        reg(0x28, "goto", Format.F10t);
        reg(0x29, "goto/16", Format.F20t);
        reg(0x2A, "goto/32", Format.F30t);
        reg(0x2B, "packed-switch", Format.F31t);
        reg(0x2C, "sparse-switch", Format.F31t);
        reg(0x2D, "cmpl-float", Format.F23x);
        reg(0x2E, "cmpg-float", Format.F23x);
        reg(0x2F, "cmpl-double", Format.F23x);
        reg(0x30, "cmpg-double", Format.F23x);
        reg(0x31, "cmp-long", Format.F23x);
        reg(0x32, "if-eq", Format.F22t);
        reg(0x33, "if-ne", Format.F22t);
        reg(0x34, "if-lt", Format.F22t);
        reg(0x35, "if-ge", Format.F22t);
        reg(0x36, "if-gt", Format.F22t);
        reg(0x37, "if-le", Format.F22t);
        reg(0x38, "if-eqz", Format.F21t);
        reg(0x39, "if-nez", Format.F21t);
        reg(0x3A, "if-ltz", Format.F21t);
        reg(0x3B, "if-gez", Format.F21t);
        reg(0x3C, "if-gtz", Format.F21t);
        reg(0x3D, "if-lez", Format.F21t);
        // unused 0x3E-0x43
        for (int i = 0x3E; i <= 0x43; i++) reg(i, "unused", Format.F00x);
        // aget/aput
        reg(0x44, "aget", Format.F23x);
        reg(0x45, "aget-wide", Format.F23x);
        reg(0x46, "aget-object", Format.F23x);
        reg(0x47, "aget-boolean", Format.F23x);
        reg(0x48, "aget-byte", Format.F23x);
        reg(0x49, "aget-char", Format.F23x);
        reg(0x4A, "aget-short", Format.F23x);
        reg(0x4B, "aput", Format.F23x);
        reg(0x4C, "aput-wide", Format.F23x);
        reg(0x4D, "aput-object", Format.F23x);
        reg(0x4E, "aput-boolean", Format.F23x);
        reg(0x4F, "aput-byte", Format.F23x);
        reg(0x50, "aput-char", Format.F23x);
        reg(0x51, "aput-short", Format.F23x);
        // iget/iput
        for (int i = 0; i < 7; i++) reg(0x52 + i, "iget" + fieldSuffix(i), Format.F22c, Kind.FIELD);
        for (int i = 0; i < 7; i++) reg(0x59 + i, "iput" + fieldSuffix(i), Format.F22c, Kind.FIELD);
        // sget/sput
        for (int i = 0; i < 7; i++) reg(0x60 + i, "sget" + fieldSuffix(i), Format.F21c, Kind.FIELD);
        for (int i = 0; i < 7; i++) reg(0x67 + i, "sput" + fieldSuffix(i), Format.F21c, Kind.FIELD);
        // invoke
        reg(0x6E, "invoke-virtual", Format.F35c, Kind.METH);
        reg(0x6F, "invoke-super", Format.F35c, Kind.METH);
        reg(0x70, "invoke-direct", Format.F35c, Kind.METH);
        reg(0x71, "invoke-static", Format.F35c, Kind.METH);
        reg(0x72, "invoke-interface", Format.F35c, Kind.METH);
        reg(0x73, "unused", Format.F00x);
        reg(0x74, "invoke-virtual/range", Format.F3rc, Kind.METH);
        reg(0x75, "invoke-super/range", Format.F3rc, Kind.METH);
        reg(0x76, "invoke-direct/range", Format.F3rc, Kind.METH);
        reg(0x77, "invoke-static/range", Format.F3rc, Kind.METH);
        reg(0x78, "invoke-interface/range", Format.F3rc, Kind.METH);
        reg(0x79, "unused", Format.F00x);
        reg(0x7A, "unused", Format.F00x);
        // unary ops
        reg(0x7B, "neg-int", Format.F12x);
        reg(0x7C, "not-int", Format.F12x);
        reg(0x7D, "neg-long", Format.F12x);
        reg(0x7E, "not-long", Format.F12x);
        reg(0x7F, "neg-float", Format.F12x);
        reg(0x80, "neg-double", Format.F12x);
        // conversions
        String[] convNames = {"int-to-long","int-to-float","int-to-double",
                "long-to-int","long-to-float","long-to-double",
                "float-to-int","float-to-long","float-to-double",
                "double-to-int","double-to-long","double-to-float",
                "int-to-byte","int-to-char","int-to-short"};
        for (int i = 0; i < convNames.length; i++) reg(0x81 + i, convNames[i], Format.F12x);
        // binary ops 3-register
        String[] binOps = {"add-int","sub-int","mul-int","div-int","rem-int",
                "and-int","or-int","xor-int","shl-int","shr-int","ushr-int",
                "add-long","sub-long","mul-long","div-long","rem-long",
                "and-long","or-long","xor-long","shl-long","shr-long","ushr-long",
                "add-float","sub-float","mul-float","div-float","rem-float",
                "add-double","sub-double","mul-double","div-double","rem-double"};
        for (int i = 0; i < binOps.length; i++) reg(0x90 + i, binOps[i], Format.F23x);
        // binary ops 2addr
        for (int i = 0; i < binOps.length; i++) reg(0xB0 + i, binOps[i] + "/2addr", Format.F12x);
        // lit16
        String[] lit16 = {"add-int/lit16","rsub-int","mul-int/lit16","div-int/lit16",
                "rem-int/lit16","and-int/lit16","or-int/lit16","xor-int/lit16"};
        for (int i = 0; i < lit16.length; i++) reg(0xD0 + i, lit16[i], Format.F22s);
        // lit8
        String[] lit8 = {"add-int/lit8","rsub-int/lit8","mul-int/lit8","div-int/lit8",
                "rem-int/lit8","and-int/lit8","or-int/lit8","xor-int/lit8",
                "shl-int/lit8","shr-int/lit8","ushr-int/lit8"};
        for (int i = 0; i < lit8.length; i++) reg(0xD8 + i, lit8[i], Format.F22b);
        // unused 0xE3-0xF9
        for (int i = 0xE3; i <= 0xF9; i++) reg(i, "unused", Format.F00x);
        // DEX 038+
        reg(0xFA, "invoke-polymorphic", Format.F45cc, Kind.METH_PROTO);
        reg(0xFB, "invoke-polymorphic/range", Format.F4rcc, Kind.METH_PROTO);
        reg(0xFC, "invoke-custom", Format.F35c, Kind.CALL_SITE);
        reg(0xFD, "invoke-custom/range", Format.F3rc, Kind.CALL_SITE);
        reg(0xFE, "const-method-handle", Format.F21c, Kind.METH);
        reg(0xFF, "const-method-type", Format.F21c, Kind.PROTO);

        // Payload pseudo-opcodes
        PAYLOAD_OPCODES.put(0x0100, new OpcodeInfo(0x0100, "packed-switch-payload", Format.F00x, null));
        PAYLOAD_OPCODES.put(0x0200, new OpcodeInfo(0x0200, "sparse-switch-payload", Format.F00x, null));
        PAYLOAD_OPCODES.put(0x0300, new OpcodeInfo(0x0300, "fill-array-data-payload", Format.F00x, null));
    }

    private static String fieldSuffix(int i) {
        switch (i) {
            case 0:
                return "";
            case 1:
                return "-wide";
            case 2:
                return "-object";
            case 3:
                return "-boolean";
            case 4:
                return "-byte";
            case 5:
                return "-char";
            case 6:
                return "-short";
            default:
                return "";
        }
    }

    private static void reg(int opcode, String name, Format format) {
        OPCODES.put(opcode, new OpcodeInfo(opcode, name, format, null));
    }

    private static void reg(int opcode, String name, Format format, Kind kind) {
        OPCODES.put(opcode, new OpcodeInfo(opcode, name, format, kind));
    }

    /**
     * Get the opcode info for a standard opcode (0x00-0xFF).
     */
    public static OpcodeInfo get(int opcode) {
        return OPCODES.get(opcode);
    }

    /**
     * Get the opcode info for a payload pseudo-opcode.
     */
    public static OpcodeInfo getPayload(int opcode) {
        return PAYLOAD_OPCODES.get(opcode);
    }

    /**
     * Check if the opcode is a valid standard opcode.
     */
    public static boolean isValid(int opcode) {
        OpcodeInfo info = OPCODES.get(opcode);
        return info != null && info.format != Format.F00x;
    }
}
