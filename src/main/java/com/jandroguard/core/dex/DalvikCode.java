package com.jandroguard.core.dex;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    /**
     * encoded_catch_handler_list parsed result.  Keyed by the
     * byte-offset from the start of the list (which is what
     * {@link TryItem#getHandlerOff()} stores).  {@code null} when no
     * tries exist.
     */
    private Map<Integer, EncodedCatchHandler> handlersByOffset;

    public DalvikCode(DexReader reader) {
        this(reader, null);
    }

    public DalvikCode(DexReader reader, ClassManager cm) {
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
            // The encoded_catch_handler_list immediately follows the
            // try_item array.  Each handler's byte-offset is recorded
            // relative to the list start so TryItem.handlerOff can be
            // resolved with a single map lookup.
            this.handlersByOffset = parseHandlerList(reader, cm);
        }
    }

    /**
     * Parse the encoded_catch_handler_list:
     * <pre>
     *   uleb128 size;
     *   encoded_catch_handler list[size];
     * </pre>
     * where each handler is
     * <pre>
     *   sleb128 handlersSize;     // negative => has catch_all_addr
     *   encoded_type_addr_pair[abs(handlersSize)];
     *   uleb128 catch_all_addr;   // only if handlersSize <= 0
     * </pre>
     * Mirrors python {@code DalvikCode._handler_data} parsing.
     */
    private static Map<Integer, EncodedCatchHandler> parseHandlerList(
            DexReader reader, ClassManager cm) {
        int listStart = reader.position();
        int count = reader.readULEB128();
        Map<Integer, EncodedCatchHandler> out = new HashMap<>();
        for (int i = 0; i < count; i++) {
            int relOff = reader.position() - listStart;
            int handlersSize = reader.readSLEB128();
            int realCount = Math.abs(handlersSize);
            List<TypeAddrPair> handlers = new ArrayList<>(realCount);
            for (int j = 0; j < realCount; j++) {
                int typeIdx = reader.readULEB128();
                int addr    = reader.readULEB128();
                String typeName = (cm != null) ? cm.getType(typeIdx) : null;
                handlers.add(new TypeAddrPair(typeName, typeIdx, addr));
            }
            int catchAllAddr = -1;
            if (handlersSize <= 0) {
                catchAllAddr = reader.readULEB128();
            }
            out.put(relOff, new EncodedCatchHandler(handlers, catchAllAddr));
        }
        return out;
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

    /**
     * Look up the parsed encoded_catch_handler entry that
     * {@code tryItem.getHandlerOff()} points to.  Returns
     * {@code null} when the method has no tries or the offset
     * doesn't match any handler entry (malformed dex).
     */
    public EncodedCatchHandler getHandler(int handlerOff) {
        if (handlersByOffset == null) return null;
        return handlersByOffset.get(handlerOff);
    }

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

    /**
     * One {@code encoded_type_addr_pair} – a single typed catch
     * handler.  {@link #typeName} is resolved against the
     * {@link ClassManager} at parse time when one is supplied; falls
     * back to {@code null} otherwise so callers can still pretty-print
     * via the type index.
     */
    public static final class TypeAddrPair {
        private final String typeName;
        private final int typeIdx;
        private final int addr;
        public TypeAddrPair(String typeName, int typeIdx, int addr) {
            this.typeName = typeName;
            this.typeIdx = typeIdx;
            this.addr = addr;
        }
        public String getTypeName() { return typeName; }
        public int getTypeIdx()    { return typeIdx;  }
        public int getAddr()       { return addr;     }
    }

    /**
     * One {@code encoded_catch_handler} entry: a list of typed
     * handlers plus an optional catch-all address (uleb128, present
     * only when the original {@code handlersSize} field was {@code <= 0}).
     */
    public static final class EncodedCatchHandler {
        private final List<TypeAddrPair> handlers;
        /** Catch-all address, or {@code -1} if absent. */
        private final int catchAllAddr;
        public EncodedCatchHandler(List<TypeAddrPair> handlers, int catchAllAddr) {
            this.handlers = handlers;
            this.catchAllAddr = catchAllAddr;
        }
        public List<TypeAddrPair> getHandlers() { return handlers; }
        public int getCatchAllAddr()           { return catchAllAddr; }
    }
}
