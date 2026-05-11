package com.jandroguard.decompiler.dad.writer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.Op;
import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.basicblocks.CatchBlock;
import com.jandroguard.decompiler.dad.basicblocks.CondBlock;
import com.jandroguard.decompiler.dad.basicblocks.LoopBlock;
import com.jandroguard.decompiler.dad.basicblocks.ShortCircuitBlock;
import com.jandroguard.decompiler.dad.basicblocks.SwitchBlock;
import com.jandroguard.decompiler.dad.basicblocks.TryBlock;
import com.jandroguard.decompiler.dad.dast.MethodInfo;
import com.jandroguard.decompiler.dad.graph.Graph;
import com.jandroguard.decompiler.dad.instruction.BaseClass;
import com.jandroguard.decompiler.dad.instruction.BinaryCompExpression;
import com.jandroguard.decompiler.dad.instruction.BinaryExpression;
import com.jandroguard.decompiler.dad.instruction.Constant;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.InstanceExpression;
import com.jandroguard.decompiler.dad.instruction.InvokeInstruction;
import com.jandroguard.decompiler.dad.instruction.NewInstance;
import com.jandroguard.decompiler.dad.instruction.ThisParam;
import com.jandroguard.decompiler.dad.instruction.Variable;
import com.jandroguard.decompiler.dad.instruction.Visitor;

/**
 * 1:1 port of {@code androguard/decompiler/writer.py Writer}.
 *
 * <p>Walks the structured CFG and accumulates Java source text into
 * an internal buffer.  Call {@link #writeMethod()} to emit the method
 * signature + body, then {@link #toString()} to retrieve the source.</p>
 *
 * <p>The {@code buffer2} typed-section list mirrors Python verbatim
 * but is consumed by IDE tooling we don't reproduce here; it's kept
 * for fidelity and accessible via {@link #strExt()}.</p>
 */
public class Writer implements Visitor {

    private static final Logger logger = LoggerFactory.getLogger(Writer.class);

    private final Graph graph;
    private final MethodInfo method;
    private final Set<Node> visited_nodes = new HashSet<>();
    private int ind = 4;
    private final StringBuilder buffer = new StringBuilder();
    private final List<Object[]> buffer2 = new ArrayList<>();
    private final List<Node> loop_follow   = new ArrayList<>();
    private final List<Node> if_follow     = new ArrayList<>();
    private final List<Node> switch_follow = new ArrayList<>();
    private final List<Node> latch_node    = new ArrayList<>();
    private final List<Node> try_follow    = new ArrayList<>();
    private Node next_case = null;
    private boolean skip = false;
    private boolean need_break = true;
    private boolean constructor = false;

    public Writer(Graph graph, MethodInfo method) {
        this.graph = graph;
        this.method = method;
        loop_follow.add(null);
        if_follow.add(null);
        switch_follow.add(null);
        latch_node.add(null);
        try_follow.add(null);
    }

    @Override public String toString() { return buffer.toString(); }

    public List<Object[]> strExt() { return buffer2; }

    // -----------------------------------------------------------------
    //  Indent / write helpers
    // -----------------------------------------------------------------

    public void incInd() { ind += 4; }
    public void incInd(int i) { ind += 4 * i; }
    public void decInd() { ind -= 4; }
    public void decInd(int i) { ind -= 4 * i; }

    public String space() {
        if (skip) { skip = false; return ""; }
        StringBuilder sb = new StringBuilder(ind);
        for (int i = 0; i < ind; i++) sb.append(' ');
        return sb.toString();
    }

    public void writeInd() {
        if (skip) {
            skip = false;
        } else {
            String s = space();
            write(s);
            writeExt(new Object[]{"INDENTATION", s});
        }
    }

    public void write(String s) { buffer.append(s); }

    public void write(String s, Object data) {
        buffer.append(s);
        if (data != null) buffer2.add(new Object[]{data, s});
    }

    public void writeExt(Object[] t) { buffer2.add(t); }

    public void endIns() {
        write(";\n");
        writeExt(new Object[]{"END_INSTRUCTION", ";\n"});
    }

    public void writeIndVisitEnd(IRForm lhs, String s) { writeIndVisitEnd(lhs, s, null, null); }
    public void writeIndVisitEnd(IRForm lhs, String s, IRForm rhs, Object data) {
        writeInd();
        lhs.visit(this);
        write(s);
        writeExt(new Object[]{"TODO_4343", s, data});
        if (rhs != null) rhs.visit(this);
        endIns();
    }

    public void writeIndVisitEndExt(IRForm lhs, String before, String s, String after,
                                    IRForm rhs, Object data, String subsection) {
        writeInd();
        lhs.visit(this);
        write(before + s + after);
        writeExt(new Object[]{"BEFORE", before});
        writeExt(new Object[]{subsection, s, data});
        writeExt(new Object[]{"AFTER", after});
        if (rhs != null) rhs.visit(this);
        endIns();
    }

    public void writeInplaceIfPossible(Object lhs, Object rhs) {
        if (rhs instanceof BinaryExpression) {
            BinaryExpression be = (BinaryExpression) rhs;
            Object arg1Val = be.var_map.get(be.arg1);
            if (lhs == arg1Val) {
                Object exp_rhs = be.var_map.get(be.arg2);
                if (("+".equals(be.op) || "-".equals(be.op))
                        && exp_rhs instanceof Constant) {
                    Object iv = ((Constant) exp_rhs).getIntValue();
                    if (iv instanceof Number && ((Number) iv).intValue() == 1) {
                        writeIndVisitEnd((IRForm) lhs, be.op + be.op, null, be);
                        return;
                    }
                }
                writeIndVisitEnd((IRForm) lhs, " " + be.op + "= ", (IRForm) exp_rhs, be);
                return;
            }
        }
        writeIndVisitEnd((IRForm) lhs, " = ", (IRForm) rhs, rhs);
    }

    @Override public Object visitIns(IRForm ins) {
        ins.visit(this);
        return null;
    }

    // -----------------------------------------------------------------
    //  Method emission
    // -----------------------------------------------------------------

    public void writeMethod() {
        List<String> acc = new ArrayList<>();
        List<String> access = method.access();
        constructor = false;
        for (String modifier : access) {
            if ("constructor".equals(modifier)) {
                constructor = true;
                continue;
            }
            acc.add(modifier);
        }
        write("\n" + space());
        writeExt(new Object[]{"NEWLINE", "\n" + space()});
        if (!acc.isEmpty()) {
            String joined = String.join(" ", acc) + " ";
            write(joined);
            writeExt(new Object[]{"PROTOTYPE_ACCESS", joined});
        }
        if (constructor) {
            String full = Util.getType(method.cls_name());
            String name = full.substring(full.lastIndexOf('.') + 1);
            write(name);
            writeExt(new Object[]{"NAME_METHOD_PROTOTYPE", name, method});
        } else {
            String returnType = Util.getType(method.type());
            write(returnType + " " + method.name());
            writeExt(new Object[]{"PROTOTYPE_TYPE", returnType});
            writeExt(new Object[]{"SPACE", " "});
            writeExt(new Object[]{"NAME_METHOD_PROTOTYPE", method.name(), method});
        }
        List<Object> params = new ArrayList<>(method.lparams());
        if (!access.contains("static") && !params.isEmpty()) {
            params.remove(0);
        }
        StringBuilder proto = new StringBuilder();
        writeExt(new Object[]{"PARENTHESIS_START", "("});
        if (!method.params_type().isEmpty()) {
            for (int i = 0; i < method.params_type().size(); i++) {
                if (i > 0) {
                    proto.append(", ");
                    writeExt(new Object[]{"COMMA", ", "});
                }
                String p_type = method.params_type().get(i);
                Object param = i < params.size() ? params.get(i) : i;
                String t = Util.getType(p_type);
                proto.append(t).append(" p").append(param);
                writeExt(new Object[]{"ARG_TYPE", t});
                writeExt(new Object[]{"SPACE", " "});
                writeExt(new Object[]{"NAME_ARG", "p" + param, p_type, method});
            }
        }
        writeExt(new Object[]{"PARENTHESIS_END", ")"});
        write("(" + proto + ")");
        if (graph == null) {
            write(";\n");
            writeExt(new Object[]{"METHOD_END_NO_CONTENT", ";\n"});
            return;
        }
        write("\n" + space() + "{\n");
        writeExt(new Object[]{"METHOD_START", "\n" + space() + "{\n"});
        incInd();
        visitNode(graph.entry);
        decInd();
        write(space() + "}\n");
        writeExt(new Object[]{"METHOD_END", space() + "}\n"});
    }

    // -----------------------------------------------------------------
    //  Block visits
    // -----------------------------------------------------------------

    public void visitNode(Node node) {
        if (node == null) return;
        if (node == top(if_follow)
                || node == top(switch_follow)
                || node == top(loop_follow)
                || node == top(latch_node)
                || node == top(try_follow)) {
            return;
        }
        // Python's writer skips the visited check for return-typed
        // nodes so multiple `return` paths through a method all get
        // emitted.  But if a LoopBlock inherits is_return (e.g. an
        // obfuscated `while(true) { return X; }` whose body is the
        // single return block), the bypass turns into an infinite
        // recursion via visit_loop_node → visit_node → visit_loop_node.
        // Loops always cycle-break on a re-visit – there is no
        // is_loop flag on NodeType in our port; LoopBlock-ness is
        // detected via the runtime type instead.
        if (visited_nodes.contains(node)
                && (node instanceof LoopBlock || !node.type.is_return)) {
            return;
        }
        visited_nodes.add(node);
        if (node instanceof BasicBlock) {
            BasicBlock bb = (BasicBlock) node;
            for (Object var : bb.var_to_declare) {
                if (var instanceof Variable) {
                    ((Variable) var).visitDecl(this);
                    ((Variable) var).declared = true;
                }
            }
        }
        if (node instanceof LoopBlock) visitLoopNode((LoopBlock) node);
        else if (node instanceof CondBlock) visitCondNode((CondBlock) node);
        else if (node instanceof SwitchBlock) visitSwitchNode((SwitchBlock) node);
        else if (node instanceof TryBlock) visitTryNode((TryBlock) node);
        else if (node instanceof CatchBlock) visitCatchNodeBlock((CatchBlock) node);
        else if (node instanceof BasicBlock) {
            BasicBlock bb = (BasicBlock) node;
            if (bb.type.is_return) visitReturnNode(bb);
            else if (bb.type.is_throw) visitThrowNode(bb);
            else visitStatementNode(bb);
        }
    }

    public void visitLoopNode(LoopBlock loop) {
        Node follow = loop.follow.get("loop");
        if (Boolean.getBoolean("dadLoopTypeTrace")) {
            String flag = loop.looptype.is_endless ? "endless"
                    : loop.looptype.is_posttest ? "posttest"
                    : loop.looptype.is_pretest ? "pretest" : "?";
            Boolean latchIsCond = (loop.latch != null && loop.latch.type != null)
                    ? loop.latch.type.is_cond : null;
            System.out.printf(java.util.Locale.ROOT,
                    "  [cfg-java-loop] LOOP node=%s latch=%s latch.is_cond=%s flag=%s%n",
                    loop.getClass().getSimpleName(),
                    loop.latch != null ? loop.latch.getClass().getSimpleName() : null,
                    latchIsCond, flag);
        }
        if (follow == null && !loop.looptype.is_endless) {
            // Demoted from error to debug: loops that exit only via
            // break/return/throw and have no normal fall-through follow
            // are common in real-world bytecode (especially obfuscated
            // / state-machine code).  The writer continues emitting
            // the loop without the follow link, which is the intended
            // recovery path; an ERROR-level log here floods the corpus
            // run alongside the Graph "Multiple exit nodes" message.
            logger.debug("Loop has no follow !");
        }
        if (loop.looptype.is_pretest) {
            if (loop.true_ == follow) {
                loop.neg();
                Node tmp = loop.true_; loop.true_ = loop.false_; loop.false_ = tmp;
            }
            write(space() + "while (");
            writeExt(new Object[]{"WHILE", space() + "while ("});
            loop.visitCond(this);
            write(") {\n");
            writeExt(new Object[]{"WHILE_START", ") {\n"});
        } else if (loop.looptype.is_posttest) {
            write(space() + "do {\n");
            writeExt(new Object[]{"DO", space() + "do {\n"});
            latch_node.add(loop.latch);
        } else if (loop.looptype.is_endless) {
            write(space() + "while(true) {\n");
            writeExt(new Object[]{"WHILE_TRUE", space() + "while(true) {\n"});
        }
        incInd();
        loop_follow.add(follow);
        if (loop.looptype.is_pretest) {
            visitNode(loop.true_);
        } else {
            // Python visits loop.cond – a Condition tree.  Walk through
            // the cond's first leaf-ish member.  loop.cond is now duck-
            // typed (Object) – it can be a Condition or a raw Node when
            // while_block_struct wrapped the original block.
            if (loop.cond instanceof com.jandroguard.decompiler.dad.basicblocks.Condition) {
                com.jandroguard.decompiler.dad.basicblocks.Condition c =
                        (com.jandroguard.decompiler.dad.basicblocks.Condition) loop.cond;
                if (c.cond1 instanceof Node) {
                    visitNode((Node) c.cond1);
                }
            } else if (loop.cond instanceof Node) {
                visitNode((Node) loop.cond);
            }
        }
        loop_follow.remove(loop_follow.size() - 1);
        decInd();
        if (loop.looptype.is_pretest) {
            write(space() + "}\n");
            writeExt(new Object[]{"END_PRETEST", space() + "}\n"});
        } else if (loop.looptype.is_posttest) {
            latch_node.remove(latch_node.size() - 1);
            write(space() + "} while(");
            writeExt(new Object[]{"WHILE_POSTTEST", space() + "} while("});
            // Python: loop.latch.visit_cond(self) – latch is a CondBlock.
            if (loop.latch instanceof CondBlock) {
                ((CondBlock) loop.latch).visitCond(this);
            }
            write(");\n");
            writeExt(new Object[]{"POSTTEST_END", ");\n"});
        } else {
            incInd();
            visitNode(loop.latch);
            decInd();
            write(space() + "}\n");
            writeExt(new Object[]{"END_LOOP", space() + "}\n"});
        }
        if (follow != null) visitNode(follow);
    }

    public void visitCondNode(CondBlock cond) {
        Node follow = cond.follow.get("if");
        if (cond.false_ == cond.true_) {
            write(space() + "// Both branches of the condition point to the same code.\n");
            writeExt(new Object[]{"COMMENT_ERROR_MSG",
                    space() + "// Both branches of the condition point to the same code.\n"});
            write(space() + "// if (");
            writeExt(new Object[]{"COMMENT_IF", space() + "// if ("});
            cond.visitCond(this);
            write(") {\n");
            writeExt(new Object[]{"COMMENT_COND_END", ") {\n"});
            incInd();
            visitNode(cond.true_);
            decInd();
            write(space() + "// }\n", "COMMENT_IF_COND_END");
            return;
        }
        if (cond.false_ == top(loop_follow)) {
            cond.neg();
            Node tmp = cond.true_; cond.true_ = cond.false_; cond.false_ = tmp;
        }
        if (top(loop_follow) == cond.true_ || top(loop_follow) == cond.false_) {
            write(space() + "if (", "IF_2");
            cond.visitCond(this);
            write(") {\n", "IF_TRUE_2");
            incInd();
            write(space() + "break;\n", "BREAK");
            decInd();
            write(space() + "}\n", "IF_END_2");
            visitNode(cond.false_);
        } else if (follow != null) {
            if (cond.true_ == follow || cond.true_ == next_case
                    || (cond.true_ != null && cond.num > cond.true_.num)) {
                cond.neg();
                Node tmp = cond.true_; cond.true_ = cond.false_; cond.false_ = tmp;
            }
            if_follow.add(follow);
            if (cond.true_ != null) {
                write(space() + "if (", "IF");
                cond.visitCond(this);
                write(") {\n", "IF_TRUE");
                incInd();
                visitNode(cond.true_);
                decInd();
            }
            boolean isElse = !(follow == cond.true_ || follow == cond.false_);
            if (isElse && !visited_nodes.contains(cond.false_)) {
                write(space() + "} else {\n", "IF_FALSE");
                incInd();
                visitNode(cond.false_);
                decInd();
            }
            if_follow.remove(if_follow.size() - 1);
            write(space() + "}\n", "IF_END");
            visitNode(follow);
        } else {
            write(space() + "if (", "IF_3");
            cond.visitCond(this);
            write(") {\n", "IF_COND_3");
            incInd();
            visitNode(cond.true_);
            decInd();
            write(space() + "} else {\n", "ELSE_3");
            incInd();
            visitNode(cond.false_);
            decInd();
            write(space() + "}\n", "IF_END_3");
        }
    }

    @Override public Object visitShortCircuitCondition(boolean nnot, boolean aand,
                                                        Object cond1, Object cond2) {
        if (nnot) {
            // cond1.neg()
            if (cond1 instanceof CondBlock) ((CondBlock) cond1).neg();
            else if (cond1 instanceof com.jandroguard.decompiler.dad.basicblocks.Condition)
                ((com.jandroguard.decompiler.dad.basicblocks.Condition) cond1).neg();
        }
        write("(", "TODO24");
        if (cond1 instanceof CondBlock) ((CondBlock) cond1).visitCond(this);
        else if (cond1 instanceof com.jandroguard.decompiler.dad.basicblocks.Condition)
            ((com.jandroguard.decompiler.dad.basicblocks.Condition) cond1).visit(this);
        String op = aand ? "&&" : "||";
        write(") " + op + " (", "TODO25");
        if (cond2 instanceof CondBlock) ((CondBlock) cond2).visitCond(this);
        else if (cond2 instanceof com.jandroguard.decompiler.dad.basicblocks.Condition)
            ((com.jandroguard.decompiler.dad.basicblocks.Condition) cond2).visit(this);
        write(")", "TODO26");
        return null;
    }

    public void visitSwitchNode(SwitchBlock sw) {
        List<IRForm> lins = sw.getIns();
        for (int i = 0; i < lins.size() - 1; i++) visitIns(lins.get(i));
        IRForm switch_ins = lins.get(lins.size() - 1);
        write(space() + "switch (", "SWITCH");
        visitIns(switch_ins);
        write(") {\n", "SWITCH_END");
        Node follow = sw.follow.get("switch");
        List<Node> cases = sw.cases;
        switch_follow.add(follow);
        Node default_ = sw.default_;
        for (int i = 0; i < cases.size(); i++) {
            Node node = cases.get(i);
            if (visited_nodes.contains(node)) continue;
            incInd();
            for (Object case_ : sw.node_to_case.getOrDefault(node, java.util.Collections.emptyList())) {
                write(space() + "case " + case_ + ":\n", "CASE_XX");
            }
            next_case = (i + 1 < cases.size()) ? cases.get(i + 1) : null;
            if (node == default_) {
                write(space() + "default:\n", "CASE_DEFAULT");
                default_ = null;
            }
            incInd();
            visitNode(node);
            if (need_break) write(space() + "break;\n", "CASE_BREAK");
            else need_break = true;
            decInd(2);
        }
        if (default_ != null && default_ != follow) {
            incInd();
            write(space() + "default:\n", "CASE_DEFAULT_2");
            incInd();
            visitNode(default_);
            decInd(2);
        }
        write(space() + "}\n", "CASE_END");
        switch_follow.remove(switch_follow.size() - 1);
        visitNode(follow);
    }

    public void visitStatementNode(BasicBlock stmt) {
        List<Node> sucs = graph.sucs(stmt);
        for (IRForm ins : stmt.getIns()) visitIns(ins);
        if (sucs.size() == 1) {
            if (sucs.get(0) == top(loop_follow)) {
                write(space() + "break;\n", "BREAK_2");
            } else if (sucs.get(0) == next_case) {
                need_break = false;
            } else {
                visitNode(sucs.get(0));
            }
        }
    }

    public void visitTryNode(TryBlock tn) {
        write(space() + "try {\n", "TRY_START");
        incInd();
        try_follow.add(tn.follow.get("if"));
        visitNode(tn.try_start);
        decInd();
        write(space() + "}", "TRY_START_END");
        for (Node catchNode : tn.catch_) visitNode(catchNode);
        write("\n", "NEWLINE_END_TRY");
        Node afterTry = try_follow.remove(try_follow.size() - 1);
        visitNode(afterTry);
    }

    public void visitCatchNodeBlock(CatchBlock cb) {
        write(" catch (", "CATCH");
        cb.visitException(this);
        write(") {\n", "CATCH_START");
        incInd();
        visitNode(cb.catch_start);
        decInd();
        write(space() + "}", "CATCH_END");
    }

    public void visitReturnNode(BasicBlock ret) {
        need_break = false;
        for (IRForm ins : ret.getIns()) visitIns(ins);
    }

    public void visitThrowNode(BasicBlock thr) {
        for (IRForm ins : thr.getIns()) visitIns(ins);
    }

    @Override public Object visitDecl(Variable var) {
        if (!var.declared) {
            String varType = var.getType();
            if (varType == null) varType = "unknownType";
            write(space() + Util.getType(varType) + " v" + var.name, "DECLARATION");
            endIns();
        }
        return null;
    }

    // -----------------------------------------------------------------
    //  Visitor protocol – each maps to {@code visit_<x>} in writer.py
    // -----------------------------------------------------------------

    @Override public Object visitConstant(Object cst) {
        if (cst instanceof String) {
            write(string((String) cst), "CONSTANT_STRING");
        } else {
            // Python: '%r' % cst – for ints this is just str(cst), floats too.
            write(repr(cst), "CONSTANT_INTEGER");
        }
        return null;
    }

    @Override public Object visitBaseClass(String cls, Object data) {
        write(cls);
        writeExt(new Object[]{"NAME_BASE_CLASS", cls, data});
        return null;
    }

    @Override public Object visitVariable(Variable var) {
        String varType = var.getType();
        if (varType == null) varType = "unknownType";
        if (!var.declared) {
            write(Util.getType(varType) + " ");
            writeExt(new Object[]{"VARIABLE_TYPE", Util.getType(varType), varType});
            writeExt(new Object[]{"SPACE", " "});
            var.declared = true;
        }
        write("v" + var.name);
        writeExt(new Object[]{"NAME_VARIABLE", "v" + var.name, var, varType});
        return null;
    }

    @Override public Object visitParam(Object param, Object data) {
        write("p" + param);
        writeExt(new Object[]{"NAME_PARAM", "p" + param, data});
        return null;
    }

    @Override public Object visitThis()   { write("this", "THIS"); return null; }
    @Override public Object visitSuper()  { write("super"); return null; }

    @Override public Object visitAssign(Object lhs, IRForm rhs) {
        if (lhs != null) {
            writeInplaceIfPossible(lhs, rhs);
            return null;
        }
        writeInd();
        rhs.visit(this);
        if (!skip) endIns();
        return null;
    }

    @Override public Object visitMoveResult(Object lhs, Object rhs) {
        writeIndVisitEnd((IRForm) lhs, " = ", (IRForm) rhs, null);
        return null;
    }

    @Override public Object visitMove(Object lhs, Object rhs) {
        if (lhs != rhs) writeInplaceIfPossible(lhs, rhs);
        return null;
    }

    @Override public Object visitAstore(Object array, Object index, Object rhs, IRForm data) {
        writeInd();
        ((IRForm) array).visit(this);
        write("[", new Object[]{"ASTORE_START", data});
        ((IRForm) index).visit(this);
        write("] = ", "ASTORE_END");
        ((IRForm) rhs).visit(this);
        endIns();
        return null;
    }

    @Override public Object visitPutStatic(String cls, String name, Object rhs) {
        writeInd();
        write(cls + "." + name + " = ", "STATIC_PUT");
        ((IRForm) rhs).visit(this);
        endIns();
        return null;
    }

    @Override public Object visitPutInstance(Object lhs, String name, Object rhs, String data) {
        writeIndVisitEndExt((IRForm) lhs, ".", name, " = ",
                (IRForm) rhs, data, "NAME_CLASS_ASSIGNMENT");
        return null;
    }

    @Override public Object visitNew(String atype, Object data) {
        write("new " + Util.getType(atype));
        writeExt(new Object[]{"NEW", "new "});
        Object dataType = data;
        // Python: data.type, data – we fall back to atype if the
        // duck-typed access can't be made.
        Object resolvedType = atype;
        try {
            if (data != null && data.getClass().getField("type") != null) {
                resolvedType = data.getClass().getField("type").get(data);
            }
        } catch (Exception ignored) { /* keep atype */ }
        writeExt(new Object[]{"NAME_CLASS_NEW", Util.getType(atype), resolvedType, dataType});
        return null;
    }

    @Override public Object visitInvoke(String name, Object base, List<String> ptype,
                                         String rtype, List<Object> args, IRForm invokeInstr) {
        if (base instanceof ThisParam) {
            ThisParam tp = (ThisParam) base;
            if ("<init>".equals(name)) {
                if (constructor && args.isEmpty()) {
                    skip = true;
                    return null;
                }
                if (invokeInstr instanceof InvokeInstruction) {
                    InvokeInstruction ii = (InvokeInstruction) invokeInstr;
                    String tpType = tp.getType();
                    String inner = (tpType != null && tpType.startsWith("L") && tpType.endsWith(";"))
                            ? tpType.substring(1, tpType.length() - 1).replace('/', '.')
                            : tpType;
                    if (!java.util.Objects.equals(inner, ii.cls)) {
                        tp.super_ = true;
                    }
                }
            }
        }
        ((IRForm) base).visit(this);
        if (!"<init>".equals(name)) {
            String call_name = computeCallName(base, name);
            write("." + name);
            writeExt(new Object[]{"INVOKE", "."});
            writeExt(new Object[]{"NAME_METHOD_INVOKE", name, call_name, ptype, rtype, base, invokeInstr});
        }
        write("(", "PARAM_START");
        boolean comma = false;
        for (Object arg : args) {
            if (comma) write(", ", "PARAM_SEPARATOR");
            comma = true;
            ((IRForm) arg).visit(this);
        }
        write(")", "PARAM_END");
        return null;
    }

    private static String computeCallName(Object base, String name) {
        if (base instanceof BaseClass) {
            return ((BaseClass) base).cls + " -> " + name;
        }
        if (base instanceof InstanceExpression) {
            return ((InstanceExpression) base).ftype + " -> " + name;
        }
        if (base instanceof InvokeInstruction) {
            // Walk down nested invoke base chain looking for a NewInstance.
            IRForm b = (IRForm) base;
            while (b instanceof InvokeInstruction) {
                InvokeInstruction ii = (InvokeInstruction) b;
                Object next = ii.var_map.get(ii.base);
                if (next instanceof NewInstance) {
                    return ((NewInstance) next).type + " -> " + name;
                }
                if (next instanceof InvokeInstruction) {
                    b = (IRForm) next;
                    continue;
                }
                return "UNKNOWN_TODO";
            }
        }
        if (base instanceof ThisParam) return "this -> " + name;
        if (base instanceof Variable) {
            String vt = ((Variable) base).getType();
            return vt + " -> " + name;
        }
        return "UNKNOWN_TODO2";
    }

    @Override public Object visitReturnVoid() {
        writeInd();
        write("return", "RETURN");
        endIns();
        return null;
    }

    @Override public Object visitReturn(Object arg) {
        writeInd();
        write("return ", "RETURN");
        ((IRForm) arg).visit(this);
        endIns();
        return null;
    }

    @Override public Object visitNop() { return null; }

    @Override public Object visitSwitch(Object arg) {
        ((IRForm) arg).visit(this);
        return null;
    }

    @Override public Object visitCheckCast(Object arg, String atype) {
        write("((" + atype + ") ", "CHECKCAST");
        ((IRForm) arg).visit(this);
        write(")");
        return null;
    }

    @Override public Object visitAload(Object array, Object index) {
        ((IRForm) array).visit(this);
        write("[", "ALOAD_START");
        ((IRForm) index).visit(this);
        write("]", "ALOAD_END");
        return null;
    }

    @Override public Object visitAlength(Object array) {
        ((IRForm) array).visit(this);
        write(".length", "ARRAY_LENGTH");
        return null;
    }

    @Override public Object visitNewArray(String atype, Object size) {
        write("new " + Util.getType(atype.substring(1)) + "[", "NEW_ARRAY");
        ((IRForm) size).visit(this);
        write("]", "NEW_ARRAY_END");
        return null;
    }

    @Override public Object visitFilledNewArray(String atype, int size, List<Object> args) {
        write("new " + Util.getType(atype) + " {", "NEW_ARRAY_FILLED");
        for (int idx = 0; idx < args.size(); idx++) {
            ((IRForm) args.get(idx)).visit(this);
            if (idx + 1 < args.size()) write(", ", "COMMA");
        }
        write("})", "NEW_ARRAY_FILLED_END");
        return null;
    }

    @Override public Object visitFillArray(Object array, Object value) {
        writeInd();
        ((IRForm) array).visit(this);
        write(" = {", "ARRAY_FILLED");
        // The payload comes from MethodAnalysis as a JandroGuard core
        // Instruction whose getElementWidth / getElementCount / getData
        // accessors mirror Python's value.element_width / value.size /
        // value.getData().
        if (value instanceof com.jandroguard.core.dex.Instruction) {
            com.jandroguard.core.dex.Instruction payload =
                    (com.jandroguard.core.dex.Instruction) value;
            int elemSize = payload.getElementWidth();
            int valSize = payload.getElementCount();
            byte[] data = payload.getData();
            // Pick a struct-format equivalent (matches Python writer.py:
            // 1->'b', 2->'h', 4->'i', 8->'d').
            char elemId;
            int actualSize = elemSize;
            switch (elemSize) {
                case 1: elemId = 'b'; break;
                case 2: elemId = 'h'; break;
                case 4: elemId = 'i'; break;
                case 8: elemId = 'd'; break;
                default:
                    logger.warn("Unknown element size {} for array. Assume bytes.", elemSize);
                    elemId = 'b';
                    actualSize = 1;
                    break;
            }
            List<String> tab = new ArrayList<>();
            for (int i = 0; i + actualSize <= data.length && tab.size() < valSize; i += actualSize) {
                tab.add(unpackElement(elemId, data, i, actualSize));
            }
            write(String.join(", ", tab), "COMMA");
        }
        write("}", "ARRAY_FILLED_END");
        endIns();
        return null;
    }

    private static String unpackElement(char fmt, byte[] data, int off, int size) {
        ByteBuffer buf = ByteBuffer.wrap(data, off, size).order(ByteOrder.LITTLE_ENDIAN);
        switch (fmt) {
            case 'b': return Byte.toString(buf.get());
            case 'h': return Short.toString(buf.getShort());
            case 'i': return Integer.toString(buf.getInt());
            case 'd': return Double.toString(buf.getDouble());
            default:  return Byte.toString(buf.get());
        }
    }

    @Override public Object visitMoveException(Object var, Object data) {
        Variable v = (Variable) var;
        v.declared = true;
        String varType = v.getType();
        if (varType == null) varType = "unknownType";
        write(Util.getType(varType) + " v" + v.name);
        Object dataType = (data instanceof IRForm) ? ((IRForm) data).getType() : data;
        writeExt(new Object[]{"EXCEPTION_TYPE", Util.getType(varType), dataType});
        writeExt(new Object[]{"SPACE", " "});
        writeExt(new Object[]{"NAME_CLASS_EXCEPTION", "v" + v.value(), dataType, data});
        return null;
    }

    @Override public Object visitMonitorEnter(Object ref) {
        writeInd();
        write("synchronized(", "SYNCHRONIZED");
        ((IRForm) ref).visit(this);
        write(") {\n", "SYNCHRONIZED_END");
        incInd();
        return null;
    }

    @Override public Object visitMonitorExit(Object ref) {
        decInd();
        writeInd();
        write("}\n", "MONITOR_EXIT");
        return null;
    }

    @Override public Object visitThrow(Object ref) {
        writeInd();
        write("throw ", "THROW");
        ((IRForm) ref).visit(this);
        endIns();
        return null;
    }

    @Override public Object visitBinaryExpression(String op, Object arg1, Object arg2) {
        write("(", "BINARY_EXPRESSION_START");
        ((IRForm) arg1).visit(this);
        write(" " + op + " ", "TODO58");
        ((IRForm) arg2).visit(this);
        write(")", "BINARY_EXPRESSION_END");
        return null;
    }

    @Override public Object visitUnaryExpression(String op, Object arg) {
        write("(" + op + " ", "UNARY_EXPRESSION_START");
        ((IRForm) arg).visit(this);
        write(")", "UNARY_EXPRESSION_END");
        return null;
    }

    @Override public Object visitCast(String op, Object arg) {
        write("(" + op + " ", "CAST_START");
        ((IRForm) arg).visit(this);
        write(")", "CAST_END");
        return null;
    }

    @Override public Object visitCondExpression(String op, Object arg1, Object arg2) {
        ((IRForm) arg1).visit(this);
        write(" " + op + " ", "COND_EXPRESSION");
        ((IRForm) arg2).visit(this);
        return null;
    }

    @Override public Object visitCondzExpression(String op, Object arg) {
        if (arg instanceof BinaryCompExpression) {
            BinaryCompExpression bc = (BinaryCompExpression) arg;
            bc.op = op;
            bc.visit(this);
            return null;
        }
        String atype = (arg instanceof IRForm) ? String.valueOf(((IRForm) arg).getType()) : "null";
        if ("Z".equals(atype)) {
            if (Op.EQUAL.equals(op)) write("!", "NEGATE");
            ((IRForm) arg).visit(this);
        } else {
            ((IRForm) arg).visit(this);
            if (atype != null && "VBSCIJFD".indexOf(atype) >= 0) {
                write(" " + op + " 0", "TODO64");
            } else {
                write(" " + op + " null", "TODO65");
            }
        }
        return null;
    }

    @Override public Object visitGetInstance(Object arg, String name, String data) {
        ((IRForm) arg).visit(this);
        write("." + name);
        writeExt(new Object[]{"GET_INSTANCE", "."});
        writeExt(new Object[]{"NAME_CLASS_INSTANCE", name, data});
        return null;
    }

    @Override public Object visitGetStatic(String cls, String name) {
        write(cls + "." + name, "GET_STATIC");
        return null;
    }

    // -----------------------------------------------------------------
    //  Helpers
    // -----------------------------------------------------------------

    private static Node top(List<Node> stack) {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    /** Approximation of Python's {@code '%r' % cst}. */
    private static String repr(Object cst) {
        if (cst == null) return "None";
        if (cst instanceof String) return "'" + cst + "'";
        return String.valueOf(cst);
    }

    private void write(String s, Object[] data) {
        write(s, (Object) data);
    }

    /**
     * 1:1 port of the module-level {@code string(s)} helper.
     *
     * <p>Quotes a string literal with the same backslash-u
     * lowercase-hex escape scheme androguard's writer uses for
     * non-ASCII characters.  The high segment is unmasked, so BMP
     * characters take 4 hex digits and supplementary code points take
     * 5 (e.g. U+1F64F → backslash-u 1f64f).  Internal special-character
     * handling for carriage-return / line-feed / tab mirrors Python's
     * {@code c.encode('unicode-escape')} fallback.</p>
     */
    public static String string(String s) {
        StringBuilder ret = new StringBuilder("\"");
        // Iterate by Unicode code point – Python's `for c in s` yields one
        // element per code point, so a non-BMP character like U+1F64F
        // becomes a single 5-hex-digit escape (ὤf), not the
        // UTF-16 surrogate pair Java would produce char-by-char.
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= ' ' && cp < 0x7F) {
                if (cp == '\'' || cp == '"' || cp == '\\') ret.append('\\');
                ret.append((char) cp);
                continue;
            } else if (cp <= 0x7F) {
                if (cp == '\r') { ret.append("\\r"); continue; }
                if (cp == '\n') { ret.append("\\n"); continue; }
                if (cp == '\t') { ret.append("\\t"); continue; }
            }
            // Match Python: high segment is `cp >> 12` UN-masked, so
            // supplementary code points emit >4 hex digits (e.g.
            // U+1F64F → ὤf).  The other three nibbles are masked.
            ret.append("\\u");
            ret.append(String.format(Locale.ROOT, "%x", cp >>> 12));
            ret.append(String.format(Locale.ROOT, "%x", (cp >> 8) & 0x0F));
            ret.append(String.format(Locale.ROOT, "%x", (cp >> 4) & 0x0F));
            ret.append(String.format(Locale.ROOT, "%x", cp & 0x0F));
        }
        ret.append('"');
        return ret.toString();
    }
}
