package com.jandroguard.decompiler.dad;

import com.jandroguard.core.dex.Instruction;

/**
 * Thin adapter that exposes Python {@code androguard}'s named field
 * accessors ({@code ins.A}, {@code ins.AA}, {@code ins.BBBB}, …) over
 * a {@link com.jandroguard.core.dex.Instruction Java instruction}.
 *
 * <p>Each Dalvik instruction format positions its operands with a
 * different bit width (4-bit / 8-bit / 16-bit / 32-bit / 64-bit), and
 * androguard's parser uppercases the field name with one letter per
 * 4-bit chunk – so {@code A}, {@code AA}, {@code AAAA} all reference
 * the first operand but at different widths.  The Java
 * {@link Instruction} already decodes these operands into the right
 * slots of {@link Instruction#getRegisters()} / {@link
 * Instruction#getLiteral()} / {@link Instruction#getRefOffset()} /
 * {@link Instruction#getRefIndex()}, so this adapter is just a
 * naming layer.</p>
 *
 * <p>The handler that reads, say, {@code ins.BB} knows it's looking
 * at an F22b/F23x format and that {@code BB} is the second register
 * byte.  This adapter trusts that knowledge: each accessor maps
 * directly to whichever underlying field the format uses for that
 * named position.  Callers that mix accessors across formats (e.g.
 * call {@code BB()} on an F22x where {@code BBBB} is the right name)
 * will silently misread – the same caveat as Python.</p>
 */
public class DexIns {

    private final Instruction ins;

    public DexIns(Instruction ins) {
        this.ins = ins;
    }

    /** The wrapped Java instruction, exposed for advanced callers. */
    public Instruction getRaw() { return ins; }

    /** Logger-friendly representation; mirrors Python's {@code ins.get_output()}. */
    public String getOutput() { return ins.toString(); }

    /** Registers are stored low-to-high in {@link Instruction#getRegisters()}. */
    private int reg(int idx) { return ins.getRegisters()[idx]; }

    // --- 4-bit register slots (F11n / F12x / F22c/s/t / F35c) ----------
    /** {@code A}: first 4-bit register (low nibble of byte 1). */
    public int A() { return reg(0); }
    /** {@code B}: second 4-bit register (high nibble of byte 1) – also the literal nibble in F11n. */
    public int B() {
        // F11n stores the signed nibble in {@code literal}; everything else
        // puts the second register at {@code registers[1]}.  Disambiguate
        // by the register array's length.
        if (ins.getRegisters().length >= 2) return reg(1);
        return (int) ins.getLiteral();
    }
    /**
     * {@code C} / {@code D} / {@code E} / {@code F} / {@code G}: the
     * F35c / F45cc 4-bit register slots.  Variable arity – return 0
     * for slots past the actual register count so caller code (e.g.
     * {@code invoke-virtual} with fewer than 5 arg registers) doesn't
     * trip an {@link ArrayIndexOutOfBoundsException}.  Mirrors
     * Python's "ins.D might be undefined but never read past
     * len(args)" pattern.
     */
    public int C() { return ins.getRegisters().length >= 1 ? reg(0) : 0; }
    public int D() { return ins.getRegisters().length >= 2 ? reg(1) : 0; }
    public int E() { return ins.getRegisters().length >= 3 ? reg(2) : 0; }
    public int F() { return ins.getRegisters().length >= 4 ? reg(3) : 0; }
    public int G() { return ins.getRegisters().length >= 5 ? reg(4) : 0; }

    // --- 8-bit register / literal slots (F11x / F21* / F22b / F23x / F31* / F3rc / F51l) ---
    /** {@code AA}: first 8-bit register (or count, in F35c). */
    public int AA() { return reg(0); }
    /** {@code BB}: second 8-bit register (F22b second arg, F23x second arg). */
    public int BB() { return reg(1); }
    /** {@code CC}: third 8-bit register (F23x), or literal byte (F22b). */
    public int CC() {
        // F22b: registers length is 2, literal carries CC.  F23x: registers length is 3.
        if (ins.getRegisters().length >= 3) return reg(2);
        return (int) ins.getLiteral();
    }

    // --- 16-bit register / literal / index slots ----------------------
    /** {@code AAAA}: 16-bit first register (F32x). */
    public int AAAA() { return reg(0); }
    /**
     * {@code BBBB}: 16-bit second register (F22x / F32x), or 16-bit literal
     * / type index / branch offset (F21*, F35c, F3rc).  Falls back to the
     * literal / refIndex / refOffset depending on which the underlying
     * instruction populates.
     */
    public int BBBB() {
        int[] regs = ins.getRegisters();
        if (regs.length >= 2) return regs[1];
        // No second register – look at literal / refIndex / refOffset.
        int idx = ins.getRefIndex();
        if (idx != 0) return idx;
        long lit = ins.getLiteral();
        if (lit != 0) return (int) lit;
        return ins.getRefOffset();
    }
    /**
     * {@code CCCC}: 16-bit literal / type index (F22c/s/t), or starting
     * register of an F3rc / F4rcc range.  Same disambiguation as
     * {@link #BBBB()}.
     */
    public int CCCC() {
        // F3rc populates registers as [start, start+1, ...]; CCCC == registers[0].
        // F22c/s/t populates registers as [A, B] and ref/literal/offset
        // separately.
        int[] regs = ins.getRegisters();
        if (regs.length >= 1) return regs[0];
        int idx = ins.getRefIndex();
        if (idx != 0) return idx;
        long lit = ins.getLiteral();
        if (lit != 0) return (int) lit;
        return ins.getRefOffset();
    }

    // --- 32-bit literal / branch offset / jumbo index (F31*) ----------
    /** {@code BBBBBBBB}: 32-bit literal / branch offset / jumbo string index. */
    public int BBBBBBBB() {
        long lit = ins.getLiteral();
        if (lit != 0) return (int) lit;
        int idx = ins.getRefIndex();
        if (idx != 0) return idx;
        return ins.getRefOffset();
    }

    // --- 64-bit literal (F51l) ----------------------------------------
    /** {@code BBBBBBBBBBBBBBBB}: full 64-bit literal (const-wide). */
    public long BBBBBBBBBBBBBBBB() {
        return ins.getLiteral();
    }

    /**
     * Long-returning literal accessor for opcodes whose value needs
     * the full 64-bit precision: {@code const-wide/16},
     * {@code const-wide/32}, {@code const-wide/high16}.  Bypasses
     * {@link #BBBB()} / {@link #BBBBBBBB()}'s narrowing {@code (int)
     * lit} cast which silently dropped the upper 32 bits and turned
     * {@code Long.MIN_VALUE} into {@code Integer.MIN_VALUE} (and
     * similar arbitrary 64-bit literals into their lower halves)
     * throughout Google Measurement / protobuf style classes.  Pairs
     * with the F21h opcode-aware shift fix in {@code Instruction.java}.
     */
    public long literalLong() {
        return ins.getLiteral();
    }

    /**
     * {@code NNNN} (androguard's name): the LAST register of an
     * F3rc / F4rcc range, i.e. {@code CCCC + AA - 1}.  Not the count!
     *
     * <p>Callers that want the count call {@code ins.getRegisters().length}
     * directly.  Earlier port returned the count which made
     * {@code rangeRegs(CCCC(), NNNN())} compute a negative ArrayList
     * capacity and blow up real-world invoke-virtual/range methods.</p>
     */
    public int NNNN() {
        int[] regs = ins.getRegisters();
        if (regs.length == 0) return -1;
        return regs[regs.length - 1];
    }

    // --- Resolved kind references ------------------------------------
    //
    // Python's {@code ins.get_string()}, {@code ins.get_raw_string()} and
    // {@code ins.get_translated_kind()} all return the resolved string
    // associated with the instruction's reference index – the resolution
    // semantics differ a little upstream (raw vs MUTF-8 translated) but
    // every call site we port consumes them as the same descriptor
    // string.  We expose a single helper and three names that all
    // delegate to it so each handler reads the same way it does in
    // Python.

    /** Same value Python's {@code ins.get_string()} returns. */
    public String getString() { return resolveKindRef(); }

    /** Same value Python's {@code ins.get_raw_string()} returns. */
    public String getRawString() { return resolveKindRef(); }

    /** Same value Python's {@code ins.get_translated_kind()} returns. */
    public String getTranslatedKind() { return resolveKindRef(); }

    private String resolveKindRef() {
        com.jandroguard.core.dex.Kind k = ins.getKind();
        if (k == null) return null;
        switch (k) {
            case STRING: return ins.getString();
            case TYPE:   return ins.getType();
            default:     return null;
        }
    }

    /**
     * Resolve the type referenced by this instruction's index field,
     * exactly the same way Python's {@code ins.cm.get_type(ins.BBBB)}
     * (or {@code ins.CCCC}) does for type-bearing opcodes (new-instance,
     * new-array, filled-new-array, ...).
     */
    public String getResolvedType() { return ins.getType(); }

    /**
     * Resolve the field referenced by this instruction.  Equivalent to
     * Python's {@code ins.cm.get_field_ref(ins.CCCC)} (or BBBB) for
     * iget/iput/sget/sput opcodes.
     */
    public com.jandroguard.core.dex.FieldIdItem getField() {
        return ins.getField();
    }

    /**
     * Resolve the method referenced by this instruction.  Equivalent
     * to Python's {@code ins.cm.get_method_ref(ins.BBBB)} for
     * invoke-* opcodes.
     */
    public com.jandroguard.core.dex.MethodIdItem getMethod() {
        return ins.getMethod();
    }
}

