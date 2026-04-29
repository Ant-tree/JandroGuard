package com.jandroguard.core.dex;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/**
 * Represents a single decoded Dalvik bytecode instruction.
 * Unified class that replaces the 30+ Instruction subclasses in Python.
 *
 * Each instruction is decoded from raw bytecode based on its format.
 */
public class Instruction {

    private final int opValue;
    private final String name;
    private final DalvikOpcodes.Format format;
    private final Kind kind;
    private final int length; // in bytes
    private final byte[] rawBytes;

    // Decoded operands (format-specific)
    private int[] registers = {};
    private long literal;
    private int refOffset;     // for branch/switch targets
    private int refIndex;      // for string/type/field/method references

    private final ClassManager cm;

    /**
     * Decode an instruction from the bytecode buffer.
     *
     * @param cm   the ClassManager for resolving references
     * @param code raw bytecode bytes
     * @param off  offset into the code array
     * @return the decoded instruction
     */
    public static Instruction decode(ClassManager cm, byte[] code, int off) {
        if (off < 0 || off >= code.length) {
            throw new InvalidInstructionException(
                    String.format("Offset %d out of bounds for bytecode of length %d", off, code.length));
        }
        int op = code[off] & 0xFF;

        // Payload pseudo-opcodes (16-bit: 0x0100, 0x0200, 0x0300) start with a
        // zero low byte – they are emitted inline alongside the rest of the
        // method bytecode.  If we don't recognise them here we read the low
        // byte as a `nop` and then keep walking through the payload's data,
        // which can decode as bogus instructions (including invoke-*) and
        // poisons the cross-reference graph.  Mirror Python's
        // {@code LinearSweepAlgorithm.get_instructions} by detecting the
        // pseudo-opcode and skipping the entire payload as a single unit.
        if (op == 0x00 && off + 1 < code.length) {
            int high = code[off + 1] & 0xFF;
            int payloadOp = (high << 8) | op;
            if (payloadOp == 0x0100 || payloadOp == 0x0200 || payloadOp == 0x0300) {
                return decodePayload(cm, code, off, payloadOp);
            }
        }

        DalvikOpcodes.OpcodeInfo info = DalvikOpcodes.get(op);

        if (info == null || info.format == DalvikOpcodes.Format.F00x) {
            throw new InvalidInstructionException(
                    String.format("Invalid/unused opcode 0x%02x at offset %d", op, off));
        }

        int len = info.format.length;
        if (off + len > code.length) {
            throw new InvalidInstructionException(
                    String.format("Instruction 0x%02x at offset %d truncated (need %d bytes, have %d)",
                            op, off, len, code.length - off));
        }

        byte[] raw = Arrays.copyOfRange(code, off, off + len);
        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        Instruction insn = new Instruction(cm, op, info.name, info.format, info.kind, len, raw);
        insn.decodeOperands(buf);
        return insn;
    }

    /**
     * Decode a payload pseudo-opcode (packed-switch / sparse-switch /
     * fill-array-data) into a single Instruction whose length covers the
     * whole payload.  This lets the linear sweep advance past the payload
     * without misinterpreting its data bytes as new instructions.
     */
    private static Instruction decodePayload(ClassManager cm, byte[] code, int off, int payloadOp) {
        if (off + 4 > code.length) {
            throw new InvalidInstructionException(
                    String.format("Truncated payload 0x%04x at offset %d", payloadOp, off));
        }
        int sizeOrCount = (code[off + 2] & 0xFF) | ((code[off + 3] & 0xFF) << 8);
        long lenBytes;
        String name;
        switch (payloadOp) {
            case 0x0100: // packed-switch-payload: ushort ident, ushort size, int first_key, int[size] targets
                lenBytes = 8L + 4L * sizeOrCount;
                name = "packed-switch-payload";
                break;
            case 0x0200: // sparse-switch-payload: ushort ident, ushort size, int[size] keys, int[size] targets
                lenBytes = 4L + 8L * sizeOrCount;
                name = "sparse-switch-payload";
                break;
            case 0x0300: // fill-array-data-payload: ushort ident, ushort element_width, uint size, ubyte[] data
                if (off + 8 > code.length) {
                    throw new InvalidInstructionException(
                            String.format("Truncated fill-array-data payload at offset %d", off));
                }
                int elementWidth = sizeOrCount; // already the second 16-bit unit
                long elements = ((long) (code[off + 4] & 0xFF))
                        | ((long) (code[off + 5] & 0xFF) << 8)
                        | ((long) (code[off + 6] & 0xFF) << 16)
                        | ((long) (code[off + 7] & 0xFF) << 24);
                lenBytes = 8L + (long) elementWidth * elements;
                if ((lenBytes & 1L) != 0) lenBytes++; // align up to a 16-bit code unit
                name = "fill-array-data-payload";
                break;
            default:
                throw new InvalidInstructionException(
                        String.format("Unknown payload 0x%04x at offset %d", payloadOp, off));
        }
        if (lenBytes <= 0 || off + lenBytes > code.length) {
            throw new InvalidInstructionException(
                    String.format("Payload 0x%04x at offset %d declares %d bytes but only %d remain",
                            payloadOp, off, lenBytes, code.length - off));
        }
        int len = (int) lenBytes;
        byte[] raw = Arrays.copyOfRange(code, off, off + len);
        return new Instruction(cm, payloadOp, name,
                DalvikOpcodes.Format.F00x, null, len, raw);
    }

    private Instruction(ClassManager cm, int opValue, String name,
                        DalvikOpcodes.Format format, Kind kind, int length, byte[] rawBytes) {
        this.cm = cm;
        this.opValue = opValue;
        this.name = name;
        this.format = format;
        this.kind = kind;
        this.length = length;
        this.rawBytes = rawBytes;
    }

    /**
     * Decode operands based on instruction format.
     */
    private void decodeOperands(ByteBuffer buf) {
        buf.position(0);

        switch (format) {
            case F10x: {
                // OP|00
                break;
            }
            case F12x: {
                // OP|BA
                int b1 = buf.get(1) & 0xFF;
                registers = new int[]{b1 & 0x0F, (b1 >> 4) & 0x0F};
                break;
            }
            case F11n: {
                // OP|BA (A=reg, B=signed nibble)
                int b1 = buf.get(1) & 0xFF;
                registers = new int[]{b1 & 0x0F};
                literal = (byte) ((b1 >> 4) << 4) >> 4; // sign extend nibble
                break;
            }
            case F11x: {
                // OP|AA
                registers = new int[]{buf.get(1) & 0xFF};
                break;
            }
            case F10t: {
                // OP|AA (signed offset)
                refOffset = buf.get(1); // signed byte
                break;
            }
            case F20t: {
                // 00|OP AAAA (signed offset)
                buf.position(2);
                refOffset = buf.getShort(); // signed short
                break;
            }
            case F22x: {
                // AA|OP BBBB
                registers = new int[]{buf.get(1) & 0xFF, buf.getShort(2) & 0xFFFF};
                break;
            }
            case F21t: {
                // AA|OP BBBB (signed offset)
                registers = new int[]{buf.get(1) & 0xFF};
                refOffset = buf.getShort(2); // signed
                break;
            }
            case F21s: {
                // AA|OP BBBB (signed literal)
                registers = new int[]{buf.get(1) & 0xFF};
                literal = buf.getShort(2); // signed
                break;
            }
            case F21h: {
                // AA|OP BBBB (high 16 bits)
                registers = new int[]{buf.get(1) & 0xFF};
                literal = (long)(buf.getShort(2) & 0xFFFF) << 16;
                break;
            }
            case F21c: {
                // AA|OP BBBB (type/string/field index)
                registers = new int[]{buf.get(1) & 0xFF};
                refIndex = buf.getShort(2) & 0xFFFF;
                break;
            }
            case F22t: {
                // BA|OP CCCC (signed offset)
                int b1 = buf.get(1) & 0xFF;
                registers = new int[]{b1 & 0x0F, (b1 >> 4) & 0x0F};
                refOffset = buf.getShort(2); // signed
                break;
            }
            case F22s: {
                // BA|OP CCCC (signed literal)
                int b1 = buf.get(1) & 0xFF;
                registers = new int[]{b1 & 0x0F, (b1 >> 4) & 0x0F};
                literal = buf.getShort(2); // signed
                break;
            }
            case F22c: {
                // BA|OP CCCC (type/field index)
                int b1 = buf.get(1) & 0xFF;
                registers = new int[]{b1 & 0x0F, (b1 >> 4) & 0x0F};
                refIndex = buf.getShort(2) & 0xFFFF;
                break;
            }
            case F23x: {
                // AA|OP CC|BB
                registers = new int[]{buf.get(1) & 0xFF, buf.get(2) & 0xFF, buf.get(3) & 0xFF};
                break;
            }
            case F22b: {
                // AA|OP CC|BB (signed literal)
                registers = new int[]{buf.get(1) & 0xFF, buf.get(2) & 0xFF};
                literal = buf.get(3); // signed byte
                break;
            }
            case F30t: {
                // 00|OP AAAA_lo AAAA_hi (signed 32-bit offset)
                buf.position(2);
                refOffset = buf.getInt();
                break;
            }
            case F32x: {
                // 00|OP AAAA BBBB
                registers = new int[]{buf.getShort(2) & 0xFFFF, buf.getShort(4) & 0xFFFF};
                break;
            }
            case F31i: {
                // AA|OP BBBB_lo BBBB_hi
                registers = new int[]{buf.get(1) & 0xFF};
                buf.position(2);
                literal = buf.getInt();
                break;
            }
            case F31t: {
                // AA|OP BBBB_lo BBBB_hi (signed 32-bit offset)
                registers = new int[]{buf.get(1) & 0xFF};
                buf.position(2);
                refOffset = buf.getInt();
                break;
            }
            case F31c: {
                // AA|OP BBBB_lo BBBB_hi (string index jumbo)
                registers = new int[]{buf.get(1) & 0xFF};
                buf.position(2);
                refIndex = buf.getInt();
                break;
            }
            case F35c: {
                // AG|OP BBBB FE|DC
                int b1 = buf.get(1) & 0xFF;
                int regCount = (b1 >> 4) & 0x0F;
                refIndex = buf.getShort(2) & 0xFFFF;
                int b4 = buf.get(4) & 0xFF;
                int b5 = buf.get(5) & 0xFF;
                int c = b4 & 0x0F, d = (b4 >> 4) & 0x0F;
                int e = b5 & 0x0F, f = (b5 >> 4) & 0x0F;
                int g = b1 & 0x0F;
                int[] allRegs = {c, d, e, f, g};
                registers = Arrays.copyOf(allRegs, regCount);
                break;
            }
            case F3rc: {
                // AA|OP BBBB CCCC
                int regCount = buf.get(1) & 0xFF;
                refIndex = buf.getShort(2) & 0xFFFF;
                int startReg = buf.getShort(4) & 0xFFFF;
                registers = new int[regCount];
                for (int i = 0; i < regCount; i++) {
                    registers[i] = startReg + i;
                }
                break;
            }
            case F51l: {
                // AA|OP BBBB_lo .. BBBB_hi
                registers = new int[]{buf.get(1) & 0xFF};
                buf.position(2);
                literal = buf.getLong();
                break;
            }
            case F45cc: {
                // AG|OP BBBB FE|DC HHHH
                int b1 = buf.get(1) & 0xFF;
                int regCount = (b1 >> 4) & 0x0F;
                refIndex = buf.getShort(2) & 0xFFFF;
                int b4 = buf.get(4) & 0xFF;
                int b5 = buf.get(5) & 0xFF;
                int c = b4 & 0x0F, d = (b4 >> 4) & 0x0F;
                int e = b5 & 0x0F, f = (b5 >> 4) & 0x0F;
                int g = b1 & 0x0F;
                int[] allRegs = {c, d, e, f, g};
                registers = Arrays.copyOf(allRegs, regCount);
                // HHHH is proto index at offset 6
                break;
            }
            case F4rcc: {
                // AA|OP BBBB CCCC HHHH
                int regCount = buf.get(1) & 0xFF;
                refIndex = buf.getShort(2) & 0xFFFF;
                int startReg = buf.getShort(4) & 0xFFFF;
                registers = new int[regCount];
                for (int i = 0; i < regCount; i++) {
                    registers[i] = startReg + i;
                }
                break;
            }
            default: {
                // Unknown or unused format - no operands
                break;
            }
        }
    }

    // --- Getters ---

    public int getOpValue() { return opValue; }
    public String getName() { return name; }
    public DalvikOpcodes.Format getFormat() { return format; }
    public Kind getKind() { return kind; }
    public int getLength() { return length; }
    public byte[] getRawBytes() { return rawBytes; }

    public int[] getRegisters() { return registers; }
    public long getLiteral() { return literal; }
    public int getRefOffset() { return refOffset; }
    public int getRefIndex() { return refIndex; }

    /**
     * Get the string referenced by this instruction (for const-string etc).
     */
    public String getString() {
        if (kind == Kind.STRING && cm != null) {
            return cm.getString(refIndex);
        }
        return null;
    }

    /**
     * Get the type referenced by this instruction.
     */
    public String getType() {
        if (kind == Kind.TYPE && cm != null) {
            return cm.getType(refIndex);
        }
        return null;
    }

    /**
     * Check if this is a branch instruction.
     */
    public boolean isBranch() {
        return (opValue >= 0x28 && opValue <= 0x2A) // goto
                || (opValue >= 0x32 && opValue <= 0x3D) // if
                || opValue == 0x2B || opValue == 0x2C; // switch
    }

    /**
     * Check if this is a return or throw instruction.
     */
    public boolean isExit() {
        return opValue == 0x27 || (opValue >= 0x0E && opValue <= 0x11);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-20s", name));

        if (registers.length > 0) {
            for (int i = 0; i < registers.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append("v").append(registers[i]);
            }
        }

        if (kind != null && cm != null) {
            sb.append(", ");
            switch (kind) {
                case STRING:
                    sb.append("\"").append(cm.getString(refIndex)).append("\"");
                    break;
                case TYPE:
                    sb.append(cm.getType(refIndex));
                    break;
                case FIELD: {
                    FieldIdItem f = cm.getField(refIndex);
                    sb.append(f != null ? f.toString() : "field@" + refIndex);
                    break;
                }
                case METH: {
                    MethodIdItem m = cm.getMethod(refIndex);
                    sb.append(m != null ? m.toString() : "method@" + refIndex);
                    break;
                }
                default:
                    sb.append("ref@").append(refIndex);
                    break;
            }
        } else if (literal != 0) {
            sb.append(", ").append(literal);
        } else if (refOffset != 0) {
            sb.append(", ").append(refOffset > 0 ? "+" : "").append(refOffset);
        }

        return sb.toString();
    }
}
