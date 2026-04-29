package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a code_item in the DEX file.
 * Contains the bytecode instructions, register info, and exception handlers for a method.
 *
 * https://source.android.com/devices/tech/dalvik/dex-format#code-item
 */
public class DalvikCode {

    private int offset;
    private int registersSize;
    private int insSize;
    private int outsSize;
    private int triesSize;
    private int debugInfoOff;
    private int insnsSize; // in 16-bit code units
    private byte[] bytecode;

    // Try/catch data (parsed if triesSize > 0)
    private TryItem[] tries;

    public DalvikCode(DexReader reader) {
        this.offset = reader.position();

        this.registersSize = reader.readUShort();
        this.insSize = reader.readUShort();
        this.outsSize = reader.readUShort();
        this.triesSize = reader.readUShort();
        this.debugInfoOff = reader.readInt();
        this.insnsSize = reader.readInt();

        // Read bytecode (insnsSize is in 16-bit units, so multiply by 2 for bytes)
        this.bytecode = reader.readBytes(insnsSize * 2);

        // Padding for alignment if tries exist and insnsSize is odd
        if (triesSize > 0 && (insnsSize % 2) != 0) {
            reader.readUShort(); // padding
        }

        // Parse try items
        if (triesSize > 0) {
            this.tries = new TryItem[triesSize];
            for (int i = 0; i < triesSize; i++) {
                tries[i] = new TryItem(reader);
            }
            // TODO: parse encoded_catch_handler_list after try items
        }
    }

    // --- Getters ---

    public int getRegistersSize() { return registersSize; }
    public int getInsSize() { return insSize; }
    public int getOutsSize() { return outsSize; }
    public int getTriesSize() { return triesSize; }
    public int getDebugInfoOff() { return debugInfoOff; }
    public int getInsnsSize() { return insnsSize; }
    public byte[] getBytecode() { return bytecode; }
    public TryItem[] getTries() { return tries; }

    public int getOffset() { return offset; }
    public void setOffset(int offset) { this.offset = offset; }

    /**
     * Get the length of the bytecode in bytes.
     */
    public int getLength() {
        return bytecode != null ? bytecode.length : 0;
    }

    /**
     * Decode and return all instructions from the bytecode.
     *
     * @param cm ClassManager for resolving references
     * @return list of decoded instructions
     */
    public List<Instruction> getInstructions(ClassManager cm) {
        List<Instruction> instructions = new ArrayList<>();
        if (bytecode == null || bytecode.length == 0) {
            return instructions;
        }
        int off = 0;
        while (off < bytecode.length) {
            try {
                Instruction ins = Instruction.decode(cm, bytecode, off);
                instructions.add(ins);
                off += ins.getLength();
            } catch (InvalidInstructionException e) {
                break;
            }
        }
        return instructions;
    }

    /**
     * Represents a try_item in the code_item.
     */
    public static class TryItem {
        private final int startAddr;    // uint - start address in 16-bit code units
        private final int insnCount;    // ushort - number of 16-bit code units covered
        private final int handlerOff;   // ushort - offset to handler

        public TryItem(DexReader reader) {
            this.startAddr = reader.readInt();
            this.insnCount = reader.readUShort();
            this.handlerOff = reader.readUShort();
        }

        public int getStartAddr() { return startAddr; }
        public int getInsnCount() { return insnCount; }
        public int getHandlerOff() { return handlerOff; }
    }
}
