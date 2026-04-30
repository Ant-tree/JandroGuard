package com.jandroguard.decompiler.dad.instruction;

import java.util.List;

/**
 * The visitor protocol every IR class accepts via {@code visit(visitor)}.
 *
 * <p>Mirrors the duck-typed visitor pattern androguard uses across
 * {@code writer.py} and {@code dast.py}.  Each {@code visit_<X>}
 * Python method becomes a {@code visitX} Java method here, with
 * positional arguments that mirror Python verbatim (Python's
 * {@code data=...} keyword args become trailing positional
 * arguments in Java).</p>
 *
 * <p>Default implementations all return {@code null} so concrete
 * visitors only override the cases they care about – just like the
 * Python implementations selectively define handlers.</p>
 */
public interface Visitor {

    // --- Batch A: foundations / variables / constants -------------------
    default Object visitConstant(Object value)                     { return null; }
    default Object visitBaseClass(String name, Object data)        { return null; }
    default Object visitVariable(Variable var)                     { return null; }
    default Object visitDecl(Variable var)                         { return null; }
    default Object visitParam(Object v, Object data)               { return null; }
    default Object visitThis()                                     { return null; }
    default Object visitSuper()                                    { return null; }

    // --- Batches B-F: declared up-front so concrete visitor classes
    //     compiled today keep building when later instruction.py
    //     classes start dispatching to them.

    // assign / move family
    default Object visitAssign(Object lhs, IRForm rhs)             { return null; }
    default Object visitMove(Object lhs, Object rhs)               { return null; }
    default Object visitMoveResult(Object lhs, Object rhs)         { return null; }

    // return / nop / switch
    default Object visitReturnVoid()                               { return null; }
    default Object visitReturn(Object arg)                         { return null; }
    default Object visitNop()                                      { return null; }
    default Object visitSwitch(Object src)                         { return null; }

    // array store / load / length / new
    default Object visitAstore(Object array, Object index,
                               Object rhs, IRForm data)            { return null; }
    default Object visitAload(Object array, Object idx)            { return null; }
    default Object visitAlength(Object array)                      { return null; }
    default Object visitNewArray(String type, Object size)         { return null; }
    default Object visitFilledNewArray(String type, int size,
                                       List<Object> args)          { return null; }
    default Object visitFillArray(Object reg, Object value)        { return null; }

    // field accessors (get/put × static/instance)
    default Object visitPutStatic(String cls, String name,
                                  Object rhs)                      { return null; }
    default Object visitPutInstance(Object lhs, String name,
                                    Object rhs, String data)       { return null; }
    default Object visitGetInstance(Object arg, String name,
                                    String data)                   { return null; }
    default Object visitGetStatic(String cls, String name)         { return null; }

    // object lifecycle
    default Object visitNew(String type, Object data)              { return null; }
    default Object visitInvoke(String name, Object base,
                               List<String> ptype, String rtype,
                               List<Object> largs, IRForm data)    { return null; }
    default Object visitCheckCast(Object arg, String type)         { return null; }

    // monitors / move-exception / throw
    default Object visitMoveException(Object arg, Object data)     { return null; }
    default Object visitMonitorEnter(Object arg)                   { return null; }
    default Object visitMonitorExit(Object arg)                    { return null; }
    default Object visitThrow(Object arg)                          { return null; }

    // operators / conditionals
    default Object visitBinaryExpression(String op,
                                         Object arg1, Object arg2) { return null; }
    default Object visitCondExpression(String op,
                                       Object arg1, Object arg2)   { return null; }
    default Object visitCondzExpression(String op, Object arg)     { return null; }
    default Object visitUnaryExpression(String op, Object arg)     { return null; }
    default Object visitCast(String op, Object arg)                { return null; }

    // --- B5: block-level visit hooks ----------------------------------
    //
    // Called by basic_block subclasses' visit(visitor) implementations.
    // The {@code node} parameter is intentionally typed as Object so
    // this interface stays decoupled from {@code dad.basicblocks.*}
    // (which would otherwise create an import cycle).  Concrete
    // visitors cast back to the specific block type they expect.

    default Object visitStatementNode(Object node)                 { return null; }
    default Object visitReturnNode(Object node)                    { return null; }
    default Object visitThrowNode(Object node)                     { return null; }
    default Object visitSwitchNode(Object node)                    { return null; }
    default Object visitCondNode(Object node)                      { return null; }
    default Object visitLoopNode(Object node)                      { return null; }
    default Object visitTryNode(Object node)                       { return null; }
    default Object visitCatchNode(Object node)                     { return null; }
    default Object visitShortCircuitCondition(boolean isnot, boolean isand,
                                              Object cond1, Object cond2) { return null; }
    default Object visitIns(IRForm ins)                            { return null; }
    default void   write(String text)                              { /* no-op */ }
}
