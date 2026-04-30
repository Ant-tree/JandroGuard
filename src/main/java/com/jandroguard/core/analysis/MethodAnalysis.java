package com.jandroguard.core.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;

import java.util.*;

/**
 * Analyzes a method in detail by wrapping an {@link EncodedMethod} and enhancing it
 * with basic blocks and cross-references.
 */
public class MethodAnalysis {

    private static final Logger logger = LoggerFactory.getLogger(MethodAnalysis.class);

    private final DEX vm;
    private final EncodedMethod method;
    private final ExternalMethod externalMethod;
    private final boolean external;

    private final BasicBlocks basicBlocks = new BasicBlocks();
    private final Exceptions exceptions = new Exceptions();

    // Cross-references
    private final Set<MethodXref> xrefTo = new HashSet<>();
    private final Set<MethodXref> xrefFrom = new HashSet<>();
    private final Set<FieldXref> xrefRead = new HashSet<>();
    private final Set<FieldXref> xrefWrite = new HashSet<>();
    private final Set<ClassXref> xrefNewInstance = new HashSet<>();
    private final Set<ClassXref> xrefConstClass = new HashSet<>();

    /**
     * Create a MethodAnalysis wrapping an EncodedMethod.
     */
    public MethodAnalysis(DEX vm, EncodedMethod method) {
        this.vm = vm;
        this.method = method;
        this.externalMethod = null;
        this.external = false;

        if (vm != null && method != null && method.getCodeOff() > 0) {
            createBasicBlocks();
        }
    }

    /**
     * Create a MethodAnalysis wrapping an ExternalMethod.
     */
    public MethodAnalysis(ExternalMethod externalMethod) {
        this.vm = null;
        this.method = null;
        this.externalMethod = externalMethod;
        this.external = true;
    }

    // ---- Properties ----

    public String getName() {
        return external ? externalMethod.getName() : method.getName();
    }

    public String getDescriptor() {
        return external ? externalMethod.getDescriptor() : method.getDescriptor();
    }

    public String getAccessFlagsString() {
        return external ? externalMethod.getAccessFlagsString() : method.getAccessFlagsString();
    }

    public String getClassName() {
        return external ? externalMethod.getClassName() : method.getClassName();
    }

    public String getFullName() {
        return external ? externalMethod.getFullName() : method.getFullName();
    }

    public boolean isExternal() {
        return external;
    }

    public EncodedMethod getMethod() {
        return method;
    }

    public ExternalMethod getExternalMethod() {
        return externalMethod;
    }

    public DEX getVm() {
        return vm;
    }

    public BasicBlocks getBasicBlocks() {
        return basicBlocks;
    }

    /**
     * The collection of exception-handler analyses attached to this
     * method.  Mirrors python's {@code methanalysis.exceptions} access –
     * the dad/ pipeline iterates {@code exceptions.getAll()} when
     * constructing the CFG.
     */
    public Exceptions getExceptions() {
        return exceptions;
    }

    // ---- XREF: method calls ----

    public void addXrefTo(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefTo.add(new MethodXref(classObj, methodObj, offset));
    }

    public void addXrefFrom(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
        xrefFrom.add(new MethodXref(classObj, methodObj, offset));
    }

    public Set<MethodXref> getXrefTo() {
        return xrefTo;
    }

    public Set<MethodXref> getXrefFrom() {
        return xrefFrom;
    }

    // ---- XREF: field access ----

    public void addXrefRead(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
        xrefRead.add(new FieldXref(classObj, fieldObj, offset));
    }

    public void addXrefWrite(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
        xrefWrite.add(new FieldXref(classObj, fieldObj, offset));
    }

    public Set<FieldXref> getXrefRead() {
        return xrefRead;
    }

    public Set<FieldXref> getXrefWrite() {
        return xrefWrite;
    }

    // ---- XREF: class usage ----

    public void addXrefNewInstance(ClassAnalysis classObj, int offset) {
        xrefNewInstance.add(new ClassXref(classObj, offset));
    }

    public void addXrefConstClass(ClassAnalysis classObj, int offset) {
        xrefConstClass.add(new ClassXref(classObj, offset));
    }

    public Set<ClassXref> getXrefNewInstance() {
        return xrefNewInstance;
    }

    public Set<ClassXref> getXrefConstClass() {
        return xrefConstClass;
    }

    // ---- Android API detection ----

    public boolean isAndroidApi() {
        if (!isExternal()) return false;

        String[] apiCandidates = {
            "Landroid/", "Lcom/android/internal/util", "Ldalvik/",
            "Ljava/", "Ljavax/", "Lorg/apache/", "Lorg/json/",
            "Lorg/w3c/dom/", "Lorg/xml/sax", "Lorg/xmlpull/v1/", "Ljunit/"
        };

        String className = getClassName();
        for (String candidate : apiCandidates) {
            if (className.startsWith(candidate)) {
                return true;
            }
        }
        return false;
    }

    // ---- Basic block creation ----

    /**
     * 1:1 port of {@code androguard/core/analysis/analysis.py
     * MethodAnalysis._create_basic_block}.
     *
     * <p>Walks the method's instructions twice: first to gather every
     * branch target ({@code l}) and every branch-instruction offset
     * ({@code h}); second to actually carve the linear instruction
     * stream into basic blocks at those split points.  Each block's
     * {@code childs} list is then populated from {@code h}.</p>
     *
     * <p>Phase 2 wiring also resolves switch payloads (so each case
     * gets a child edge) and try/catch handlers (so handler block
     * starts become block leaders, and every block in a try region
     * gets a corresponding {@link ExceptionAnalysis} attached via
     * {@code setExceptionAnalysis}).</p>
     */
    private void createBasicBlocks() {
        if (method == null) return;
        com.jandroguard.core.dex.DalvikCode code = method.getCode();
        if (code == null) return;

        // Walk 1a: build the (offset → instruction) map.
        java.util.LinkedHashMap<Integer, Instruction> insByOff = new java.util.LinkedHashMap<>();
        int idx = 0;
        for (Instruction ins : method.getInstructions()) {
            insByOff.put(idx, ins);
            idx += ins.getLength();
        }

        // Walk 1b: resolve branches – determineNext needs the offset
        // map to look up packed/sparse-switch payloads, so we run it
        // after walk 1a finishes building it.
        Set<Integer> targets = new HashSet<>();
        Map<Integer, List<Integer>> branchTargets = new HashMap<>();
        for (Map.Entry<Integer, Instruction> e : insByOff.entrySet()) {
            int off = e.getKey();
            Instruction ins = e.getValue();
            if (isBranchOpcode(ins.getOpValue())) {
                List<Integer> next = determineNext(ins, off, insByOff);
                branchTargets.put(off, next);
                targets.addAll(next);
            }
        }

        // Walk 1c: lift try/catch into the leader set so handler
        // entries split blocks alongside branch targets.  Mirrors
        // python's `excepts = dex.determineException(...)` extension
        // of the leader list `l`.
        List<Object[]> excepts = determineException(code);
        for (Object[] entry : excepts) {
            targets.add((int) entry[0]); // try-region start
            @SuppressWarnings("unchecked")
            List<Object[]> handlers = (List<Object[]>) entry[2];
            for (Object[] h : handlers) {
                targets.add((int) h[1]); // each handler entry
            }
        }

        // Walk 2: build blocks.
        DEXBasicBlock current = new DEXBasicBlock(0, vm, method, basicBlocks);
        basicBlocks.push(current);
        idx = 0;
        for (Map.Entry<Integer, Instruction> e : insByOff.entrySet()) {
            int off = e.getKey();
            Instruction ins = e.getValue();
            // Branch target → start a new block (if current has any).
            if (targets.contains(off) && current.getNbInstructions() != 0) {
                current = new DEXBasicBlock(current.getEnd(), vm, method, basicBlocks);
                basicBlocks.push(current);
            }
            current.push(ins);
            // Mirror python DVMBasicMethodBlock.push:
            //   if op == 0x26 or 0x2B <= op <= 0x2C:
            //     special_ins[idx] = code.get_ins_off(idx + ref_off * 2)
            int op = ins.getOpValue();
            if (op == 0x26 || op == 0x2B || op == 0x2C) {
                int payloadOff = off + ins.getRefOffset() * 2;
                Instruction payload = insByOff.get(payloadOff);
                current.setSpecialIns(off, payload);
            }
            // Branch instruction → start a new block AFTER this push.
            if (branchTargets.containsKey(off)) {
                current = new DEXBasicBlock(current.getEnd(), vm, method, basicBlocks);
                basicBlocks.push(current);
            }
            idx += ins.getLength();
        }
        // Drop the trailing empty block if the last instruction was a branch.
        if (current.getNbInstructions() == 0 && basicBlocks.size() > 0) {
            basicBlocks.pop(basicBlocks.size() - 1);
        }

        // Wire children.
        for (DEXBasicBlock bb : basicBlocks.getAll()) {
            int branchAt = bb.getEnd() - bb.getLastLength();
            List<Integer> nexts = branchTargets.get(branchAt);
            if (nexts == null) {
                bb.setChildren(java.util.Collections.emptyList());
            } else {
                bb.setChildren(nexts);
            }
        }

        // Attach try/catch handlers.  Python:
        //   self.exceptions.add(excepts, self.basic_blocks)
        //   for i in self.basic_blocks.get():
        //       i.set_exception_analysis(
        //           self.exceptions.get_exception(i.start, i.end - 1))
        if (!excepts.isEmpty()) {
            this.exceptions.add(excepts, this.basicBlocks);
            for (DEXBasicBlock bb : basicBlocks.getAll()) {
                ExceptionAnalysis ea = this.exceptions.getException(
                        bb.getStart(), bb.getEnd() - 1);
                if (ea != null) bb.setExceptionAnalysis(ea);
            }
        }
    }

    /**
     * 1:1 port of {@code dex.determineException}.  Builds the
     * exception-entry list expected by {@link Exceptions#add}: each
     * entry is {@code [start, end, List<[typeName, handlerAddr]>]}
     * with all addresses already converted from 16-bit code units to
     * byte offsets (matching python's {@code * 2} promotion).
     */
    private static List<Object[]> determineException(
            com.jandroguard.core.dex.DalvikCode code) {
        List<Object[]> excepts = new ArrayList<>();
        if (code.getTriesSize() <= 0) return excepts;
        com.jandroguard.core.dex.DalvikCode.TryItem[] tries = code.getTries();
        if (tries == null) return excepts;
        for (com.jandroguard.core.dex.DalvikCode.TryItem t : tries) {
            com.jandroguard.core.dex.DalvikCode.EncodedCatchHandler h =
                    code.getHandler(t.getHandlerOff());
            if (h == null) continue;
            int startByte = t.getStartAddr() * 2;
            int endByte = startByte + t.getInsnCount() * 2 - 1;
            List<Object[]> handlers = new ArrayList<>();
            for (com.jandroguard.core.dex.DalvikCode.TypeAddrPair pair : h.getHandlers()) {
                handlers.add(new Object[]{pair.getTypeName(), pair.getAddr() * 2});
            }
            if (h.getCatchAllAddr() >= 0) {
                // Python uses "Ljava/lang/Throwable;" as the canonical
                // catch-all type literal; mirror verbatim.
                handlers.add(new Object[]{"Ljava/lang/Throwable;", h.getCatchAllAddr() * 2});
            }
            excepts.add(new Object[]{startByte, endByte, handlers});
        }
        return excepts;
    }

    /**
     * Mirrors python's {@code BasicOPCODES} – the set of opcodes that
     * end a basic block.
     */
    private static boolean isBranchOpcode(int op) {
        if (op == 0x27 || (0x0E <= op && op <= 0x11)) return true; // throw / return*
        if (0x28 <= op && op <= 0x2A) return true;                  // goto*
        if (0x32 <= op && op <= 0x3D) return true;                  // if*
        if (op == 0x2B || op == 0x2C) return true;                  // {packed,sparse}-switch
        return false;
    }

    /**
     * 1:1 port of {@code dex.determineNext}: given a branch instruction
     * at byte offset {@code curIdx}, return the list of *byte* offsets
     * the instruction may transfer control to.  An offset of {@code -1}
     * marks an exit ({@code throw} / {@code return*}).
     *
     * <p>For packed/sparse switches the payload is looked up via
     * {@code insByOff} – the dex spec guarantees switch payloads are
     * 4-byte-aligned so we accept any non-zero alignment slack as a
     * malformed-bytecode signal (mirrors python's "assume stuff and
     * add N bytes" warning) and probe both candidates.</p>
     */
    private static List<Integer> determineNext(Instruction i, int curIdx,
                                               Map<Integer, Instruction> insByOff) {
        int op = i.getOpValue();
        List<Integer> result = new ArrayList<>();
        if (op == 0x27 || (0x0E <= op && op <= 0x11)) {
            result.add(-1);
        } else if (0x28 <= op && op <= 0x2A) {
            result.add(i.getRefOffset() * 2 + curIdx);
        } else if (0x32 <= op && op <= 0x3D) {
            result.add(curIdx + i.getLength());
            result.add(i.getRefOffset() * 2 + curIdx);
        } else if (op == 0x2B || op == 0x2C) {
            // Fall-through always comes first (matches python's `x =
            // [cur_idx + i.get_length()]` initial seed).
            result.add(curIdx + i.getLength());

            int off = i.getRefOffset() * 2;
            int payloadAddr = off + curIdx;
            // The dex spec aligns switch payloads to 4 bytes – emit
            // the same warning python does and probe the +N candidate
            // when the upstream offset is misaligned.
            int remaining = payloadAddr & 3;
            int padding = (remaining == 0) ? 0 : (4 - remaining);
            Instruction payload = insByOff.get(payloadAddr + padding);
            if (payload != null
                    && (payload.getOpValue() == 0x0100
                            || payload.getOpValue() == 0x0200)) {
                for (int target : payload.getSwitchTargets()) {
                    result.add(target * 2 + curIdx);
                }
            }
            // Otherwise we fall through to a switch-with-no-cases the
            // dad/ pipeline will treat as a single-default block.
        }
        return result;
    }

    @Override
    public String toString() {
        if (external) {
            return "<MethodAnalysis " + externalMethod + ">";
        }
        return "<MethodAnalysis " + method + ">";
    }

    // ---- XREF record types ----

    public static class MethodXref {
        private final ClassAnalysis classObj;
        private final MethodAnalysis methodObj;
        private final int offset;

        public MethodXref(ClassAnalysis classObj, MethodAnalysis methodObj, int offset) {
            this.classObj = classObj;
            this.methodObj = methodObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public MethodAnalysis getMethodObj() { return methodObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MethodXref)) return false;
            MethodXref that = (MethodXref) o;
            return offset == that.offset && classObj == that.classObj && methodObj == that.methodObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj),
                    System.identityHashCode(methodObj), offset);
        }
    }

    public static class FieldXref {
        private final ClassAnalysis classObj;
        private final FieldAnalysis fieldObj;
        private final int offset;

        public FieldXref(ClassAnalysis classObj, FieldAnalysis fieldObj, int offset) {
            this.classObj = classObj;
            this.fieldObj = fieldObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public FieldAnalysis getFieldObj() { return fieldObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FieldXref)) return false;
            FieldXref that = (FieldXref) o;
            return offset == that.offset && classObj == that.classObj && fieldObj == that.fieldObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj),
                    System.identityHashCode(fieldObj), offset);
        }
    }

    public static class ClassXref {
        private final ClassAnalysis classObj;
        private final int offset;

        public ClassXref(ClassAnalysis classObj, int offset) {
            this.classObj = classObj;
            this.offset = offset;
        }

        public ClassAnalysis getClassObj() { return classObj; }
        public int getOffset() { return offset; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ClassXref)) return false;
            ClassXref that = (ClassXref) o;
            return offset == that.offset && classObj == that.classObj;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(System.identityHashCode(classObj), offset);
        }
    }
}
