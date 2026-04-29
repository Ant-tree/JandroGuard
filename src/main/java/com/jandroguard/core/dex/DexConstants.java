package com.jandroguard.core.dex;

/**
 * Constants used in DEX file parsing.
 * Converted from androguard/core/dex/__init__.py constants section.
 */
public final class DexConstants {

    private DexConstants() {}

    // --- DEX file magic values ---
    public static final byte[] DEX_FILE_MAGIC_35 = {0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00};
    public static final byte[] DEX_FILE_MAGIC_36 = {0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x36, 0x00};
    public static final byte[] DEX_FILE_MAGIC_37 = {0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x37, 0x00};
    public static final byte[] DEX_FILE_MAGIC_38 = {0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x38, 0x00};
    public static final byte[] DEX_FILE_MAGIC_39 = {0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x39, 0x00};

    // --- ODEX file magic values ---
    public static final byte[] ODEX_FILE_MAGIC_35 = {0x64, 0x65, 0x79, 0x0A, 0x30, 0x33, 0x35, 0x00};
    public static final byte[] ODEX_FILE_MAGIC_36 = {0x64, 0x65, 0x79, 0x0A, 0x30, 0x33, 0x36, 0x00};
    public static final byte[] ODEX_FILE_MAGIC_37 = {0x64, 0x65, 0x79, 0x0A, 0x30, 0x33, 0x37, 0x00};
    public static final byte[] ODEX_FILE_MAGIC_38 = {0x64, 0x65, 0x79, 0x0A, 0x30, 0x33, 0x38, 0x00};

    // --- Endian tags ---
    public static final int ENDIAN_CONSTANT = 0x12345678;
    public static final int REVERSE_ENDIAN_CONSTANT = 0x78563412;

    // --- Encoded value types ---
    // https://source.android.com/devices/tech/dalvik/dex-format#value-formats
    public static final int VALUE_BYTE = 0x00;
    public static final int VALUE_SHORT = 0x02;
    public static final int VALUE_CHAR = 0x03;
    public static final int VALUE_INT = 0x04;
    public static final int VALUE_LONG = 0x06;
    public static final int VALUE_FLOAT = 0x10;
    public static final int VALUE_DOUBLE = 0x11;
    public static final int VALUE_STRING = 0x17;
    public static final int VALUE_TYPE = 0x18;
    public static final int VALUE_FIELD = 0x19;
    public static final int VALUE_METHOD = 0x1A;
    public static final int VALUE_ENUM = 0x1B;
    public static final int VALUE_ARRAY = 0x1C;
    public static final int VALUE_ANNOTATION = 0x1D;
    public static final int VALUE_NULL = 0x1E;
    public static final int VALUE_BOOLEAN = 0x1F;
    public static final int VALUE_METHOD_TYPE = 0x15;
    public static final int VALUE_METHOD_HANDLE = 0x16;

    // --- Debug info opcodes ---
    // https://source.android.com/devices/tech/dalvik/dex-format#debug-info-item
    public static final int DBG_END_SEQUENCE = 0x00;
    public static final int DBG_ADVANCE_PC = 0x01;
    public static final int DBG_ADVANCE_LINE = 0x02;
    public static final int DBG_START_LOCAL = 0x03;
    public static final int DBG_START_LOCAL_EXTENDED = 0x04;
    public static final int DBG_END_LOCAL = 0x05;
    public static final int DBG_RESTART_LOCAL = 0x06;
    public static final int DBG_SET_PROLOGUE_END = 0x07;
    public static final int DBG_SET_EPILOGUE_BEGIN = 0x08;
    public static final int DBG_SET_FILE = 0x09;
    public static final int DBG_SPECIAL_OPCODES_BEGIN = 0x0A;
    public static final int DBG_SPECIAL_OPCODES_END = 0xFF;
    public static final int DBG_LINE_BASE = -4;
    public static final int DBG_LINE_RANGE = 15;

    // --- NO_INDEX sentinel ---
    public static final int NO_INDEX = 0xFFFFFFFF;

    // --- Header size ---
    public static final int HEADER_SIZE = 0x70; // 112 bytes

    // --- Math DVM opcode patterns ---
    public static final String[] MATH_OPS = {
            "add.", "div.", "mul.", "or.", "sub.", "and.", "xor.", "shl.", "shr."
    };
    public static final String[] MATH_SYMBOLS = {
            "+", "/", "*", "|", "-", "&", "^", "<<", ">>"
    };

    // --- Branch opcode patterns ---
    public static final String[] BRANCH_DEX_OPCODES = {
            "throw", "throw.", "if.", "goto", "goto.",
            "return", "return.", "packed-switch", "sparse-switch"
    };
}
