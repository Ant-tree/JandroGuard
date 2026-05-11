package com.jandroguard.decompiler.dad;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.instruction.ArrayLengthExpression;
import com.jandroguard.decompiler.dad.instruction.ArrayLoadExpression;
import com.jandroguard.decompiler.dad.instruction.ArrayStoreInstruction;
import com.jandroguard.decompiler.dad.instruction.AssignExpression;
import com.jandroguard.decompiler.dad.instruction.BaseClass;
import com.jandroguard.decompiler.dad.instruction.BinaryCompExpression;
import com.jandroguard.decompiler.dad.instruction.BinaryExpression;
import com.jandroguard.decompiler.dad.instruction.BinaryExpression2Addr;
import com.jandroguard.decompiler.dad.instruction.BinaryExpressionLit;
import com.jandroguard.decompiler.dad.instruction.CastExpression;
import com.jandroguard.decompiler.dad.instruction.CheckCastExpression;
import com.jandroguard.decompiler.dad.instruction.ConditionalExpression;
import com.jandroguard.decompiler.dad.instruction.ConditionalZExpression;
import com.jandroguard.decompiler.dad.instruction.Constant;
import com.jandroguard.decompiler.dad.instruction.FillArrayExpression;
import com.jandroguard.decompiler.dad.instruction.FilledArrayExpression;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.MonitorEnterExpression;
import com.jandroguard.decompiler.dad.instruction.MonitorExitExpression;
import com.jandroguard.decompiler.dad.instruction.MoveExceptionExpression;
import com.jandroguard.decompiler.dad.instruction.MoveExpression;
import com.jandroguard.decompiler.dad.instruction.MoveResultExpression;
import com.jandroguard.decompiler.dad.instruction.UnaryExpression;
import com.jandroguard.decompiler.dad.instruction.NewArrayExpression;
import com.jandroguard.decompiler.dad.instruction.NewInstance;
import com.jandroguard.decompiler.dad.instruction.NopExpression;
import com.jandroguard.decompiler.dad.instruction.ReturnInstruction;
import com.jandroguard.decompiler.dad.instruction.InstanceExpression;
import com.jandroguard.decompiler.dad.instruction.InstanceInstruction;
import com.jandroguard.decompiler.dad.instruction.InvokeDirectInstruction;
import com.jandroguard.decompiler.dad.instruction.InvokeInstruction;
import com.jandroguard.decompiler.dad.instruction.InvokeRangeInstruction;
import com.jandroguard.decompiler.dad.instruction.InvokeStaticInstruction;
import com.jandroguard.decompiler.dad.instruction.StaticExpression;
import com.jandroguard.decompiler.dad.instruction.StaticInstruction;
import com.jandroguard.decompiler.dad.instruction.SwitchExpression;
import com.jandroguard.decompiler.dad.instruction.ThisParam;
import com.jandroguard.decompiler.dad.instruction.ThrowExpression;
import com.jandroguard.decompiler.dad.instruction.Variable;

import com.jandroguard.core.dex.FieldIdItem;
import com.jandroguard.core.dex.MethodIdItem;

/**
 * 1:1 port of {@code androguard/decompiler/opcode_ins.py}.
 *
 * <p>Lowers Dalvik bytecode instructions to the {@link
 * com.jandroguard.decompiler.dad.instruction IR} via a 256-entry
 * dispatch table ({@link #INSTRUCTION_SET}).  Each Python
 * {@code <opcode>(ins, vmap)} function becomes a static method with
 * the same name on this class.</p>
 *
 * <p>The port lands batch-by-batch (B4-1..B4-N).  This file currently
 * carries the operator helpers ({@link #getVariables}, {@link
 * #assignConst}, {@link #assignCmp}, {@link #loadArrayExp}, {@link
 * #storeArrayInst}, {@link #assignCastExp}, {@link #assignBinaryExp},
 * {@link #assignBinary2AddrExp}, {@link #assignLit}); per-opcode
 * handlers + the dispatch table arrive in subsequent batches.</p>
 *
 * <p>{@code vmap} is shaped exactly like Python's {@code dict}: keys
 * are register identifiers (typically {@link Integer}), values are
 * the {@link Variable} (or other {@link IRForm}) that represents the
 * register at that point in the program.</p>
 */
public final class OpcodeIns {

    private static final Logger logger = LoggerFactory.getLogger(OpcodeIns.class);

    private OpcodeIns() {}

    /**
     * 1:1 port of {@code get_variables(vmap, *variables)}.
     *
     * <p>Resolve a list of register identifiers to their corresponding
     * {@link Variable} IR nodes, creating fresh ones (and registering
     * them in {@code vmap}) when an identifier is seen for the first
     * time.  Returns the single resolved IR when called with one id,
     * or an ordered {@code List<IRForm>} when called with several –
     * matches Python's overload-via-tuple-unpacking convention.</p>
     */
    public static Object getVariables(Map<Object, IRForm> vmap, Object... variables) {
        List<IRForm> res = new ArrayList<>(variables.length);
        for (Object id : variables) {
            res.add(vmap.computeIfAbsent(id, k -> new Variable(k)));
        }
        if (res.size() == 1) {
            return res.get(0);
        }
        return res;
    }

    /**
     * Java-friendly typed wrapper around {@link #getVariables}: callers
     * that know they're asking for one register get a single IR back
     * without an Object cast.  Equivalent to Python's single-arg form.
     */
    public static IRForm getVariable(Map<Object, IRForm> vmap, Object variable) {
        return vmap.computeIfAbsent(variable, k -> new Variable(k));
    }

    /** 1:1 port of {@code assign_const}. */
    public static AssignExpression assignConst(Object dest_reg, IRForm cst,
                                               Map<Object, IRForm> vmap) {
        return new AssignExpression(getVariable(vmap, dest_reg), cst);
    }

    /** 1:1 port of {@code assign_cmp}. */
    public static AssignExpression assignCmp(Object val_a, Object val_b, Object val_c,
                                             String cmp_type, Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, val_a);
        IRForm reg_b = getVariable(vmap, val_b);
        IRForm reg_c = getVariable(vmap, val_c);
        BinaryCompExpression exp = new BinaryCompExpression(Op.CMP, reg_b, reg_c, cmp_type);
        return new AssignExpression(reg_a, exp);
    }

    /** 1:1 port of {@code load_array_exp}. */
    public static AssignExpression loadArrayExp(Object val_a, Object val_b, Object val_c,
                                                String ar_type, Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, val_a);
        IRForm reg_b = getVariable(vmap, val_b);
        IRForm reg_c = getVariable(vmap, val_c);
        return new AssignExpression(reg_a, new ArrayLoadExpression(reg_b, reg_c, ar_type));
    }

    /** 1:1 port of {@code store_array_inst}. */
    public static ArrayStoreInstruction storeArrayInst(Object val_a, Object val_b, Object val_c,
                                                       String ar_type, Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, val_a);
        IRForm reg_b = getVariable(vmap, val_b);
        IRForm reg_c = getVariable(vmap, val_c);
        return new ArrayStoreInstruction(reg_a, reg_b, reg_c, ar_type);
    }

    /** 1:1 port of {@code assign_cast_exp}. */
    public static AssignExpression assignCastExp(Object val_a, Object val_b,
                                                 String val_op, String op_type,
                                                 Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, val_a);
        IRForm reg_b = getVariable(vmap, val_b);
        return new AssignExpression(reg_a, new CastExpression(val_op, op_type, reg_b));
    }

    /**
     * 1:1 port of {@code assign_binary_exp(ins, val_op, op_type, vmap)}.
     *
     * <p>Reads {@code ins.AA / ins.BB / ins.CC} (F23x format).  We
     * accept three pre-extracted register ids instead of an
     * {@link DexIns} so this helper stays trivial to call from any
     * future format wrapper.</p>
     */
    public static AssignExpression assignBinaryExp(Object aa, Object bb, Object cc,
                                                   String val_op, String op_type,
                                                   Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, aa);
        IRForm reg_b = getVariable(vmap, bb);
        IRForm reg_c = getVariable(vmap, cc);
        return new AssignExpression(reg_a, new BinaryExpression(val_op, reg_b, reg_c, op_type));
    }

    /**
     * 1:1 port of {@code assign_binary_2addr_exp(ins, val_op, op_type, vmap)}.
     *
     * <p>Reads {@code ins.A / ins.B} (F12x format).</p>
     */
    public static AssignExpression assignBinary2AddrExp(Object a, Object b,
                                                        String val_op, String op_type,
                                                        Map<Object, IRForm> vmap) {
        IRForm reg_a = getVariable(vmap, a);
        IRForm reg_b = getVariable(vmap, b);
        return new AssignExpression(reg_a, new BinaryExpression2Addr(val_op, reg_a, reg_b, op_type));
    }

    /** 1:1 port of {@code assign_lit(op_type, val_cst, val_a, val_b, vmap)}. */
    public static AssignExpression assignLit(String op_type, Object val_cst,
                                             Object val_a, Object val_b,
                                             Map<Object, IRForm> vmap) {
        Constant cst = new Constant(val_cst, "I");
        IRForm var_a = getVariable(vmap, val_a);
        IRForm var_b = getVariable(vmap, val_b);
        return new AssignExpression(var_a, new BinaryExpressionLit(op_type, var_b, cst));
    }

    // =====================================================================
    //  Per-opcode handlers (Batch B4-2: nop / move family / return family)
    //  Each Python module-level def becomes a static method here.  The
    //  function name (and any oddities like {@code return_reg}'s
    //  underscore) tracks Python verbatim for cross-referencing.
    // =====================================================================

    /** {@code nop} – F10x. */
    public static NopExpression nop(DexIns ins, Map<Object, IRForm> vmap) {
        return new NopExpression();
    }

    /** {@code move vA, vB} – F12x. */
    public static MoveExpression move(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Move {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.A());
        IRForm reg_b = getVariable(vmap, ins.B());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move/from16 vAA, vBBBB} – F22x. */
    public static MoveExpression movefrom16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveFrom16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move/16 vAAAA, vBBBB} – F32x. */
    public static MoveExpression move16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Move16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AAAA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-wide vA, vB} – F12x. */
    public static MoveExpression movewide(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveWide {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.A());
        IRForm reg_b = getVariable(vmap, ins.B());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-wide/from16 vAA, vBBBB} – F22x. */
    public static MoveExpression movewidefrom16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveWideFrom16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-wide/16 vAAAA, vBBBB} – F32x. */
    public static MoveExpression movewide16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveWide16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AAAA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-object vA, vB} – F12x. */
    public static MoveExpression moveobject(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveObject {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.A());
        IRForm reg_b = getVariable(vmap, ins.B());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-object/from16 vAA, vBBBB} – F22x. */
    public static MoveExpression moveobjectfrom16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveObjectFrom16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-object/16 vAAAA, vBBBB} – F32x. */
    public static MoveExpression moveobject16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MoveObject16 {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AAAA());
        IRForm reg_b = getVariable(vmap, ins.BBBB());
        return new MoveExpression(reg_a, reg_b);
    }

    /** {@code move-result vAA} – F11x; {@code ret} is the upstream invoke's pending result IR. */
    public static MoveResultExpression moveresult(DexIns ins, Map<Object, IRForm> vmap, IRForm ret) {
        logger.debug("MoveResult {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new MoveResultExpression(reg_a, ret);
    }

    /** {@code move-result-wide vAA} – F11x. */
    public static MoveResultExpression moveresultwide(DexIns ins, Map<Object, IRForm> vmap, IRForm ret) {
        logger.debug("MoveResultWide {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new MoveResultExpression(reg_a, ret);
    }

    /** {@code move-result-object vAA} – F11x. */
    public static MoveResultExpression moveresultobject(DexIns ins, Map<Object, IRForm> vmap, IRForm ret) {
        logger.debug("MoveResultObject {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new MoveResultExpression(reg_a, ret);
    }

    /** {@code move-exception vAA} – F11x.  {@code _type} is the catch handler's exception type. */
    public static MoveExceptionExpression moveexception(DexIns ins, Map<Object, IRForm> vmap, String _type) {
        logger.debug("MoveException {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        reg_a.setType(_type);
        return new MoveExceptionExpression(reg_a, _type);
    }

    /** {@code return-void} – F10x. */
    public static ReturnInstruction returnvoid(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ReturnVoid {}", ins.getOutput());
        return new ReturnInstruction(null);
    }

    /**
     * {@code return vAA} – F11x.  Named {@code returnReg} on the Java
     * side because {@code return} is a Java keyword (matches Python's
     * {@code return_reg} dodge for the same reason).
     */
    public static ReturnInstruction returnReg(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Return {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new ReturnInstruction(reg_a);
    }

    /** {@code return-wide vAA} – F11x. */
    public static ReturnInstruction returnwide(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ReturnWide {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new ReturnInstruction(reg_a);
    }

    /** {@code return-object vAA} – F11x. */
    public static ReturnInstruction returnobject(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ReturnObject {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new ReturnInstruction(reg_a);
    }

    // =====================================================================
    //  B4-3: const family (11 handlers)
    // =====================================================================

    /** {@code const/4 vA, #+B} – F11n. */
    public static AssignExpression const4(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Const4 : {}", ins.getOutput());
        Constant cst = new Constant(ins.B(), "I");
        return assignConst(ins.A(), cst, vmap);
    }

    /** {@code const/16 vAA, #+BBBB} – F21s. */
    public static AssignExpression const16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Const16 : {}", ins.getOutput());
        Constant cst = new Constant(ins.BBBB(), "I");
        return assignConst(ins.AA(), cst, vmap);
    }

    /**
     * {@code const vAA, #+BBBBBBBB} – F31i.  Renamed {@code constInt}
     * on the Java side (Python's {@code const} clashes with no Java
     * keyword but the dispatch table will use this name in lieu of
     * Python's bare {@code const}).
     */
    public static AssignExpression constInt(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Const : {}", ins.getOutput());
        Constant cst = new Constant(ins.BBBBBBBB(), "I");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const/high16 vAA, #+BBBB0000} – F21h. */
    public static AssignExpression consthigh16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstHigh16 : {}", ins.getOutput());
        Constant cst = new Constant(ins.BBBB(), "I");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-wide/16 vAA, #+BBBB} – F21s.  Sign-extends a
     *  16-bit signed literal to 64 bits; reads via the long-returning
     *  accessor so the wide literal isn't narrowed on the way out. */
    public static AssignExpression constwide16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstWide16 : {}", ins.getOutput());
        Constant cst = new Constant(ins.literalLong(), "J");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-wide/32 vAA, #+BBBBBBBB} – F31i.  Sign-extends a
     *  32-bit signed literal to 64 bits; using {@link DexIns#BBBBBBBB()}
     *  would sign-flip {@code Integer.MIN_VALUE}-class values when the
     *  result is then stored as a long. */
    public static AssignExpression constwide32(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstWide32 : {}", ins.getOutput());
        Constant cst = new Constant(ins.literalLong(), "J");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-wide vAA, #+BBBBBBBBBBBBBBBB} – F51l. */
    public static AssignExpression constwide(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstWide : {}", ins.getOutput());
        Constant cst = new Constant(ins.BBBBBBBBBBBBBBBB(), "J");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-wide/high16 vAA, #+BBBB000000000000} – F21h.  The
     *  dex parser does the {@code BBBB << 48} shift up front (see
     *  Instruction.java F21h with opcode 0x19), so we just grab the
     *  resulting 64-bit literal and hand it to {@link Constant}.
     *  Previously this used {@link DexIns#BBBB()}, whose {@code (int)
     *  lit} narrowing silently truncated {@code Long.MIN_VALUE}-class
     *  values to {@code Integer.MIN_VALUE}. */
    public static AssignExpression constwidehigh16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstWideHigh16 : {}", ins.getOutput());
        Constant cst = new Constant(ins.literalLong(), "J");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-string vAA} – F21c. */
    public static AssignExpression conststring(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstString : {}", ins.getOutput());
        Constant cst = new Constant(ins.getRawString(), "Ljava/lang/String;");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-string/jumbo vAA} – F31c. */
    public static AssignExpression conststringjumbo(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstStringJumbo {}", ins.getOutput());
        Constant cst = new Constant(ins.getRawString(), "Ljava/lang/String;");
        return assignConst(ins.AA(), cst, vmap);
    }

    /** {@code const-class vAA, type@BBBB} – F21c. */
    public static AssignExpression constclass(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ConstClass : {}", ins.getOutput());
        Constant cst = new Constant(
                Util.getType(ins.getString()),
                "Ljava/lang/Class;",
                null,
                ins.getString());
        return assignConst(ins.AA(), cst, vmap);
    }

    // =====================================================================
    //  B4-4: monitor / check-cast / instance-of / array ops / new* / throw
    //        (12 handlers)
    // =====================================================================

    /** {@code monitor-enter vAA} – F11x. */
    public static MonitorEnterExpression monitorenter(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MonitorEnter : {}", ins.getOutput());
        return new MonitorEnterExpression(getVariable(vmap, ins.AA()));
    }

    /** {@code monitor-exit vAA} – F11x. */
    public static MonitorExitExpression monitorexit(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MonitorExit : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.AA());
        return new MonitorExitExpression(a);
    }

    /** {@code check-cast vAA} – F21c. */
    public static AssignExpression checkcast(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CheckCast: {}", ins.getOutput());
        String castType = Util.getType(ins.getTranslatedKind());
        IRForm castVar = getVariable(vmap, ins.AA());
        CheckCastExpression castExpr = new CheckCastExpression(castVar, castType, ins.getTranslatedKind());
        return new AssignExpression(castVar, castExpr);
    }

    /** {@code instance-of vA, vB} – F22c. */
    public static AssignExpression instanceof_(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("InstanceOf : {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.A());
        IRForm reg_b = getVariable(vmap, ins.B());
        BaseClass reg_c = new BaseClass(
                Util.getType(ins.getTranslatedKind()),
                ins.getTranslatedKind());
        BinaryExpression exp = new BinaryExpression("instanceof", reg_b, reg_c, "Z");
        return new AssignExpression(reg_a, exp);
    }

    /** {@code array-length vA, vB} – F12x. */
    public static AssignExpression arraylength(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ArrayLength: {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.A());
        IRForm reg_b = getVariable(vmap, ins.B());
        return new AssignExpression(reg_a, new ArrayLengthExpression(reg_b));
    }

    /** {@code new-instance vAA} – F21c. */
    public static AssignExpression newinstance(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("NewInstance : {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        String ins_type = ins.getResolvedType();
        return new AssignExpression(reg_a, new NewInstance(ins_type));
    }

    /** {@code new-array vA, vB} – F22c. */
    public static AssignExpression newarray(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("NewArray : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        NewArrayExpression exp = new NewArrayExpression(b, ins.getResolvedType());
        return new AssignExpression(a, exp);
    }

    /** {@code filled-new-array {vD,vE,vF,vG,vA}} – F35c. */
    public static AssignExpression fillednewarray(DexIns ins, Map<Object, IRForm> vmap, IRForm ret) {
        logger.debug("FilledNewArray : {}", ins.getOutput());
        IRForm c = getVariable(vmap, ins.C());
        IRForm d = getVariable(vmap, ins.D());
        IRForm e = getVariable(vmap, ins.E());
        IRForm f = getVariable(vmap, ins.F());
        IRForm g = getVariable(vmap, ins.G());
        String array_type = ins.getResolvedType();
        // Python: [c, d, e, f, g][: ins.A] – take first A elements.
        java.util.List<IRForm> all = java.util.Arrays.asList(c, d, e, f, g);
        int count = ins.A();
        java.util.List<IRForm> sliced = new ArrayList<>(all.subList(0, Math.max(0, Math.min(count, all.size()))));
        FilledArrayExpression exp = new FilledArrayExpression(count, array_type, sliced);
        return new AssignExpression(ret, exp);
    }

    /** {@code filled-new-array/range {vCCCC..vNNNN}} – F3rc. */
    public static AssignExpression fillednewarrayrange(DexIns ins, Map<Object, IRForm> vmap, IRForm ret) {
        logger.debug("FilledNewArrayRange : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.AA());
        IRForm c = getVariable(vmap, ins.CCCC());
        IRForm n = getVariable(vmap, ins.NNNN());
        String array_type = ins.getResolvedType();
        // Python passes [c, n] verbatim (only two elements regardless of
        // the actual range length – upstream quirk we faithfully mirror).
        FilledArrayExpression exp = new FilledArrayExpression(a, array_type, java.util.Arrays.asList(c, n));
        return new AssignExpression(ret, exp);
    }

    /** {@code fill-array-data vAA, +BBBBBBBB} – F31t. */
    public static FillArrayExpression fillarraydata(DexIns ins, Map<Object, IRForm> vmap, Object value) {
        logger.debug("FillArrayData : {}", ins.getOutput());
        return new FillArrayExpression(getVariable(vmap, ins.AA()), value);
    }

    /**
     * {@code fill-array-data-payload} – defined in Python but not in
     * INSTRUCTION_SET (the dispatch never reaches here).  Mirrors
     * Python's {@code FillArrayExpression(None)} – which itself is
     * malformed (the Python ctor needs two args) – and would raise
     * {@link NullPointerException} if ever invoked.
     */
    public static FillArrayExpression fillarraydatapayload(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("FillArrayDataPayload : {}", ins.getOutput());
        // Python: return FillArrayExpression(None)  – broken upstream;
        // never dispatched from INSTRUCTION_SET, so this NPE is unreachable
        // in practice.
        return new FillArrayExpression(null, null);
    }

    /** {@code throw vAA} – F11x. */
    public static ThrowExpression throwOp(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("Throw : {}", ins.getOutput());
        return new ThrowExpression(getVariable(vmap, ins.AA()));
    }

    // =====================================================================
    //  B4-5: control flow – goto / switch / cmp / if (22 handlers)
    // =====================================================================

    /** {@code goto +AA} – F10t.  Lowered to a no-op IR; control flow handles the jump. */
    public static NopExpression goto_(DexIns ins, Map<Object, IRForm> vmap) {
        return new NopExpression();
    }

    /** {@code goto/16 +AAAA} – F20t. */
    public static NopExpression goto16(DexIns ins, Map<Object, IRForm> vmap) {
        return new NopExpression();
    }

    /** {@code goto/32 +AAAAAAAA} – F30t. */
    public static NopExpression goto32(DexIns ins, Map<Object, IRForm> vmap) {
        return new NopExpression();
    }

    /** {@code packed-switch vAA, +BBBBBBBB} – F31t. */
    public static SwitchExpression packedswitch(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("PackedSwitch : {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new SwitchExpression(reg_a, ins.BBBBBBBB());
    }

    /** {@code sparse-switch vAA, +BBBBBBBB} – F31t. */
    public static SwitchExpression sparseswitch(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("SparseSwitch : {}", ins.getOutput());
        IRForm reg_a = getVariable(vmap, ins.AA());
        return new SwitchExpression(reg_a, ins.BBBBBBBB());
    }

    /** {@code cmpl-float vAA, vBB, vCC} – F23x. */
    public static AssignExpression cmplfloat(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CmpglFloat : {}", ins.getOutput());
        return assignCmp(ins.AA(), ins.BB(), ins.CC(), "F", vmap);
    }

    /** {@code cmpg-float vAA, vBB, vCC} – F23x. */
    public static AssignExpression cmpgfloat(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CmpgFloat : {}", ins.getOutput());
        return assignCmp(ins.AA(), ins.BB(), ins.CC(), "F", vmap);
    }

    /** {@code cmpl-double vAA, vBB, vCC} – F23x. */
    public static AssignExpression cmpldouble(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CmplDouble : {}", ins.getOutput());
        return assignCmp(ins.AA(), ins.BB(), ins.CC(), "D", vmap);
    }

    /** {@code cmpg-double vAA, vBB, vCC} – F23x. */
    public static AssignExpression cmpgdouble(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CmpgDouble : {}", ins.getOutput());
        return assignCmp(ins.AA(), ins.BB(), ins.CC(), "D", vmap);
    }

    /** {@code cmp-long vAA, vBB, vCC} – F23x. */
    public static AssignExpression cmplong(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("CmpLong : {}", ins.getOutput());
        return assignCmp(ins.AA(), ins.BB(), ins.CC(), "J", vmap);
    }

    /** {@code if-eq vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression ifeq(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfEq : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.EQUAL, a, b);
    }

    /** {@code if-ne vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression ifne(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfNe : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.NEQUAL, a, b);
    }

    /** {@code if-lt vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression iflt(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfLt : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.LOWER, a, b);
    }

    /** {@code if-ge vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression ifge(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfGe : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.GEQUAL, a, b);
    }

    /** {@code if-gt vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression ifgt(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfGt : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.GREATER, a, b);
    }

    /** {@code if-le vA, vB, +CCCC} – F22t. */
    public static ConditionalExpression ifle(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfLe : {}", ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new ConditionalExpression(Op.LEQUAL, a, b);
    }

    /** {@code if-eqz vAA, +BBBB} – F21t. */
    public static ConditionalZExpression ifeqz(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfEqz : {}", ins.getOutput());
        return new ConditionalZExpression(Op.EQUAL, getVariable(vmap, ins.AA()));
    }

    /** {@code if-nez vAA, +BBBB} – F21t. */
    public static ConditionalZExpression ifnez(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfNez : {}", ins.getOutput());
        return new ConditionalZExpression(Op.NEQUAL, getVariable(vmap, ins.AA()));
    }

    /** {@code if-ltz vAA, +BBBB} – F21t. */
    public static ConditionalZExpression ifltz(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfLtz : {}", ins.getOutput());
        return new ConditionalZExpression(Op.LOWER, getVariable(vmap, ins.AA()));
    }

    /** {@code if-gez vAA, +BBBB} – F21t. */
    public static ConditionalZExpression ifgez(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfGez : {}", ins.getOutput());
        return new ConditionalZExpression(Op.GEQUAL, getVariable(vmap, ins.AA()));
    }

    /** {@code if-gtz vAA, +BBBB} – F21t. */
    public static ConditionalZExpression ifgtz(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfGtz : {}", ins.getOutput());
        return new ConditionalZExpression(Op.GREATER, getVariable(vmap, ins.AA()));
    }

    /** {@code if-lez vAA, +BBBB} – F21t. */
    public static ConditionalZExpression iflez(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("IfLez : {}", ins.getOutput());
        return new ConditionalZExpression(Op.LEQUAL, getVariable(vmap, ins.AA()));
    }

    // =====================================================================
    //  B4-6: array get / put (14 handlers)
    // =====================================================================

    /** {@code aget vAA, vBB, vCC} – F23x. */
    public static AssignExpression aget(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGet : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), null, vmap);
    }

    /** {@code aget-wide vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetwide(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetWide : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "W", vmap);
    }

    /** {@code aget-object vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetobject(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetObject : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "O", vmap);
    }

    /** {@code aget-boolean vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetboolean(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetBoolean : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "Z", vmap);
    }

    /** {@code aget-byte vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetbyte(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetByte : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "B", vmap);
    }

    /** {@code aget-char vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetchar(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetChar : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "C", vmap);
    }

    /** {@code aget-short vAA, vBB, vCC} – F23x. */
    public static AssignExpression agetshort(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AGetShort : {}", ins.getOutput());
        return loadArrayExp(ins.AA(), ins.BB(), ins.CC(), "S", vmap);
    }

    /** {@code aput vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aput(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APut : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), null, vmap);
    }

    /** {@code aput-wide vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputwide(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutWide : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "W", vmap);
    }

    /** {@code aput-object vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputobject(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutObject : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "O", vmap);
    }

    /** {@code aput-boolean vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputboolean(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutBoolean : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "Z", vmap);
    }

    /** {@code aput-byte vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputbyte(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutByte : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "B", vmap);
    }

    /** {@code aput-char vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputchar(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutChar : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "C", vmap);
    }

    /** {@code aput-short vAA, vBB, vCC} – F23x. */
    public static ArrayStoreInstruction aputshort(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("APutShort : {}", ins.getOutput());
        return storeArrayInst(ins.AA(), ins.BB(), ins.CC(), "S", vmap);
    }

    // =====================================================================
    //  B4-7: instance / static field accessors (28 handlers)
    //  Python's {@code klass, ftype, name = ins.cm.get_field(ins.<idx>)}
    //  unpacks a 3-element list returned by FieldIdItem.get_list().  In
    //  Java we read the same fields off the resolved {@link FieldIdItem}.
    // =====================================================================

    private static AssignExpression igetCommon(DexIns ins, Map<Object, IRForm> vmap, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        FieldIdItem field = ins.getField();
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        InstanceExpression exp = new InstanceExpression(b,
                field.getClassName(), field.getTypeName(), field.getName());
        return new AssignExpression(a, exp);
    }

    private static InstanceInstruction iputCommon(DexIns ins, Map<Object, IRForm> vmap, String label) {
        logger.debug("{} {}", label, ins.getOutput());
        FieldIdItem field = ins.getField();
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        return new InstanceInstruction(a, b,
                field.getClassName(), field.getTypeName(), field.getName());
    }

    private static AssignExpression sgetCommon(DexIns ins, Map<Object, IRForm> vmap, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        FieldIdItem field = ins.getField();
        StaticExpression exp = new StaticExpression(
                field.getClassName(), field.getTypeName(), field.getName());
        IRForm a = getVariable(vmap, ins.AA());
        return new AssignExpression(a, exp);
    }

    private static StaticInstruction sputCommon(DexIns ins, Map<Object, IRForm> vmap, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        FieldIdItem field = ins.getField();
        IRForm a = getVariable(vmap, ins.AA());
        return new StaticInstruction(a,
                field.getClassName(), field.getTypeName(), field.getName());
    }

    public static AssignExpression iget(DexIns ins, Map<Object, IRForm> vmap)         { return igetCommon(ins, vmap, "IGet"); }
    public static AssignExpression igetwide(DexIns ins, Map<Object, IRForm> vmap)     { return igetCommon(ins, vmap, "IGetWide"); }
    public static AssignExpression igetobject(DexIns ins, Map<Object, IRForm> vmap)   { return igetCommon(ins, vmap, "IGetObject"); }
    public static AssignExpression igetboolean(DexIns ins, Map<Object, IRForm> vmap)  { return igetCommon(ins, vmap, "IGetBoolean"); }
    public static AssignExpression igetbyte(DexIns ins, Map<Object, IRForm> vmap)     { return igetCommon(ins, vmap, "IGetByte"); }
    public static AssignExpression igetchar(DexIns ins, Map<Object, IRForm> vmap)     { return igetCommon(ins, vmap, "IGetChar"); }
    public static AssignExpression igetshort(DexIns ins, Map<Object, IRForm> vmap)    { return igetCommon(ins, vmap, "IGetShort"); }

    public static InstanceInstruction iput(DexIns ins, Map<Object, IRForm> vmap)        { return iputCommon(ins, vmap, "IPut"); }
    public static InstanceInstruction iputwide(DexIns ins, Map<Object, IRForm> vmap)    { return iputCommon(ins, vmap, "IPutWide"); }
    public static InstanceInstruction iputobject(DexIns ins, Map<Object, IRForm> vmap)  { return iputCommon(ins, vmap, "IPutObject"); }
    public static InstanceInstruction iputboolean(DexIns ins, Map<Object, IRForm> vmap) { return iputCommon(ins, vmap, "IPutBoolean"); }
    public static InstanceInstruction iputbyte(DexIns ins, Map<Object, IRForm> vmap)    { return iputCommon(ins, vmap, "IPutByte"); }
    public static InstanceInstruction iputchar(DexIns ins, Map<Object, IRForm> vmap)    { return iputCommon(ins, vmap, "IPutChar"); }
    public static InstanceInstruction iputshort(DexIns ins, Map<Object, IRForm> vmap)   { return iputCommon(ins, vmap, "IPutShort"); }

    public static AssignExpression sget(DexIns ins, Map<Object, IRForm> vmap)         { return sgetCommon(ins, vmap, "SGet"); }
    public static AssignExpression sgetwide(DexIns ins, Map<Object, IRForm> vmap)     { return sgetCommon(ins, vmap, "SGetWide"); }
    public static AssignExpression sgetobject(DexIns ins, Map<Object, IRForm> vmap)   { return sgetCommon(ins, vmap, "SGetObject"); }
    public static AssignExpression sgetboolean(DexIns ins, Map<Object, IRForm> vmap)  { return sgetCommon(ins, vmap, "SGetBoolean"); }
    public static AssignExpression sgetbyte(DexIns ins, Map<Object, IRForm> vmap)     { return sgetCommon(ins, vmap, "SGetByte"); }
    public static AssignExpression sgetchar(DexIns ins, Map<Object, IRForm> vmap)     { return sgetCommon(ins, vmap, "SGetChar"); }
    public static AssignExpression sgetshort(DexIns ins, Map<Object, IRForm> vmap)    { return sgetCommon(ins, vmap, "SGetShort"); }

    public static StaticInstruction sput(DexIns ins, Map<Object, IRForm> vmap)        { return sputCommon(ins, vmap, "SPut"); }
    public static StaticInstruction sputwide(DexIns ins, Map<Object, IRForm> vmap)    { return sputCommon(ins, vmap, "SPutWide"); }
    public static StaticInstruction sputobject(DexIns ins, Map<Object, IRForm> vmap)  { return sputCommon(ins, vmap, "SPutObject"); }
    public static StaticInstruction sputboolean(DexIns ins, Map<Object, IRForm> vmap) { return sputCommon(ins, vmap, "SPutBoolean"); }
    public static StaticInstruction sputbyte(DexIns ins, Map<Object, IRForm> vmap)    { return sputCommon(ins, vmap, "SPutByte"); }
    public static StaticInstruction sputchar(DexIns ins, Map<Object, IRForm> vmap)    { return sputCommon(ins, vmap, "SPutChar"); }
    public static StaticInstruction sputshort(DexIns ins, Map<Object, IRForm> vmap)   { return sputCommon(ins, vmap, "SPutShort"); }

    // =====================================================================
    //  B4-8: invoke family (10 handlers)
    // =====================================================================

    /**
     * 1:1 port of {@code get_args(vmap, param_type, largs)}.  Threads
     * through the param-type list pulling 1 or 2 (wide) registers per
     * parameter from {@code largs} and resolving them via
     * {@link #getVariables}.  Mirrors Python's special-case for the
     * single-parameter return: a one-element list whose only entry is
     * the resolved IR (instead of a bare IR).
     */
    public static List<Object> getArgs(Map<Object, IRForm> vmap,
                                       List<String> paramType,
                                       List<? extends Object> largs) {
        List<Object> args = new ArrayList<>();
        if (paramType.size() > largs.size()) {
            logger.warn("len(param_type) > len(largs) !");
            return args;
        }
        int numParam = 0;
        for (String type_ : paramType) {
            args.add(largs.get(numParam));
            numParam += Util.getTypeSize(type_);
        }
        // Python's quirk: when there is exactly one param, returns a
        // one-element list *containing* the resolved IR.  Otherwise,
        // unpacks the resolved IRs as the list itself.
        if (paramType.size() == 1) {
            List<Object> out = new ArrayList<>(1);
            out.add(getVariables(vmap, args.toArray()));
            return out;
        }
        Object resolved = getVariables(vmap, args.toArray());
        if (resolved instanceof List) {
            return (List<Object>) resolved;
        }
        // get_variables with 0-1 args returns the singleton; preserve.
        List<Object> out = new ArrayList<>(1);
        out.add(resolved);
        return out;
    }

    /**
     * Mirror of Python's {@code method.get_proto()} which returns a
     * 2-tuple {@code (params_with_parens_and_spaces, ret_type)}.
     * JandroGuard's {@link MethodIdItem#getDescriptor()} is concatenated
     * ("(II)V"), so we reconstruct the spaced form upstream's
     * {@link Util#getParamsType} expects.
     */
    private static String[] getProto(MethodIdItem method) {
        String descriptor = method.getDescriptor();
        int close = descriptor.indexOf(')');
        if (close < 0) return new String[]{"()", "V"};
        String paramsRaw = descriptor.substring(1, close);
        String retType = descriptor.substring(close + 1);
        // Walk paramsRaw to extract each type, then rejoin with spaces.
        List<String> types = new ArrayList<>();
        int i = 0;
        while (i < paramsRaw.length()) {
            int start = i;
            while (i < paramsRaw.length() && paramsRaw.charAt(i) == '[') i++;
            if (i >= paramsRaw.length()) break;
            char c = paramsRaw.charAt(i);
            if (c == 'L') {
                int semi = paramsRaw.indexOf(';', i);
                if (semi < 0) { i = paramsRaw.length(); break; }
                i = semi + 1;
            } else {
                i++;
            }
            types.add(paramsRaw.substring(start, i));
        }
        StringBuilder paramStr = new StringBuilder("(");
        for (int j = 0; j < types.size(); j++) {
            if (j > 0) paramStr.append(' ');
            paramStr.append(types.get(j));
        }
        paramStr.append(')');
        return new String[]{paramStr.toString(), retType};
    }

    /** Convenience: convert a list of register IDs (for /range invokes) to a List<Object>. */
    private static List<Object> rangeRegs(int start, int endInclusive) {
        List<Object> regs = new ArrayList<>(endInclusive - start + 1);
        for (int r = start; r <= endInclusive; r++) regs.add(r);
        return regs;
    }

    /**
     * Helper to coerce {@link #getArgs}'s return into a List of IRForms
     * (the invoke ctors take {@code List<? extends IRForm>}).
     */
    @SuppressWarnings("unchecked")
    private static List<IRForm> asIRList(List<Object> args) {
        List<IRForm> out = new ArrayList<>(args.size());
        for (Object a : args) out.add((IRForm) a);
        return out;
    }

    /** {@code invoke-virtual {vD,vE,vF,vG,vA}, meth@BBBB} – F35c. */
    public static AssignExpression invokevirtual(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeVirtual : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = java.util.Arrays.asList((Object) ins.D(), ins.E(), ins.F(), ins.G());
        List<Object> args = getArgs(vmap, param_type, largs);
        IRForm c = getVariable(vmap, ins.C());
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        InvokeInstruction exp = new InvokeInstruction(
                cls_name, name, c, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-super} – F35c. */
    public static AssignExpression invokesuper(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeSuper : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = java.util.Arrays.asList((Object) ins.D(), ins.E(), ins.F(), ins.G());
        List<Object> args = getArgs(vmap, param_type, largs);
        BaseClass superclass = new BaseClass("super");
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        InvokeInstruction exp = new InvokeInstruction(
                cls_name, name, superclass, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-direct} – F35c.  Special: void direct on non-{@link ThisParam} reuses the receiver as the assigned value. */
    public static AssignExpression invokedirect(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeDirect : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = java.util.Arrays.asList((Object) ins.D(), ins.E(), ins.F(), ins.G());
        List<Object> args = getArgs(vmap, param_type, largs);
        IRForm base = getVariable(vmap, ins.C());
        IRForm returned;
        if ("V".equals(ret_type)) {
            if (base instanceof ThisParam) {
                returned = null;
            } else {
                returned = base;
                ret.setTo(base);
            }
        } else {
            returned = ret.new_();
        }
        InvokeDirectInstruction exp = new InvokeDirectInstruction(
                cls_name, name, base, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-static} – F35c. */
    public static AssignExpression invokestatic(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeStatic : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = java.util.Arrays.asList(
                (Object) ins.C(), ins.D(), ins.E(), ins.F(), ins.G());
        List<Object> args = getArgs(vmap, param_type, largs);
        BaseClass base = new BaseClass(cls_name, method.getClassName());
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        InvokeStaticInstruction exp = new InvokeStaticInstruction(
                cls_name, name, base, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-interface} – F35c. */
    public static AssignExpression invokeinterface(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeInterface : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = java.util.Arrays.asList((Object) ins.D(), ins.E(), ins.F(), ins.G());
        List<Object> args = getArgs(vmap, param_type, largs);
        IRForm c = getVariable(vmap, ins.C());
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        InvokeInstruction exp = new InvokeInstruction(
                cls_name, name, c, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-virtual/range} – F3rc. */
    public static AssignExpression invokevirtualrange(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeVirtualRange : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = rangeRegs(ins.CCCC(), ins.NNNN());
        IRForm this_arg = getVariable(vmap, largs.get(0));
        List<Object> args = getArgs(vmap, param_type, largs.subList(1, largs.size()));
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        List<IRForm> allArgs = new ArrayList<>();
        allArgs.add(this_arg);
        allArgs.addAll(asIRList(args));
        InvokeRangeInstruction exp = new InvokeRangeInstruction(
                cls_name, name, ret_type, param_type, allArgs, method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-super/range} – F3rc. */
    public static AssignExpression invokesuperrange(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeSuperRange : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = rangeRegs(ins.CCCC(), ins.NNNN());
        List<Object> args = getArgs(vmap, param_type, largs.subList(1, largs.size()));
        IRForm base = getVariable(vmap, ins.CCCC());
        IRForm returned;
        if (!"V".equals(ret_type)) {
            returned = ret.new_();
        } else {
            returned = base;
            ret.setTo(base);
        }
        BaseClass superclass = new BaseClass("super");
        List<IRForm> allArgs = new ArrayList<>();
        allArgs.add(superclass);
        allArgs.addAll(asIRList(args));
        InvokeRangeInstruction exp = new InvokeRangeInstruction(
                cls_name, name, ret_type, param_type, allArgs, method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-direct/range} – F3rc. */
    public static AssignExpression invokedirectrange(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeDirectRange : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = rangeRegs(ins.CCCC(), ins.NNNN());
        IRForm this_arg = getVariable(vmap, largs.get(0));
        List<Object> args = getArgs(vmap, param_type, largs.subList(1, largs.size()));
        IRForm base = getVariable(vmap, ins.CCCC());
        IRForm returned;
        if (!"V".equals(ret_type)) {
            returned = ret.new_();
        } else {
            returned = base;
            ret.setTo(base);
        }
        List<IRForm> allArgs = new ArrayList<>();
        allArgs.add(this_arg);
        allArgs.addAll(asIRList(args));
        InvokeRangeInstruction exp = new InvokeRangeInstruction(
                cls_name, name, ret_type, param_type, allArgs, method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-static/range} – F3rc. */
    public static AssignExpression invokestaticrange(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeStaticRange : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = rangeRegs(ins.CCCC(), ins.NNNN());
        List<Object> args = getArgs(vmap, param_type, largs);
        BaseClass base = new BaseClass(cls_name, method.getClassName());
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        InvokeStaticInstruction exp = new InvokeStaticInstruction(
                cls_name, name, base, ret_type, param_type, asIRList(args), method.getTriple());
        return new AssignExpression(returned, exp);
    }

    /** {@code invoke-interface/range} – F3rc. */
    public static AssignExpression invokeinterfacerange(DexIns ins, Map<Object, IRForm> vmap, GenInvokeRetName ret) {
        logger.debug("InvokeInterfaceRange : {}", ins.getOutput());
        MethodIdItem method = ins.getMethod();
        String cls_name = Util.getType(method.getClassName());
        String name = method.getName();
        String[] proto = getProto(method);
        List<String> param_type = Util.getParamsType(proto[0]);
        String ret_type = proto[1];
        List<Object> largs = rangeRegs(ins.CCCC(), ins.NNNN());
        IRForm base_arg = getVariable(vmap, largs.get(0));
        List<Object> args = getArgs(vmap, param_type, largs.subList(1, largs.size()));
        IRForm returned = "V".equals(ret_type) ? null : ret.new_();
        List<IRForm> allArgs = new ArrayList<>();
        allArgs.add(base_arg);
        allArgs.addAll(asIRList(args));
        InvokeRangeInstruction exp = new InvokeRangeInstruction(
                cls_name, name, ret_type, param_type, allArgs, method.getTriple());
        return new AssignExpression(returned, exp);
    }

    // =====================================================================
    //  B4-9: unary ops (6 handlers, 0x7B-0x80)
    // =====================================================================

    private static AssignExpression unaryOp(DexIns ins, Map<Object, IRForm> vmap,
                                            String op, String type, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        IRForm a = getVariable(vmap, ins.A());
        IRForm b = getVariable(vmap, ins.B());
        UnaryExpression exp = new UnaryExpression(op, b, type);
        return new AssignExpression(a, exp);
    }

    /** {@code neg-int vA, vB} – F12x. */
    public static AssignExpression negint(DexIns ins, Map<Object, IRForm> vmap)    { return unaryOp(ins, vmap, Op.NEG, "I", "NegInt"); }
    /** {@code not-int vA, vB} – F12x. */
    public static AssignExpression notint(DexIns ins, Map<Object, IRForm> vmap)    { return unaryOp(ins, vmap, Op.NOT, "I", "NotInt"); }
    /** {@code neg-long vA, vB} – F12x. */
    public static AssignExpression neglong(DexIns ins, Map<Object, IRForm> vmap)   { return unaryOp(ins, vmap, Op.NEG, "J", "NegLong"); }
    /** {@code not-long vA, vB} – F12x. */
    public static AssignExpression notlong(DexIns ins, Map<Object, IRForm> vmap)   { return unaryOp(ins, vmap, Op.NOT, "J", "NotLong"); }
    /** {@code neg-float vA, vB} – F12x. */
    public static AssignExpression negfloat(DexIns ins, Map<Object, IRForm> vmap)  { return unaryOp(ins, vmap, Op.NEG, "F", "NegFloat"); }
    /** {@code neg-double vA, vB} – F12x. */
    public static AssignExpression negdouble(DexIns ins, Map<Object, IRForm> vmap) { return unaryOp(ins, vmap, Op.NEG, "D", "NegDouble"); }

    // =====================================================================
    //  B4-10: type conversions (15 handlers, 0x81-0x8F)
    //  All emit {@code (target) src} casts.  Op string is the bracketed
    //  Java type, op_type is the JVM descriptor letter.
    // =====================================================================

    private static AssignExpression castOp(DexIns ins, Map<Object, IRForm> vmap,
                                           String javaCast, String jvmType, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        return assignCastExp(ins.A(), ins.B(), javaCast, jvmType, vmap);
    }

    /** {@code int-to-long vA, vB}. */
    public static AssignExpression inttolong(DexIns ins, Map<Object, IRForm> vmap)     { return castOp(ins, vmap, "(long)",   "J", "IntToLong"); }
    /** {@code int-to-float vA, vB}. */
    public static AssignExpression inttofloat(DexIns ins, Map<Object, IRForm> vmap)    { return castOp(ins, vmap, "(float)",  "F", "IntToFloat"); }
    /** {@code int-to-double vA, vB}. */
    public static AssignExpression inttodouble(DexIns ins, Map<Object, IRForm> vmap)   { return castOp(ins, vmap, "(double)", "D", "IntToDouble"); }
    /** {@code long-to-int vA, vB}. */
    public static AssignExpression longtoint(DexIns ins, Map<Object, IRForm> vmap)     { return castOp(ins, vmap, "(int)",    "I", "LongToInt"); }
    /** {@code long-to-float vA, vB}. */
    public static AssignExpression longtofloat(DexIns ins, Map<Object, IRForm> vmap)   { return castOp(ins, vmap, "(float)",  "F", "LongToFloat"); }
    /** {@code long-to-double vA, vB}. */
    public static AssignExpression longtodouble(DexIns ins, Map<Object, IRForm> vmap)  { return castOp(ins, vmap, "(double)", "D", "LongToDouble"); }
    /** {@code float-to-int vA, vB}. */
    public static AssignExpression floattoint(DexIns ins, Map<Object, IRForm> vmap)    { return castOp(ins, vmap, "(int)",    "I", "FloatToInt"); }
    /** {@code float-to-long vA, vB}. */
    public static AssignExpression floattolong(DexIns ins, Map<Object, IRForm> vmap)   { return castOp(ins, vmap, "(long)",   "J", "FloatToLong"); }
    /** {@code float-to-double vA, vB}. */
    public static AssignExpression floattodouble(DexIns ins, Map<Object, IRForm> vmap) { return castOp(ins, vmap, "(double)", "D", "FloatToDouble"); }
    /** {@code double-to-int vA, vB}. */
    public static AssignExpression doubletoint(DexIns ins, Map<Object, IRForm> vmap)   { return castOp(ins, vmap, "(int)",    "I", "DoubleToInt"); }
    /** {@code double-to-long vA, vB}. */
    public static AssignExpression doubletolong(DexIns ins, Map<Object, IRForm> vmap)  { return castOp(ins, vmap, "(long)",   "J", "DoubleToLong"); }
    /** {@code double-to-float vA, vB}. */
    public static AssignExpression doubletofloat(DexIns ins, Map<Object, IRForm> vmap) { return castOp(ins, vmap, "(float)",  "F", "DoubleToFloat"); }
    /** {@code int-to-byte vA, vB}. */
    public static AssignExpression inttobyte(DexIns ins, Map<Object, IRForm> vmap)     { return castOp(ins, vmap, "(byte)",   "B", "IntToByte"); }
    /** {@code int-to-char vA, vB}. */
    public static AssignExpression inttochar(DexIns ins, Map<Object, IRForm> vmap)     { return castOp(ins, vmap, "(char)",   "C", "IntToChar"); }
    /** {@code int-to-short vA, vB}. */
    public static AssignExpression inttoshort(DexIns ins, Map<Object, IRForm> vmap)    { return castOp(ins, vmap, "(short)",  "S", "IntToShort"); }

    // =====================================================================
    //  B4-11: binary ops 3-reg (32 handlers, 0x90-0xAF)
    //  ushrint / ushrlong intentionally reuse Op.INTSHR / Op.LONGSHR
    //  (which are the same {@code >>} string as shr-*) – upstream
    //  quirk: the "logical vs arithmetic shift" distinction is lost in
    //  the writer's source output.  We mirror verbatim.
    // =====================================================================

    private static AssignExpression binOp(DexIns ins, Map<Object, IRForm> vmap,
                                          String op, String type, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        return assignBinaryExp(ins.AA(), ins.BB(), ins.CC(), op, type, vmap);
    }

    // int family
    public static AssignExpression addint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.ADD, "I", "AddInt"); }
    public static AssignExpression subint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.SUB, "I", "SubInt"); }
    public static AssignExpression mulint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.MUL, "I", "MulInt"); }
    public static AssignExpression divint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.DIV, "I", "DivInt"); }
    public static AssignExpression remint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.MOD, "I", "RemInt"); }
    public static AssignExpression andint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.AND, "I", "AndInt"); }
    public static AssignExpression orint(DexIns ins, Map<Object, IRForm> vmap)   { return binOp(ins, vmap, Op.OR,  "I", "OrInt"); }
    public static AssignExpression xorint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.XOR, "I", "XorInt"); }
    public static AssignExpression shlint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.INTSHL, "I", "ShlInt"); }
    public static AssignExpression shrint(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.INTSHR, "I", "ShrInt"); }
    public static AssignExpression ushrint(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.INTSHR, "I", "UShrInt"); }

    // long family
    public static AssignExpression addlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.ADD, "J", "AddLong"); }
    public static AssignExpression sublong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.SUB, "J", "SubLong"); }
    public static AssignExpression mullong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.MUL, "J", "MulLong"); }
    public static AssignExpression divlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.DIV, "J", "DivLong"); }
    public static AssignExpression remlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.MOD, "J", "RemLong"); }
    public static AssignExpression andlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.AND, "J", "AndLong"); }
    public static AssignExpression orlong(DexIns ins, Map<Object, IRForm> vmap)   { return binOp(ins, vmap, Op.OR,  "J", "OrLong"); }
    public static AssignExpression xorlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.XOR, "J", "XorLong"); }
    public static AssignExpression shllong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.LONGSHL, "J", "ShlLong"); }
    public static AssignExpression shrlong(DexIns ins, Map<Object, IRForm> vmap)  { return binOp(ins, vmap, Op.LONGSHR, "J", "ShrLong"); }
    public static AssignExpression ushrlong(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.LONGSHR, "J", "UShrLong"); }

    // float family
    public static AssignExpression addfloat(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.ADD, "F", "AddFloat"); }
    public static AssignExpression subfloat(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.SUB, "F", "SubFloat"); }
    public static AssignExpression mulfloat(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.MUL, "F", "MulFloat"); }
    public static AssignExpression divfloat(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.DIV, "F", "DivFloat"); }
    public static AssignExpression remfloat(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.MOD, "F", "RemFloat"); }

    // double family
    public static AssignExpression adddouble(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.ADD, "D", "AddDouble"); }
    public static AssignExpression subdouble(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.SUB, "D", "SubDouble"); }
    public static AssignExpression muldouble(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.MUL, "D", "MulDouble"); }
    public static AssignExpression divdouble(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.DIV, "D", "DivDouble"); }
    public static AssignExpression remdouble(DexIns ins, Map<Object, IRForm> vmap) { return binOp(ins, vmap, Op.MOD, "D", "RemDouble"); }

    // =====================================================================
    //  B4-12: binary 2addr ops (32 handlers, 0xB0-0xCF)
    //  Reads {@code ins.A / ins.B} (F12x); destination register is the
    //  same as the first source.
    // =====================================================================

    private static AssignExpression binOp2Addr(DexIns ins, Map<Object, IRForm> vmap,
                                               String op, String type, String label) {
        logger.debug("{} : {}", label, ins.getOutput());
        return assignBinary2AddrExp(ins.A(), ins.B(), op, type, vmap);
    }

    public static AssignExpression addint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.ADD, "I", "AddInt2Addr"); }
    public static AssignExpression subint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.SUB, "I", "SubInt2Addr"); }
    public static AssignExpression mulint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.MUL, "I", "MulInt2Addr"); }
    public static AssignExpression divint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.DIV, "I", "DivInt2Addr"); }
    public static AssignExpression remint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.MOD, "I", "RemInt2Addr"); }
    public static AssignExpression andint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.AND, "I", "AndInt2Addr"); }
    public static AssignExpression orint2addr(DexIns ins, Map<Object, IRForm> vmap)   { return binOp2Addr(ins, vmap, Op.OR,  "I", "OrInt2Addr"); }
    public static AssignExpression xorint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.XOR, "I", "XorInt2Addr"); }
    public static AssignExpression shlint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.INTSHL, "I", "ShlInt2Addr"); }
    public static AssignExpression shrint2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.INTSHR, "I", "ShrInt2Addr"); }
    public static AssignExpression ushrint2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.INTSHR, "I", "UShrInt2Addr"); }

    public static AssignExpression addlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.ADD, "J", "AddLong2Addr"); }
    public static AssignExpression sublong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.SUB, "J", "SubLong2Addr"); }
    public static AssignExpression mullong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.MUL, "J", "MulLong2Addr"); }
    public static AssignExpression divlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.DIV, "J", "DivLong2Addr"); }
    public static AssignExpression remlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.MOD, "J", "RemLong2Addr"); }
    public static AssignExpression andlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.AND, "J", "AndLong2Addr"); }
    public static AssignExpression orlong2addr(DexIns ins, Map<Object, IRForm> vmap)   { return binOp2Addr(ins, vmap, Op.OR,  "J", "OrLong2Addr"); }
    public static AssignExpression xorlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.XOR, "J", "XorLong2Addr"); }
    public static AssignExpression shllong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.LONGSHL, "J", "ShlLong2Addr"); }
    public static AssignExpression shrlong2addr(DexIns ins, Map<Object, IRForm> vmap)  { return binOp2Addr(ins, vmap, Op.LONGSHR, "J", "ShrLong2Addr"); }
    public static AssignExpression ushrlong2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.LONGSHR, "J", "UShrLong2Addr"); }

    public static AssignExpression addfloat2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.ADD, "F", "AddFloat2Addr"); }
    public static AssignExpression subfloat2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.SUB, "F", "SubFloat2Addr"); }
    public static AssignExpression mulfloat2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.MUL, "F", "MulFloat2Addr"); }
    public static AssignExpression divfloat2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.DIV, "F", "DivFloat2Addr"); }
    public static AssignExpression remfloat2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.MOD, "F", "RemFloat2Addr"); }

    public static AssignExpression adddouble2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.ADD, "D", "AddDouble2Addr"); }
    public static AssignExpression subdouble2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.SUB, "D", "subDouble2Addr"); }
    public static AssignExpression muldouble2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.MUL, "D", "MulDouble2Addr"); }
    public static AssignExpression divdouble2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.DIV, "D", "DivDouble2Addr"); }
    public static AssignExpression remdouble2addr(DexIns ins, Map<Object, IRForm> vmap) { return binOp2Addr(ins, vmap, Op.MOD, "D", "RemDouble2Addr"); }

    // =====================================================================
    //  B4-13: binary lit ops (19 handlers, 0xD0-0xE2)
    //  Most are direct {@link #assignLit} calls.  Three special cases:
    //   - rsubint / rsubintlit8: literal-on-the-left (cst SUB var) instead
    //     of the usual var OP cst.
    //   - addintlit8: when the literal is negative the upstream code
    //     rewrites it as {@code add (-cst, SUB)} – mirror exactly so the
    //     writer's source matches androguard's output bit-for-bit.
    // =====================================================================

    /** {@code add-int/lit16 vA, vB, #+CCCC} – F22s. */
    public static AssignExpression addintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AddIntLit16 : {}", ins.getOutput());
        return assignLit(Op.ADD, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    /** {@code rsub-int vA, vB, #+CCCC} – F22s.  Literal − register form. */
    public static AssignExpression rsubint(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("RSubInt : {}", ins.getOutput());
        IRForm var_a = getVariable(vmap, ins.A());
        IRForm var_b = getVariable(vmap, ins.B());
        Constant cst = new Constant(ins.CCCC(), "I");
        return new AssignExpression(var_a, new BinaryExpressionLit(Op.SUB, cst, var_b));
    }

    public static AssignExpression mulintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MulIntLit16 : {}", ins.getOutput());
        return assignLit(Op.MUL, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    public static AssignExpression divintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("DivIntLit16 : {}", ins.getOutput());
        return assignLit(Op.DIV, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    public static AssignExpression remintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("RemIntLit16 : {}", ins.getOutput());
        return assignLit(Op.MOD, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    public static AssignExpression andintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AndIntLit16 : {}", ins.getOutput());
        return assignLit(Op.AND, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    public static AssignExpression orintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("OrIntLit16 : {}", ins.getOutput());
        return assignLit(Op.OR, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    public static AssignExpression xorintlit16(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("XorIntLit16 : {}", ins.getOutput());
        return assignLit(Op.XOR, ins.CCCC(), ins.A(), ins.B(), vmap);
    }

    /**
     * {@code add-int/lit8 vAA, vBB, #+CC} – F22b.
     *
     * <p>Python rewrites a negative literal as a subtract of the
     * absolute value: {@code [(CC, ADD), (-CC, SUB)][CC < 0]}.  This
     * produces the same numeric result with a friendlier source-form
     * (e.g. {@code v0 - 5} instead of {@code v0 + -5}).</p>
     */
    public static AssignExpression addintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AddIntLit8 : {}", ins.getOutput());
        int cc = ins.CC();
        int literal = (cc < 0) ? -cc : cc;
        String op = (cc < 0) ? Op.SUB : Op.ADD;
        return assignLit(op, literal, ins.AA(), ins.BB(), vmap);
    }

    /** {@code rsub-int/lit8 vAA, vBB, #+CC} – F22b.  Literal − register form. */
    public static AssignExpression rsubintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("RSubIntLit8 : {}", ins.getOutput());
        IRForm var_a = getVariable(vmap, ins.AA());
        IRForm var_b = getVariable(vmap, ins.BB());
        Constant cst = new Constant(ins.CC(), "I");
        return new AssignExpression(var_a, new BinaryExpressionLit(Op.SUB, cst, var_b));
    }

    public static AssignExpression mulintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("MulIntLit8 : {}", ins.getOutput());
        return assignLit(Op.MUL, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression divintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("DivIntLit8 : {}", ins.getOutput());
        return assignLit(Op.DIV, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression remintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("RemIntLit8 : {}", ins.getOutput());
        return assignLit(Op.MOD, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression andintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("AndIntLit8 : {}", ins.getOutput());
        return assignLit(Op.AND, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression orintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("OrIntLit8 : {}", ins.getOutput());
        return assignLit(Op.OR, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression xorintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("XorIntLit8 : {}", ins.getOutput());
        return assignLit(Op.XOR, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression shlintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ShlIntLit8 : {}", ins.getOutput());
        return assignLit(Op.INTSHL, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression shrintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("ShrIntLit8 : {}", ins.getOutput());
        return assignLit(Op.INTSHR, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    public static AssignExpression ushrintlit8(DexIns ins, Map<Object, IRForm> vmap) {
        logger.debug("UShrIntLit8 : {}", ins.getOutput());
        return assignLit(Op.INTSHR, ins.CC(), ins.AA(), ins.BB(), vmap);
    }

    // =====================================================================
    //  B4-14: INSTRUCTION_SET[256] dispatch table
    // =====================================================================

    /**
     * Functional interface for the dispatch table.  Carries the four
     * possible call-site arguments so handlers with arity 2 / 3 can
     * coexist in a single array; unused slots are simply ignored by
     * the lambda.
     */
    @FunctionalInterface
    public interface OpcodeHandler {
        IRForm apply(DexIns ins, Map<Object, IRForm> vmap,
                     GenInvokeRetName ret, Object extra);
    }

    /**
     * 1:1 port of {@code INSTRUCTION_SET}.  Index by Dalvik opcode
     * (0x00-0xE2) to get the lowering function.  Slots that Python
     * fills with bare {@code nop} for "unused" opcodes do the same
     * here.  Past 0xE2 the array is shorter than 256 – mirrors
     * Python's smaller list.
     */
    public static final OpcodeHandler[] INSTRUCTION_SET = new OpcodeHandler[]{
            // 0x00
            (i, v, r, e) -> nop(i, v),
            (i, v, r, e) -> move(i, v),
            (i, v, r, e) -> movefrom16(i, v),
            (i, v, r, e) -> move16(i, v),
            (i, v, r, e) -> movewide(i, v),
            (i, v, r, e) -> movewidefrom16(i, v),
            (i, v, r, e) -> movewide16(i, v),
            (i, v, r, e) -> moveobject(i, v),
            (i, v, r, e) -> moveobjectfrom16(i, v),
            (i, v, r, e) -> moveobject16(i, v),
            // move-result*: Python passes gen_ret.last() (the existing
            // freshly-issued tmp var, not a new one).
            (i, v, r, e) -> moveresult(i, v, r.last()),
            (i, v, r, e) -> moveresultwide(i, v, r.last()),
            (i, v, r, e) -> moveresultobject(i, v, r.last()),
            (i, v, r, e) -> moveexception(i, v, (String) e),
            (i, v, r, e) -> returnvoid(i, v),
            (i, v, r, e) -> returnReg(i, v),
            // 0x10
            (i, v, r, e) -> returnwide(i, v),
            (i, v, r, e) -> returnobject(i, v),
            (i, v, r, e) -> const4(i, v),
            (i, v, r, e) -> const16(i, v),
            (i, v, r, e) -> constInt(i, v),
            (i, v, r, e) -> consthigh16(i, v),
            (i, v, r, e) -> constwide16(i, v),
            (i, v, r, e) -> constwide32(i, v),
            (i, v, r, e) -> constwide(i, v),
            (i, v, r, e) -> constwidehigh16(i, v),
            (i, v, r, e) -> conststring(i, v),
            (i, v, r, e) -> conststringjumbo(i, v),
            (i, v, r, e) -> constclass(i, v),
            (i, v, r, e) -> monitorenter(i, v),
            (i, v, r, e) -> monitorexit(i, v),
            (i, v, r, e) -> checkcast(i, v),
            // 0x20
            (i, v, r, e) -> instanceof_(i, v),
            (i, v, r, e) -> arraylength(i, v),
            (i, v, r, e) -> newinstance(i, v),
            (i, v, r, e) -> newarray(i, v),
            // filled-new-array*: Python passes gen_ret.new() (allocates a
            // fresh tmp var to receive the array reference).
            (i, v, r, e) -> fillednewarray(i, v, r.new_()),
            (i, v, r, e) -> fillednewarrayrange(i, v, r.new_()),
            (i, v, r, e) -> fillarraydata(i, v, e),
            (i, v, r, e) -> throwOp(i, v),
            (i, v, r, e) -> goto_(i, v),
            (i, v, r, e) -> goto16(i, v),
            (i, v, r, e) -> goto32(i, v),
            (i, v, r, e) -> packedswitch(i, v),
            (i, v, r, e) -> sparseswitch(i, v),
            (i, v, r, e) -> cmplfloat(i, v),
            (i, v, r, e) -> cmpgfloat(i, v),
            (i, v, r, e) -> cmpldouble(i, v),
            // 0x30
            (i, v, r, e) -> cmpgdouble(i, v),
            (i, v, r, e) -> cmplong(i, v),
            (i, v, r, e) -> ifeq(i, v),
            (i, v, r, e) -> ifne(i, v),
            (i, v, r, e) -> iflt(i, v),
            (i, v, r, e) -> ifge(i, v),
            (i, v, r, e) -> ifgt(i, v),
            (i, v, r, e) -> ifle(i, v),
            (i, v, r, e) -> ifeqz(i, v),
            (i, v, r, e) -> ifnez(i, v),
            (i, v, r, e) -> ifltz(i, v),
            (i, v, r, e) -> ifgez(i, v),
            (i, v, r, e) -> ifgtz(i, v),
            (i, v, r, e) -> iflez(i, v),
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> nop(i, v), // unused
            // 0x40
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> aget(i, v),
            (i, v, r, e) -> agetwide(i, v),
            (i, v, r, e) -> agetobject(i, v),
            (i, v, r, e) -> agetboolean(i, v),
            (i, v, r, e) -> agetbyte(i, v),
            (i, v, r, e) -> agetchar(i, v),
            (i, v, r, e) -> agetshort(i, v),
            (i, v, r, e) -> aput(i, v),
            (i, v, r, e) -> aputwide(i, v),
            (i, v, r, e) -> aputobject(i, v),
            (i, v, r, e) -> aputboolean(i, v),
            (i, v, r, e) -> aputbyte(i, v),
            // 0x50
            (i, v, r, e) -> aputchar(i, v),
            (i, v, r, e) -> aputshort(i, v),
            (i, v, r, e) -> iget(i, v),
            (i, v, r, e) -> igetwide(i, v),
            (i, v, r, e) -> igetobject(i, v),
            (i, v, r, e) -> igetboolean(i, v),
            (i, v, r, e) -> igetbyte(i, v),
            (i, v, r, e) -> igetchar(i, v),
            (i, v, r, e) -> igetshort(i, v),
            (i, v, r, e) -> iput(i, v),
            (i, v, r, e) -> iputwide(i, v),
            (i, v, r, e) -> iputobject(i, v),
            (i, v, r, e) -> iputboolean(i, v),
            (i, v, r, e) -> iputbyte(i, v),
            (i, v, r, e) -> iputchar(i, v),
            (i, v, r, e) -> iputshort(i, v),
            // 0x60
            (i, v, r, e) -> sget(i, v),
            (i, v, r, e) -> sgetwide(i, v),
            (i, v, r, e) -> sgetobject(i, v),
            (i, v, r, e) -> sgetboolean(i, v),
            (i, v, r, e) -> sgetbyte(i, v),
            (i, v, r, e) -> sgetchar(i, v),
            (i, v, r, e) -> sgetshort(i, v),
            (i, v, r, e) -> sput(i, v),
            (i, v, r, e) -> sputwide(i, v),
            (i, v, r, e) -> sputobject(i, v),
            (i, v, r, e) -> sputboolean(i, v),
            (i, v, r, e) -> sputbyte(i, v),
            (i, v, r, e) -> sputchar(i, v),
            (i, v, r, e) -> sputshort(i, v),
            (i, v, r, e) -> invokevirtual(i, v, r),
            (i, v, r, e) -> invokesuper(i, v, r),
            // 0x70
            (i, v, r, e) -> invokedirect(i, v, r),
            (i, v, r, e) -> invokestatic(i, v, r),
            (i, v, r, e) -> invokeinterface(i, v, r),
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> invokevirtualrange(i, v, r),
            (i, v, r, e) -> invokesuperrange(i, v, r),
            (i, v, r, e) -> invokedirectrange(i, v, r),
            (i, v, r, e) -> invokestaticrange(i, v, r),
            (i, v, r, e) -> invokeinterfacerange(i, v, r),
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> nop(i, v), // unused
            (i, v, r, e) -> negint(i, v),
            (i, v, r, e) -> notint(i, v),
            (i, v, r, e) -> neglong(i, v),
            (i, v, r, e) -> notlong(i, v),
            (i, v, r, e) -> negfloat(i, v),
            // 0x80
            (i, v, r, e) -> negdouble(i, v),
            (i, v, r, e) -> inttolong(i, v),
            (i, v, r, e) -> inttofloat(i, v),
            (i, v, r, e) -> inttodouble(i, v),
            (i, v, r, e) -> longtoint(i, v),
            (i, v, r, e) -> longtofloat(i, v),
            (i, v, r, e) -> longtodouble(i, v),
            (i, v, r, e) -> floattoint(i, v),
            (i, v, r, e) -> floattolong(i, v),
            (i, v, r, e) -> floattodouble(i, v),
            (i, v, r, e) -> doubletoint(i, v),
            (i, v, r, e) -> doubletolong(i, v),
            (i, v, r, e) -> doubletofloat(i, v),
            (i, v, r, e) -> inttobyte(i, v),
            (i, v, r, e) -> inttochar(i, v),
            (i, v, r, e) -> inttoshort(i, v),
            // 0x90
            (i, v, r, e) -> addint(i, v),
            (i, v, r, e) -> subint(i, v),
            (i, v, r, e) -> mulint(i, v),
            (i, v, r, e) -> divint(i, v),
            (i, v, r, e) -> remint(i, v),
            (i, v, r, e) -> andint(i, v),
            (i, v, r, e) -> orint(i, v),
            (i, v, r, e) -> xorint(i, v),
            (i, v, r, e) -> shlint(i, v),
            (i, v, r, e) -> shrint(i, v),
            (i, v, r, e) -> ushrint(i, v),
            (i, v, r, e) -> addlong(i, v),
            (i, v, r, e) -> sublong(i, v),
            (i, v, r, e) -> mullong(i, v),
            (i, v, r, e) -> divlong(i, v),
            (i, v, r, e) -> remlong(i, v),
            // 0xa0
            (i, v, r, e) -> andlong(i, v),
            (i, v, r, e) -> orlong(i, v),
            (i, v, r, e) -> xorlong(i, v),
            (i, v, r, e) -> shllong(i, v),
            (i, v, r, e) -> shrlong(i, v),
            (i, v, r, e) -> ushrlong(i, v),
            (i, v, r, e) -> addfloat(i, v),
            (i, v, r, e) -> subfloat(i, v),
            (i, v, r, e) -> mulfloat(i, v),
            (i, v, r, e) -> divfloat(i, v),
            (i, v, r, e) -> remfloat(i, v),
            (i, v, r, e) -> adddouble(i, v),
            (i, v, r, e) -> subdouble(i, v),
            (i, v, r, e) -> muldouble(i, v),
            (i, v, r, e) -> divdouble(i, v),
            (i, v, r, e) -> remdouble(i, v),
            // 0xb0
            (i, v, r, e) -> addint2addr(i, v),
            (i, v, r, e) -> subint2addr(i, v),
            (i, v, r, e) -> mulint2addr(i, v),
            (i, v, r, e) -> divint2addr(i, v),
            (i, v, r, e) -> remint2addr(i, v),
            (i, v, r, e) -> andint2addr(i, v),
            (i, v, r, e) -> orint2addr(i, v),
            (i, v, r, e) -> xorint2addr(i, v),
            (i, v, r, e) -> shlint2addr(i, v),
            (i, v, r, e) -> shrint2addr(i, v),
            (i, v, r, e) -> ushrint2addr(i, v),
            (i, v, r, e) -> addlong2addr(i, v),
            (i, v, r, e) -> sublong2addr(i, v),
            (i, v, r, e) -> mullong2addr(i, v),
            (i, v, r, e) -> divlong2addr(i, v),
            (i, v, r, e) -> remlong2addr(i, v),
            // 0xc0
            (i, v, r, e) -> andlong2addr(i, v),
            (i, v, r, e) -> orlong2addr(i, v),
            (i, v, r, e) -> xorlong2addr(i, v),
            (i, v, r, e) -> shllong2addr(i, v),
            (i, v, r, e) -> shrlong2addr(i, v),
            (i, v, r, e) -> ushrlong2addr(i, v),
            (i, v, r, e) -> addfloat2addr(i, v),
            (i, v, r, e) -> subfloat2addr(i, v),
            (i, v, r, e) -> mulfloat2addr(i, v),
            (i, v, r, e) -> divfloat2addr(i, v),
            (i, v, r, e) -> remfloat2addr(i, v),
            (i, v, r, e) -> adddouble2addr(i, v),
            (i, v, r, e) -> subdouble2addr(i, v),
            (i, v, r, e) -> muldouble2addr(i, v),
            (i, v, r, e) -> divdouble2addr(i, v),
            (i, v, r, e) -> remdouble2addr(i, v),
            // 0xd0
            (i, v, r, e) -> addintlit16(i, v),
            (i, v, r, e) -> rsubint(i, v),
            (i, v, r, e) -> mulintlit16(i, v),
            (i, v, r, e) -> divintlit16(i, v),
            (i, v, r, e) -> remintlit16(i, v),
            (i, v, r, e) -> andintlit16(i, v),
            (i, v, r, e) -> orintlit16(i, v),
            (i, v, r, e) -> xorintlit16(i, v),
            (i, v, r, e) -> addintlit8(i, v),
            (i, v, r, e) -> rsubintlit8(i, v),
            (i, v, r, e) -> mulintlit8(i, v),
            (i, v, r, e) -> divintlit8(i, v),
            (i, v, r, e) -> remintlit8(i, v),
            (i, v, r, e) -> andintlit8(i, v),
            (i, v, r, e) -> orintlit8(i, v),
            (i, v, r, e) -> xorintlit8(i, v),
            // 0xe0
            (i, v, r, e) -> shlintlit8(i, v),
            (i, v, r, e) -> shrintlit8(i, v),
            (i, v, r, e) -> ushrintlit8(i, v),
    };
}
