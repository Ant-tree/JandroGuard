package com.jandroguard.decompiler.instruction;

import com.jandroguard.decompiler.graph.GenInvokeRetName;
import com.jandroguard.decompiler.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.*;
import java.util.*;

public class OpcodeIns {
    private static final Logger logger = LoggerFactory.getLogger(OpcodeIns.class);

    /**
     * Get a Variable from vmap, creating it if absent.
     */
    public static IRForm getVariable(Map<Object, IRForm> vmap, Object key) {
        return vmap.computeIfAbsent(key, k -> new Variable(k));
    }

    /**
     * Get multiple Variables from vmap.
     */
    public static List<IRForm> getVariables(Map<Object, IRForm> vmap, Object... keys) {
        List<IRForm> result = new ArrayList<>();
        for (Object key : keys) {
            result.add(getVariable(vmap, key));
        }
        return result;
    }

    /**
     * Helper: assign constant pattern (vA = const).
     */
    private static IRForm assignConst(Object destReg, IRForm cst, Map<Object, IRForm> vmap) {
        return new AssignExpression(getVariable(vmap, destReg), cst);
    }

    /**
     * Helper: cmp pattern (vA = cmp(vB, vC)).
     */
    private static IRForm assignCmp(Object a, Object b, Object c, String cmpType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, a, b, c);
        IRForm exp = new BinaryCompExpression(Op.CMP, vars.get(1), vars.get(2), cmpType);
        return new AssignExpression(vars.get(0), exp);
    }

    /**
     * Helper: array load (vA = vB[vC]).
     */
    private static IRForm loadArrayExp(Object a, Object b, Object c, String arType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, a, b, c);
        return new AssignExpression(vars.get(0), new ArrayLoadExpression(vars.get(1), vars.get(2), arType));
    }

    /**
     * Helper: array store (vA[vB] = vC).
     */
    private static IRForm storeArrayInst(Object a, Object b, Object c, String arType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, a, b, c);
        return new ArrayStoreInstruction(vars.get(0), vars.get(1), vars.get(2), arType);
    }

    /**
     * Helper: cast expression (vA = (castType) vB).
     */
    private static IRForm assignCastExp(Object a, Object b, String valOp, String opType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, a, b);
        return new AssignExpression(vars.get(0), new CastExpression(valOp, opType, vars.get(1)));
    }

    /**
     * Helper: binary expression with 3 registers (vA = vB op vC).
     */
    private static IRForm assignBinaryExp(Object ins, String valOp, String opType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"));
        return new AssignExpression(vars.get(0), new BinaryExpression(valOp, vars.get(1), vars.get(2), opType));
    }

    /**
     * Helper: binary 2addr expression (vA op= vB, i.e., vA = vA op vB).
     */
    private static IRForm assignBinary2AddrExp(Object ins, String valOp, String opType, Map<Object, IRForm> vmap) {
        List<IRForm> vars = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
        return new AssignExpression(vars.get(0), new BinaryExpression2Addr(valOp, vars.get(0), vars.get(1), opType));
    }

    /**
     * Helper: literal binary expression (vA = vB op const).
     */
    private static IRForm assignLit(String opType, Object valCst, Object a, Object b, Map<Object, IRForm> vmap) {
        IRForm cst = new Constant(valCst, "I");
        List<IRForm> vars = getVariables(vmap, a, b);
        return new AssignExpression(vars.get(0), new BinaryExpressionLit(opType, vars.get(1), cst));
    }

    /**
     * Reflection helper: get an int field from the instruction object.
     */
    private static Object getField(Object ins, String name) {
        try {
            Field f = ins.getClass().getField(name);
            return f.get(ins);
        } catch (Exception e) {
            try {
                Method m = ins.getClass().getMethod("get" + name);
                return m.invoke(ins);
            } catch (Exception e2) {
                logger.warn("Cannot access field {} on {}", name, ins.getClass().getName());
                return 0;
            }
        }
    }

    /**
     * Reflection helper: call a no-arg method on the instruction object.
     */
    private static Object callMethod(Object ins, String name) {
        try {
            Method m = ins.getClass().getMethod(name);
            return m.invoke(ins);
        } catch (Exception e) {
            logger.warn("Cannot call method {} on {}", name, ins.getClass().getName());
            return null;
        }
    }

    /**
     * Get the cm (class manager) object from the instruction.
     */
    private static Object getCm(Object ins) {
        return getField(ins, "cm");
    }

    /**
     * Get field information [className, fieldName, fieldType] from cm.
     */
    private static String[] getCmField(Object ins, Object idx) {
        try {
            Object cm = getCm(ins);
            Method m = cm.getClass().getMethod("getField", int.class);
            Object result = m.invoke(cm, ((Number) idx).intValue());
            if (result instanceof String[]) {
                return (String[]) result;
            }
            return new String[]{"", "", ""};
        } catch (Exception e) {
            return new String[]{"", "", ""};
        }
    }

    /**
     * Get type information from cm.
     */
    private static String getCmType(Object ins, Object idx) {
        try {
            Object cm = getCm(ins);
            Method m = cm.getClass().getMethod("getType", int.class);
            return (String) m.invoke(cm, ((Number) idx).intValue());
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Main dispatch method. Maps opcode (0x00-0xE2) to the appropriate IR expression.
     *
     * @param opcode       the Dalvik opcode
     * @param ins          the raw Dalvik instruction object
     * @param vmap         variable register map (register key -> IRForm)
     * @param ret          the return variable from the previous invoke (or null)
     * @param exceptionType exception type string for move-exception (or null)
     * @return the IR form expression, or NopExpression for unhandled opcodes
     */
    public static IRForm dispatch(int opcode, Object ins, Map<Object, IRForm> vmap,
                                   Object ret, String exceptionType) {
        switch (opcode) {
            // 0x00 nop
            case 0x00:
                return new NopExpression();

            // 0x01 move vA, vB
            case 0x01: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x02 move/from16
            case 0x02: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x03 move/16
            case 0x03: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AAAA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x04 move-wide
            case 0x04: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x05 move-wide/from16
            case 0x05: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x06 move-wide/16
            case 0x06: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AAAA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x07 move-object
            case 0x07: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x08 move-object/from16
            case 0x08: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x09 move-object/16
            case 0x09: {
                List<IRForm> v = getVariables(vmap, getField(ins, "AAAA"), getField(ins, "BBBB"));
                return new MoveExpression(v.get(0), v.get(1));
            }

            // 0x0A move-result
            case 0x0A: {
                IRForm regA = getVariable(vmap, getField(ins, "AA"));
                return new MoveResultExpression(regA, ret != null ? (IRForm) ret : regA);
            }

            // 0x0B move-result-wide
            case 0x0B: {
                IRForm regA = getVariable(vmap, getField(ins, "AA"));
                return new MoveResultExpression(regA, ret != null ? (IRForm) ret : regA);
            }

            // 0x0C move-result-object
            case 0x0C: {
                IRForm regA = getVariable(vmap, getField(ins, "AA"));
                return new MoveResultExpression(regA, ret != null ? (IRForm) ret : regA);
            }

            // 0x0D move-exception
            case 0x0D: {
                IRForm regA = getVariable(vmap, getField(ins, "AA"));
                return new MoveExceptionExpression(regA, exceptionType);
            }

            // 0x0E return-void
            case 0x0E:
                return new ReturnInstruction(null);

            // 0x0F return
            case 0x0F:
                return new ReturnInstruction(getVariable(vmap, getField(ins, "AA")));

            // 0x10 return-wide
            case 0x10:
                return new ReturnInstruction(getVariable(vmap, getField(ins, "AA")));

            // 0x11 return-object
            case 0x11:
                return new ReturnInstruction(getVariable(vmap, getField(ins, "AA")));

            // 0x12 const/4
            case 0x12:
                return assignConst(getField(ins, "A"), new Constant(getField(ins, "B"), "I"), vmap);

            // 0x13 const/16
            case 0x13:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBB"), "I"), vmap);

            // 0x14 const
            case 0x14:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBBBBBB"), "I"), vmap);

            // 0x15 const/high16
            case 0x15:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBB"), "I"), vmap);

            // 0x16 const-wide/16
            case 0x16:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBB"), "J"), vmap);

            // 0x17 const-wide/32
            case 0x17:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBBBBBB"), "J"), vmap);

            // 0x18 const-wide
            case 0x18:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBBBBBBBBBBBBBB"), "J"), vmap);

            // 0x19 const-wide/high16
            case 0x19:
                return assignConst(getField(ins, "AA"), new Constant(getField(ins, "BBBB"), "J"), vmap);

            // 0x1A const-string
            case 0x1A:
                return assignConst(getField(ins, "AA"), new Constant(callMethod(ins, "getRawString"), "Ljava/lang/String;"), vmap);

            // 0x1B const-string/jumbo
            case 0x1B:
                return assignConst(getField(ins, "AA"), new Constant(callMethod(ins, "getRawString"), "Ljava/lang/String;"), vmap);

            // 0x1C const-class
            case 0x1C: {
                String str = (String) callMethod(ins, "getString");
                return assignConst(getField(ins, "AA"), new Constant(Util.getType(str), "Ljava/lang/Class;", null, str), vmap);
            }

            // 0x1D monitor-enter
            case 0x1D:
                return new MonitorEnterExpression(getVariable(vmap, getField(ins, "AA")));

            // 0x1E monitor-exit
            case 0x1E:
                return new MonitorExitExpression(getVariable(vmap, getField(ins, "AA")));

            // 0x1F check-cast
            case 0x1F: {
                String kind = (String) callMethod(ins, "getTranslatedKind");
                String castType = Util.getType(kind);
                IRForm castVar = getVariable(vmap, getField(ins, "AA"));
                return new AssignExpression(castVar, new CheckCastExpression(castVar, castType, kind));
            }

            // 0x20 instance-of
            case 0x20: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                String kind = (String) callMethod(ins, "getTranslatedKind");
                IRForm regC = new BaseClass(Util.getType(kind), kind);
                return new AssignExpression(v.get(0), new BinaryExpression("instanceof", v.get(1), regC, "Z"));
            }

            // 0x21 array-length
            case 0x21: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new ArrayLengthExpression(v.get(1)));
            }

            // 0x22 new-instance
            case 0x22: {
                IRForm regA = getVariable(vmap, getField(ins, "AA"));
                String insType = getCmType(ins, getField(ins, "BBBB"));
                return new AssignExpression(regA, new NewInstance(insType));
            }

            // 0x23 new-array
            case 0x23: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                String arrType = getCmType(ins, getField(ins, "CCCC"));
                return new AssignExpression(v.get(0), new NewArrayExpression(v.get(1), arrType));
            }

            // 0x24 filled-new-array
            case 0x24:
                return new NopExpression();

            // 0x25 filled-new-array/range
            case 0x25:
                return new NopExpression();

            // 0x26 fill-array-data
            case 0x26:
                return new NopExpression();

            // 0x27 throw
            case 0x27:
                return new ThrowExpression(getVariable(vmap, getField(ins, "AA")));

            // 0x28 goto
            case 0x28:
                return new NopExpression();

            // 0x29 goto/16
            case 0x29:
                return new NopExpression();

            // 0x2A goto/32
            case 0x2A:
                return new NopExpression();

            // 0x2B packed-switch
            case 0x2B:
                return new SwitchExpression(getVariable(vmap, getField(ins, "AA")), getField(ins, "BBBBBBBB"));

            // 0x2C sparse-switch
            case 0x2C:
                return new SwitchExpression(getVariable(vmap, getField(ins, "AA")), getField(ins, "BBBBBBBB"));

            // 0x2D cmp-long/2addr
            case 0x2D:
                return assignCmp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "F", vmap);

            // 0x2E cmpl-float
            case 0x2E:
                return assignCmp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "F", vmap);

            // 0x2F cmpg-float
            case 0x2F:
                return assignCmp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "D", vmap);

            // 0x30 cmpl-double
            case 0x30:
                return assignCmp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "D", vmap);

            // 0x31 cmpg-double
            case 0x31:
                return assignCmp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "J", vmap);

            // 0x32-0x37 if-test
            case 0x32: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.EQUAL, v.get(0), v.get(1));
            }

            case 0x33: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.NEQUAL, v.get(0), v.get(1));
            }

            case 0x34: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.LOWER, v.get(0), v.get(1));
            }

            case 0x35: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.GEQUAL, v.get(0), v.get(1));
            }

            case 0x36: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.GREATER, v.get(0), v.get(1));
            }

            case 0x37: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new ConditionalExpression(Op.LEQUAL, v.get(0), v.get(1));
            }

            // 0x38-0x3D if-testz
            case 0x38:
                return new ConditionalZExpression(Op.EQUAL, getVariable(vmap, getField(ins, "AA")));

            case 0x39:
                return new ConditionalZExpression(Op.NEQUAL, getVariable(vmap, getField(ins, "AA")));

            case 0x3A:
                return new ConditionalZExpression(Op.LOWER, getVariable(vmap, getField(ins, "AA")));

            case 0x3B:
                return new ConditionalZExpression(Op.GEQUAL, getVariable(vmap, getField(ins, "AA")));

            case 0x3C:
                return new ConditionalZExpression(Op.GREATER, getVariable(vmap, getField(ins, "AA")));

            case 0x3D:
                return new ConditionalZExpression(Op.LEQUAL, getVariable(vmap, getField(ins, "AA")));

            // 0x3E-0x43 unused
            case 0x3E:
            case 0x3F:
            case 0x40:
            case 0x41:
            case 0x42:
            case 0x43:
                return new NopExpression();

            // 0x44-0x4A aget variants
            case 0x44:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), null, vmap);

            case 0x45:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "W", vmap);

            case 0x46:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "O", vmap);

            case 0x47:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "Z", vmap);

            case 0x48:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "B", vmap);

            case 0x49:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "C", vmap);

            case 0x4A:
                return loadArrayExp(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "S", vmap);

            // 0x4B-0x51 aput variants
            case 0x4B:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), null, vmap);

            case 0x4C:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "W", vmap);

            case 0x4D:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "O", vmap);

            case 0x4E:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "Z", vmap);

            case 0x4F:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "B", vmap);

            case 0x50:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "C", vmap);

            case 0x51:
                return storeArrayInst(getField(ins, "AA"), getField(ins, "BB"), getField(ins, "CC"), "S", vmap);

            // 0x52-0x59 iget variants
            case 0x52:
            case 0x53:
            case 0x54:
            case 0x55:
            case 0x56:
            case 0x57:
            case 0x58:
            case 0x59: {
                String[] fi = getCmField(ins, getField(ins, "CCCC"));
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new InstanceExpression(v.get(1), fi[0], fi[1], fi[2]));
            }

            // 0x5A-0x5F iput variants (rhs=A, obj=B)
            case 0x5A:
            case 0x5B:
            case 0x5C:
            case 0x5D:
            case 0x5E:
            case 0x5F: {
                String[] fi = getCmField(ins, getField(ins, "CCCC"));
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new InstanceInstruction(v.get(0), v.get(1), fi[0], fi[1], fi[2]);
            }

            // 0x60-0x66 sget variants
            case 0x60:
            case 0x61:
            case 0x62:
            case 0x63:
            case 0x64:
            case 0x65:
            case 0x66: {
                String[] fi = getCmField(ins, getField(ins, "BBBB"));
                IRForm exp = new StaticExpression(fi[0], fi[1], fi[2]);
                IRForm a = getVariable(vmap, getField(ins, "AA"));
                return new AssignExpression(a, exp);
            }

            // 0x67-0x6D sput variants
            case 0x67:
            case 0x68:
            case 0x69:
            case 0x6A:
            case 0x6B:
            case 0x6C:
            case 0x6D: {
                String[] fi = getCmField(ins, getField(ins, "BBBB"));
                IRForm a = getVariable(vmap, getField(ins, "AA"));
                return new StaticInstruction(a, fi[0], fi[1], fi[2]);
            }

            // 0x6E-0x72 invoke (virtual, super, direct, static, interface)
            case 0x6E:
            case 0x6F:
            case 0x70:
            case 0x71:
            case 0x72:
                return new NopExpression();

            // 0x73 unused
            case 0x73:
                return new NopExpression();

            // 0x74-0x78 invoke/range variants
            case 0x74:
            case 0x75:
            case 0x76:
            case 0x77:
            case 0x78:
                return new NopExpression();

            // 0x79-0x7A unused
            case 0x79:
            case 0x7A:
                return new NopExpression();

            // 0x7B-0x80 unary neg/not
            case 0x7B: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NEG, v.get(1), "I"));
            }

            case 0x7C: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NOT, v.get(1), "I"));
            }

            case 0x7D: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NEG, v.get(1), "J"));
            }

            case 0x7E: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NOT, v.get(1), "J"));
            }

            case 0x7F: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NEG, v.get(1), "F"));
            }

            case 0x80: {
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                return new AssignExpression(v.get(0), new UnaryExpression(Op.NEG, v.get(1), "D"));
            }

            // 0x81-0x8F cast expressions
            case 0x81:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(long)", "J", vmap);

            case 0x82:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(float)", "F", vmap);

            case 0x83:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(double)", "D", vmap);

            case 0x84:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(int)", "I", vmap);

            case 0x85:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(float)", "F", vmap);

            case 0x86:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(double)", "D", vmap);

            case 0x87:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(int)", "I", vmap);

            case 0x88:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(long)", "J", vmap);

            case 0x89:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(double)", "D", vmap);

            case 0x8A:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(int)", "I", vmap);

            case 0x8B:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(long)", "J", vmap);

            case 0x8C:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(float)", "F", vmap);

            case 0x8D:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(byte)", "B", vmap);

            case 0x8E:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(char)", "C", vmap);

            case 0x8F:
                return assignCastExp(getField(ins, "A"), getField(ins, "B"), "(short)", "S", vmap);

            // 0x90-0x9A binary int ops
            case 0x90:
                return assignBinaryExp(ins, Op.ADD, "I", vmap);

            case 0x91:
                return assignBinaryExp(ins, Op.SUB, "I", vmap);

            case 0x92:
                return assignBinaryExp(ins, Op.MUL, "I", vmap);

            case 0x93:
                return assignBinaryExp(ins, Op.DIV, "I", vmap);

            case 0x94:
                return assignBinaryExp(ins, Op.MOD, "I", vmap);

            case 0x95:
                return assignBinaryExp(ins, Op.AND, "I", vmap);

            case 0x96:
                return assignBinaryExp(ins, Op.OR, "I", vmap);

            case 0x97:
                return assignBinaryExp(ins, Op.XOR, "I", vmap);

            case 0x98:
                return assignBinaryExp(ins, Op.INTSHL, "I", vmap);

            case 0x99:
                return assignBinaryExp(ins, Op.INTSHR, "I", vmap);

            case 0x9A:
                return assignBinaryExp(ins, Op.INTSHR, "I", vmap);

            // 0x9B-0xA5 binary long ops
            case 0x9B:
                return assignBinaryExp(ins, Op.ADD, "J", vmap);

            case 0x9C:
                return assignBinaryExp(ins, Op.SUB, "J", vmap);

            case 0x9D:
                return assignBinaryExp(ins, Op.MUL, "J", vmap);

            case 0x9E:
                return assignBinaryExp(ins, Op.DIV, "J", vmap);

            case 0x9F:
                return assignBinaryExp(ins, Op.MOD, "J", vmap);

            case 0xA0:
                return assignBinaryExp(ins, Op.AND, "J", vmap);

            case 0xA1:
                return assignBinaryExp(ins, Op.OR, "J", vmap);

            case 0xA2:
                return assignBinaryExp(ins, Op.XOR, "J", vmap);

            case 0xA3:
                return assignBinaryExp(ins, Op.LONGSHL, "J", vmap);

            case 0xA4:
                return assignBinaryExp(ins, Op.LONGSHR, "J", vmap);

            case 0xA5:
                return assignBinaryExp(ins, Op.LONGSHR, "J", vmap);

            // 0xA6-0xAF binary float/double ops
            case 0xA6:
                return assignBinaryExp(ins, Op.ADD, "F", vmap);

            case 0xA7:
                return assignBinaryExp(ins, Op.SUB, "F", vmap);

            case 0xA8:
                return assignBinaryExp(ins, Op.MUL, "F", vmap);

            case 0xA9:
                return assignBinaryExp(ins, Op.DIV, "F", vmap);

            case 0xAA:
                return assignBinaryExp(ins, Op.MOD, "F", vmap);

            case 0xAB:
                return assignBinaryExp(ins, Op.ADD, "D", vmap);

            case 0xAC:
                return assignBinaryExp(ins, Op.SUB, "D", vmap);

            case 0xAD:
                return assignBinaryExp(ins, Op.MUL, "D", vmap);

            case 0xAE:
                return assignBinaryExp(ins, Op.DIV, "D", vmap);

            case 0xAF:
                return assignBinaryExp(ins, Op.MOD, "D", vmap);

            // 0xB0-0xBA binary 2addr int ops
            case 0xB0:
                return assignBinary2AddrExp(ins, Op.ADD, "I", vmap);

            case 0xB1:
                return assignBinary2AddrExp(ins, Op.SUB, "I", vmap);

            case 0xB2:
                return assignBinary2AddrExp(ins, Op.MUL, "I", vmap);

            case 0xB3:
                return assignBinary2AddrExp(ins, Op.DIV, "I", vmap);

            case 0xB4:
                return assignBinary2AddrExp(ins, Op.MOD, "I", vmap);

            case 0xB5:
                return assignBinary2AddrExp(ins, Op.AND, "I", vmap);

            case 0xB6:
                return assignBinary2AddrExp(ins, Op.OR, "I", vmap);

            case 0xB7:
                return assignBinary2AddrExp(ins, Op.XOR, "I", vmap);

            case 0xB8:
                return assignBinary2AddrExp(ins, Op.INTSHL, "I", vmap);

            case 0xB9:
                return assignBinary2AddrExp(ins, Op.INTSHR, "I", vmap);

            case 0xBA:
                return assignBinary2AddrExp(ins, Op.INTSHR, "I", vmap);

            // 0xBB-0xC5 binary 2addr long ops
            case 0xBB:
                return assignBinary2AddrExp(ins, Op.ADD, "J", vmap);

            case 0xBC:
                return assignBinary2AddrExp(ins, Op.SUB, "J", vmap);

            case 0xBD:
                return assignBinary2AddrExp(ins, Op.MUL, "J", vmap);

            case 0xBE:
                return assignBinary2AddrExp(ins, Op.DIV, "J", vmap);

            case 0xBF:
                return assignBinary2AddrExp(ins, Op.MOD, "J", vmap);

            case 0xC0:
                return assignBinary2AddrExp(ins, Op.AND, "J", vmap);

            case 0xC1:
                return assignBinary2AddrExp(ins, Op.OR, "J", vmap);

            case 0xC2:
                return assignBinary2AddrExp(ins, Op.XOR, "J", vmap);

            case 0xC3:
                return assignBinary2AddrExp(ins, Op.LONGSHL, "J", vmap);

            case 0xC4:
                return assignBinary2AddrExp(ins, Op.LONGSHR, "J", vmap);

            case 0xC5:
                return assignBinary2AddrExp(ins, Op.LONGSHR, "J", vmap);

            // 0xC6-0xCF binary 2addr float/double ops
            case 0xC6:
                return assignBinary2AddrExp(ins, Op.ADD, "F", vmap);

            case 0xC7:
                return assignBinary2AddrExp(ins, Op.SUB, "F", vmap);

            case 0xC8:
                return assignBinary2AddrExp(ins, Op.MUL, "F", vmap);

            case 0xC9:
                return assignBinary2AddrExp(ins, Op.DIV, "F", vmap);

            case 0xCA:
                return assignBinary2AddrExp(ins, Op.MOD, "F", vmap);

            case 0xCB:
                return assignBinary2AddrExp(ins, Op.ADD, "D", vmap);

            case 0xCC:
                return assignBinary2AddrExp(ins, Op.SUB, "D", vmap);

            case 0xCD:
                return assignBinary2AddrExp(ins, Op.MUL, "D", vmap);

            case 0xCE:
                return assignBinary2AddrExp(ins, Op.DIV, "D", vmap);

            case 0xCF:
                return assignBinary2AddrExp(ins, Op.MOD, "D", vmap);

            // 0xD0-0xD7 lit16 ops
            case 0xD0:
                return assignLit(Op.ADD, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD1: {
                // rsub-int: vA = const - vB
                List<IRForm> v = getVariables(vmap, getField(ins, "A"), getField(ins, "B"));
                IRForm cst = new Constant(getField(ins, "CCCC"), "I");
                return new AssignExpression(v.get(0), new BinaryExpressionLit(Op.SUB, cst, v.get(1)));
            }

            case 0xD2:
                return assignLit(Op.MUL, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD3:
                return assignLit(Op.DIV, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD4:
                return assignLit(Op.MOD, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD5:
                return assignLit(Op.AND, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD6:
                return assignLit(Op.OR, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            case 0xD7:
                return assignLit(Op.XOR, getField(ins, "CCCC"), getField(ins, "A"), getField(ins, "B"), vmap);

            // 0xD8-0xE2 lit8 ops
            case 0xD8:
                return assignLit(Op.ADD, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xD9: {
                // rsub-int/lit8: vA = const - vB
                List<IRForm> v = getVariables(vmap, getField(ins, "AA"), getField(ins, "BB"));
                IRForm cst = new Constant(getField(ins, "CC"), "I");
                return new AssignExpression(v.get(0), new BinaryExpressionLit(Op.SUB, cst, v.get(1)));
            }

            case 0xDA:
                return assignLit(Op.MUL, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xDB:
                return assignLit(Op.DIV, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xDC:
                return assignLit(Op.MOD, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xDD:
                return assignLit(Op.AND, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xDE:
                return assignLit(Op.OR, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xDF:
                return assignLit(Op.XOR, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xE0:
                return assignLit(Op.INTSHL, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xE1:
                return assignLit(Op.INTSHR, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            case 0xE2:
                return assignLit(Op.INTSHR, getField(ins, "CC"), getField(ins, "AA"), getField(ins, "BB"), vmap);

            default:
                logger.warn("Unhandled opcode: 0x{}", Integer.toHexString(opcode));
                return new NopExpression();
        }
    }

    /**
     * Convenience overload without ret and exceptionType parameters.
     */
    public static IRForm dispatch(int opcode, Object ins, Map<Object, IRForm> vmap) {
        return dispatch(opcode, ins, vmap, null, null);
    }
}
