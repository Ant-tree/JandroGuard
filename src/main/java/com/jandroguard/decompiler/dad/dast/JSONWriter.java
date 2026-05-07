package com.jandroguard.decompiler.dad.dast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Op;
import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.basicblocks.BasicBlock;
import com.jandroguard.decompiler.dad.basicblocks.CatchBlock;
import com.jandroguard.decompiler.dad.basicblocks.CondBlock;
import com.jandroguard.decompiler.dad.basicblocks.LoopBlock;
import com.jandroguard.decompiler.dad.basicblocks.ShortCircuitBlock;
import com.jandroguard.decompiler.dad.basicblocks.SwitchBlock;
import com.jandroguard.decompiler.dad.basicblocks.TryBlock;
import com.jandroguard.decompiler.dad.graph.Graph;
import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.instruction.ArrayLengthExpression;
import com.jandroguard.decompiler.dad.instruction.ArrayLoadExpression;
import com.jandroguard.decompiler.dad.instruction.ArrayStoreInstruction;
import com.jandroguard.decompiler.dad.instruction.AssignExpression;
import com.jandroguard.decompiler.dad.instruction.BaseClass;
import com.jandroguard.decompiler.dad.instruction.BinaryCompExpression;
import com.jandroguard.decompiler.dad.instruction.BinaryExpression;
import com.jandroguard.decompiler.dad.instruction.CastExpression;
import com.jandroguard.decompiler.dad.instruction.CheckCastExpression;
import com.jandroguard.decompiler.dad.instruction.ConditionalExpression;
import com.jandroguard.decompiler.dad.instruction.ConditionalZExpression;
import com.jandroguard.decompiler.dad.instruction.Constant;
import com.jandroguard.decompiler.dad.instruction.FillArrayExpression;
import com.jandroguard.decompiler.dad.instruction.FilledArrayExpression;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.InstanceExpression;
import com.jandroguard.decompiler.dad.instruction.InstanceInstruction;
import com.jandroguard.decompiler.dad.instruction.InvokeInstruction;
import com.jandroguard.decompiler.dad.instruction.MonitorEnterExpression;
import com.jandroguard.decompiler.dad.instruction.MonitorExitExpression;
import com.jandroguard.decompiler.dad.instruction.MoveExceptionExpression;
import com.jandroguard.decompiler.dad.instruction.MoveExpression;
import com.jandroguard.decompiler.dad.instruction.MoveResultExpression;
import com.jandroguard.decompiler.dad.instruction.NewArrayExpression;
import com.jandroguard.decompiler.dad.instruction.NewInstance;
import com.jandroguard.decompiler.dad.instruction.NopExpression;
import com.jandroguard.decompiler.dad.instruction.Param;
import com.jandroguard.decompiler.dad.instruction.ReturnInstruction;
import com.jandroguard.decompiler.dad.instruction.StaticExpression;
import com.jandroguard.decompiler.dad.instruction.StaticInstruction;
import com.jandroguard.decompiler.dad.instruction.SwitchExpression;
import com.jandroguard.decompiler.dad.instruction.ThisParam;
import com.jandroguard.decompiler.dad.instruction.ThrowExpression;
import com.jandroguard.decompiler.dad.instruction.UnaryExpression;
import com.jandroguard.decompiler.dad.instruction.Variable;

/**
 * 1:1 port of {@code androguard/decompiler/dast.py JSONWriter}.
 *
 * <p>Walks the structured CFG and produces a JSON-able tree of
 * heterogeneous {@code List<Object>} nodes – exactly the shape
 * Python's upstream {@code decompileMethodAST} consumers expect.</p>
 */
public class JSONWriter {

    private static final Logger logger = LoggerFactory.getLogger(JSONWriter.class);

    private final Graph graph;
    private final MethodInfo method;

    private final Set<Node> visited_nodes = new HashSet<>();
    /** Stack of follow-pointers, all initially {@code [null]} per Python. */
    private final List<Node> loop_follow   = new ArrayList<>();
    private final List<Node> if_follow     = new ArrayList<>();
    private final List<Node> switch_follow = new ArrayList<>();
    private final List<Node> latch_node    = new ArrayList<>();
    private final List<Node> try_follow    = new ArrayList<>();
    private Node next_case = null;
    private boolean need_break = true;
    private boolean constructor = false;

    /** Block-context stack – {@code __enter__} pushes, {@code __exit__} pops. */
    private final List<List<Object>> context = new ArrayList<>();

    public JSONWriter(Graph graph, MethodInfo method) {
        this.graph = graph;
        this.method = method;
        loop_follow.add(null);
        if_follow.add(null);
        switch_follow.add(null);
        latch_node.add(null);
        try_follow.add(null);
    }

    // -----------------------------------------------------------------
    //  Block / context helpers
    // -----------------------------------------------------------------

    /** Mirrors Python's {@code __enter__}: pushes a fresh statement block. */
    public List<Object> pushBlock() {
        List<Object> block = statementBlock();
        context.add(block);
        return block;
    }

    /** Mirrors Python's {@code __exit__}: pops the most recently pushed block. */
    public void popBlock() {
        context.remove(context.size() - 1);
    }

    /** {@code self.add(val)} – append to the top-of-stack block. */
    public void add(Object val) {
        _append(context.get(context.size() - 1), val);
    }

    /** {@code self.visit_ins(op)} – instruction-level visit dispatch. */
    public void visitIns(IRForm op) {
        add(_visit_ins(op, constructor));
    }

    // -----------------------------------------------------------------
    //  Top-level: get_ast()
    // -----------------------------------------------------------------

    /** 1:1 port of {@code get_ast()}. */
    public Map<String, Object> getAst() {
        List<String> flags = new ArrayList<>(method.access());
        if (flags.contains("constructor")) {
            flags.remove("constructor");
            this.constructor = true;
        }
        List<Object> params = new ArrayList<>(method.lparams());
        if (!method.access().contains("static")) {
            if (!params.isEmpty()) params.remove(0);
        }
        if (params.size() != method.params_type().size()) {
            // DAD doesn't create params for abstract / native methods.
            if (!(flags.contains("abstract") || flags.contains("native"))) {
                throw new IllegalStateException("non-abstract/native method missing params");
            }
            params.clear();
            for (int i = 0; i < method.params_type().size(); i++) params.add(i);
        }
        List<Object> paramdecls = new ArrayList<>();
        for (int i = 0; i < method.params_type().size(); i++) {
            String ptype = method.params_type().get(i);
            Object name = params.get(i);
            Object t = parse_descriptor(ptype);
            Object v = local("p" + name);
            paramdecls.add(var_decl(t, v));
        }
        Object body;
        if (graph == null) {
            body = null;
        } else {
            body = pushBlock();
            try {
                visitNode(graph.entry);
            } finally {
                popBlock();
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("triple", method.triple());
        out.put("flags", flags);
        out.put("ret", parse_descriptor(method.type()));
        out.put("params", paramdecls);
        out.put("comments", new ArrayList<>());
        out.put("body", body);
        return out;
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
        if (!node.type.is_return && visited_nodes.contains(node)) return;
        visited_nodes.add(node);
        if (node instanceof BasicBlock) {
            BasicBlock bb = (BasicBlock) node;
            for (Object var : bb.var_to_declare) {
                if (var instanceof Variable && !((Variable) var).declared) {
                    add(visitDecl((Variable) var, null));
                    ((Variable) var).declared = true;
                }
            }
        }
        if (node instanceof LoopBlock) visitLoopNode((LoopBlock) node);
        else if (node instanceof CondBlock) visitCondNode((CondBlock) node);
        else if (node instanceof SwitchBlock) visitSwitchNode((SwitchBlock) node);
        else if (node instanceof TryBlock) visitTryNode((TryBlock) node);
        else if (node instanceof CatchBlock) {
            // Caught via the parent TryBlock.visit; standalone visit is a no-op.
        } else if (node instanceof BasicBlock) {
            BasicBlock bb = (BasicBlock) node;
            if (bb.type.is_return) visitReturnNode(bb);
            else if (bb.type.is_throw) visitThrowNode(bb);
            else visitStatementNode(bb);
        }
    }

    public void visitLoopNode(LoopBlock loop) {
        Boolean isDo = null;
        Object cond_expr = null;
        Object body;

        Node follow = loop.follow.get("loop");
        if (loop.looptype.is_pretest) {
            if (loop.true_ == follow) {
                loop.neg();
                Node tmp = loop.true_;
                loop.true_ = loop.false_;
                loop.false_ = tmp;
            }
            isDo = false;
            cond_expr = getCond(loop);
        } else if (loop.looptype.is_posttest) {
            isDo = true;
            latch_node.add(loop.latch);
        } else if (loop.looptype.is_endless) {
            isDo = false;
            cond_expr = literalBool(true);
        }

        body = pushBlock();
        try {
            loop_follow.add(follow);
            if (loop.looptype.is_pretest) {
                visitNode(loop.true_);
            } else {
                // Python: self.visit_node(loop.cond) – LoopBlock wraps a Condition,
                // not a graph node.  Treat the cond's nested CondBlocks as the
                // inner walk by visiting both arms via Condition's
                // sub-conditions when reachable.  loop.cond is now duck-typed
                // (Object) so it may be either a Condition or a raw Node.
                if (loop.cond instanceof com.jandroguard.decompiler.dad.basicblocks.Condition) {
                    com.jandroguard.decompiler.dad.basicblocks.Condition c =
                            (com.jandroguard.decompiler.dad.basicblocks.Condition) loop.cond;
                    if (c.cond1 instanceof Node) visitNode((Node) c.cond1);
                } else if (loop.cond instanceof Node) {
                    visitNode((Node) loop.cond);
                }
            }
            loop_follow.remove(loop_follow.size() - 1);

            if (loop.looptype.is_pretest) {
                // pass
            } else if (loop.looptype.is_posttest) {
                latch_node.remove(latch_node.size() - 1);
                cond_expr = getCond((Node) loop.latch);
            } else {
                visitNode(loop.latch);
            }
        } finally {
            popBlock();
        }
        if (cond_expr == null || isDo == null) {
            throw new IllegalStateException("visitLoopNode: cond_expr / isDo unset");
        }
        add(loopStmt(isDo, cond_expr, body));
        if (follow != null) visitNode(follow);
    }

    public void visitCondNode(CondBlock cond) {
        Object cond_expr = null;
        List<Object> scopes = new ArrayList<>();

        Node follow = cond.follow.get("if");
        if (cond.false_ == cond.true_) {
            add(expressionStmt(getCond(cond)));
            visitNode(cond.true_);
            return;
        }
        if (cond.false_ == top(loop_follow)) {
            cond.neg();
            Node tmp = cond.true_; cond.true_ = cond.false_; cond.false_ = tmp;
        }
        if (top(loop_follow) == cond.true_ || top(loop_follow) == cond.false_) {
            cond_expr = getCond(cond);
            Object scope1 = pushBlock();
            try {
                add(jumpStmt("break"));
            } finally {
                popBlock();
            }
            scopes.add(scope1);

            Object scope2 = pushBlock();
            try {
                visitNode(cond.false_);
            } finally {
                popBlock();
            }
            scopes.add(scope2);
            add(ifStmt(cond_expr, scopes));
        } else if (follow != null) {
            if (cond.true_ == follow || cond.true_ == next_case
                    || cond.num > (cond.true_ != null ? cond.true_.num : Integer.MIN_VALUE)) {
                cond.neg();
                Node tmp = cond.true_; cond.true_ = cond.false_; cond.false_ = tmp;
            }
            if_follow.add(follow);
            if (cond.true_ != null) {
                cond_expr = getCond(cond);
                Object scope = pushBlock();
                try {
                    visitNode(cond.true_);
                } finally {
                    popBlock();
                }
                scopes.add(scope);
            }
            boolean isElse = !(follow == cond.true_ || follow == cond.false_);
            if (isElse && !visited_nodes.contains(cond.false_)) {
                Object scope = pushBlock();
                try {
                    visitNode(cond.false_);
                } finally {
                    popBlock();
                }
                scopes.add(scope);
            }
            if_follow.remove(if_follow.size() - 1);
            add(ifStmt(cond_expr, scopes));
            visitNode(follow);
        } else {
            cond_expr = getCond(cond);
            Object scope1 = pushBlock();
            try { visitNode(cond.true_); } finally { popBlock(); }
            scopes.add(scope1);
            Object scope2 = pushBlock();
            try { visitNode(cond.false_); } finally { popBlock(); }
            scopes.add(scope2);
            add(ifStmt(cond_expr, scopes));
        }
    }

    public void visitSwitchNode(SwitchBlock sw) {
        List<IRForm> lins = sw.getIns();
        for (int i = 0; i < lins.size() - 1; i++) visitIns(lins.get(i));
        IRForm switch_ins = lins.get(lins.size() - 1);
        Object cond_expr = visitExpr(switch_ins);
        List<Object[]> ksv_pairs = new ArrayList<>();
        Node follow = sw.follow.get("switch");
        List<Node> cases = sw.cases;
        switch_follow.add(follow);
        Node default_ = sw.default_;
        for (int i = 0; i < cases.size(); i++) {
            Node node = cases.get(i);
            if (visited_nodes.contains(node)) continue;
            List<Object> cur_ks = new ArrayList<>(sw.node_to_case.getOrDefault(node, Collections.emptyList()));
            next_case = (i + 1 < cases.size()) ? cases.get(i + 1) : null;
            if (node == default_) {
                cur_ks.add(null);
                default_ = null;
            }
            Object body = pushBlock();
            try {
                visitNode(node);
                if (need_break) add(jumpStmt("break"));
                else need_break = true;
            } finally {
                popBlock();
            }
            ksv_pairs.add(new Object[]{cur_ks, body});
        }
        if (default_ != null && default_ != follow) {
            Object body = pushBlock();
            try { visitNode(default_); } finally { popBlock(); }
            List<Object> wrap = new ArrayList<>();
            wrap.add(null);
            ksv_pairs.add(new Object[]{wrap, body});
        }
        add(switchStmt(cond_expr, ksv_pairs));
        switch_follow.remove(switch_follow.size() - 1);
        visitNode(follow);
    }

    public void visitStatementNode(BasicBlock stmt) {
        List<Node> sucs = graph.sucs(stmt);
        for (IRForm ins : stmt.getIns()) visitIns(ins);
        if (sucs.size() == 1) {
            if (sucs.get(0) == top(loop_follow)) {
                add(jumpStmt("break"));
            } else if (sucs.get(0) == next_case) {
                need_break = false;
            } else {
                visitNode(sucs.get(0));
            }
        }
    }

    public void visitTryNode(TryBlock tn) {
        Object tryb = pushBlock();
        try {
            try_follow.add(tn.follow.get("if"));
            visitNode(tn.try_start);
        } finally {
            popBlock();
        }
        List<Object[]> pairs = new ArrayList<>();
        for (Node catchNode : tn.catch_) {
            CatchBlock cb = (CatchBlock) catchNode;
            String ctype;
            String name;
            if (cb.exception_ins != null) {
                IRForm ins = cb.exception_ins;
                if (!(ins instanceof MoveExceptionExpression)) {
                    throw new IllegalStateException("exception_ins not MoveExceptionExpression");
                }
                MoveExceptionExpression mex = (MoveExceptionExpression) ins;
                Variable var = (Variable) mex.var_map.get(mex.ref);
                var.declared = true;
                ctype = var.getType();
                name = "v" + var.name;
            } else {
                ctype = cb.catch_type;
                name = "_";
            }
            Object catch_decl = var_decl(parse_descriptor(ctype), local(name));
            Object body = pushBlock();
            try { visitNode(cb.catch_start); } finally { popBlock(); }
            pairs.add(new Object[]{catch_decl, body});
        }
        add(tryStmt(tryb, pairs));
        Node afterTry = try_follow.remove(try_follow.size() - 1);
        visitNode(afterTry);
    }

    public void visitReturnNode(BasicBlock ret) {
        need_break = false;
        for (IRForm ins : ret.getIns()) visitIns(ins);
    }

    public void visitThrowNode(BasicBlock thr) {
        for (IRForm ins : thr.getIns()) visitIns(ins);
    }

    // -----------------------------------------------------------------
    //  Cond helpers (short-circuit)
    // -----------------------------------------------------------------

    private Object _visit_condition(com.jandroguard.decompiler.dad.basicblocks.Condition cond) {
        if (cond.isnot) {
            // Python: cond.cond1.neg().  cond1 is a Node (CondBlock-ish) or a Condition.
            if (cond.cond1 instanceof CondBlock) ((CondBlock) cond.cond1).neg();
            else if (cond.cond1 instanceof com.jandroguard.decompiler.dad.basicblocks.Condition)
                ((com.jandroguard.decompiler.dad.basicblocks.Condition) cond.cond1).neg();
        }
        Object left = parenthesis(getCond(cond.cond1));
        Object right = parenthesis(getCond(cond.cond2));
        String op = cond.isand ? "&&" : "||";
        return binaryInfix(op, left, right);
    }

    private Object getCond(Object node) {
        if (node instanceof ShortCircuitBlock) {
            return _visit_condition(((ShortCircuitBlock) node).cond);
        }
        if (node instanceof LoopBlock) {
            return getCond(((LoopBlock) node).cond);
        }
        if (node instanceof com.jandroguard.decompiler.dad.basicblocks.Condition) {
            return _visit_condition((com.jandroguard.decompiler.dad.basicblocks.Condition) node);
        }
        if (node instanceof CondBlock) {
            CondBlock cb = (CondBlock) node;
            if (cb.ins.size() != 1) {
                throw new IllegalStateException("CondBlock with !=1 instruction");
            }
            return visitExpr(cb.ins.get(cb.ins.size() - 1));
        }
        throw new IllegalStateException("getCond: unexpected " + (node == null ? "null" : node.getClass().getName()));
    }

    // -----------------------------------------------------------------
    //  IR -> AST
    // -----------------------------------------------------------------

    Object _visit_ins(IRForm op, boolean isCtor) {
        if (op instanceof ReturnInstruction) {
            ReturnInstruction ri = (ReturnInstruction) op;
            Object expr = (ri.arg == null) ? null : visitExpr(ri.var_map.get(ri.arg));
            return returnStmt(expr);
        }
        if (op instanceof ThrowExpression) {
            ThrowExpression te = (ThrowExpression) op;
            return throwStmt(visitExpr(te.var_map.get(te.ref)));
        }
        if (op instanceof NopExpression) return null;

        // Local var decl statements.
        if (op instanceof AssignExpression || op instanceof MoveExpression || op instanceof MoveResultExpression) {
            Object lhs;
            Object rhs;
            if (op instanceof AssignExpression) {
                AssignExpression ae = (AssignExpression) op;
                lhs = ae.var_map.get(ae.lhs);
                rhs = ae.rhs;
            } else {
                MoveExpression me = (MoveExpression) op;
                lhs = me.var_map.get(me.lhs);
                rhs = me.var_map.get(me.rhs);
            }
            if (lhs instanceof Variable && !((Variable) lhs).declared) {
                ((Variable) lhs).declared = true;
                Object expr = visitExpr(rhs);
                return visitDecl((Variable) lhs, expr);
            }
        }

        // Skip this()/super() at top of constructors.
        if (isCtor && op instanceof AssignExpression) {
            AssignExpression ae = (AssignExpression) op;
            Object op2 = ae.rhs;
            if (ae.lhs == null && op2 instanceof InvokeInstruction) {
                InvokeInstruction inv = (InvokeInstruction) op2;
                if ("<init>".equals(inv.name) && inv.args.isEmpty()) {
                    if (inv.var_map.get(inv.base) instanceof ThisParam) return null;
                }
            }
        }

        // MoveExpression skipped when lhs == rhs.
        if (op instanceof MoveExpression) {
            MoveExpression me = (MoveExpression) op;
            if (me.var_map.get(me.lhs) == me.var_map.get(me.rhs)) return null;
        }

        return expressionStmt(visitExpr(op));
    }

    Object writeInplaceIfPossible(Object lhs, Object rhs) {
        if (rhs instanceof BinaryExpression) {
            BinaryExpression be = (BinaryExpression) rhs;
            if (lhs == be.var_map.get(be.arg1)) {
                Object exp_rhs = be.var_map.get(be.arg2);
                // post-increment/decrement
                if (be.op != null && (be.op.equals("+") || be.op.equals("-"))
                        && exp_rhs instanceof Constant) {
                    Object iv = ((Constant) exp_rhs).getIntValue();
                    if (iv instanceof Number && ((Number) iv).intValue() == 1) {
                        return unaryPostfix(visitExpr(lhs), be.op + be.op);
                    }
                }
                return assignment(visitExpr(lhs), visitExpr(exp_rhs), be.op);
            }
        }
        return assignment(visitExpr(lhs), visitExpr(rhs));
    }

    Object visitExpr(Object op) {
        if (op instanceof ArrayLengthExpression) {
            ArrayLengthExpression e = (ArrayLengthExpression) op;
            Object expr = visitExpr(e.var_map.get(e.array));
            return fieldAccess(Arrays.asList((Object) null, "length", null), expr);
        }
        if (op instanceof ArrayLoadExpression) {
            ArrayLoadExpression e = (ArrayLoadExpression) op;
            Object array_expr = visitExpr(e.var_map.get(e.array));
            Object index_expr = visitExpr(e.var_map.get(e.idx));
            return arrayAccess(array_expr, index_expr);
        }
        if (op instanceof ArrayStoreInstruction) {
            ArrayStoreInstruction e = (ArrayStoreInstruction) op;
            Object array_expr = visitExpr(e.var_map.get(e.array));
            Object index_expr = visitExpr(e.var_map.get(e.index));
            Object rhs = visitExpr(e.var_map.get(e.rhs));
            return assignment(arrayAccess(array_expr, index_expr), rhs);
        }
        if (op instanceof AssignExpression) {
            AssignExpression e = (AssignExpression) op;
            Object lhs = e.var_map.get(e.lhs);
            Object rhs = e.rhs;
            if (lhs == null) return visitExpr(rhs);
            return writeInplaceIfPossible(lhs, rhs);
        }
        if (op instanceof BaseClass) {
            BaseClass e = (BaseClass) op;
            if (e.clsdesc == null) {
                if (!"super".equals(e.cls)) {
                    throw new IllegalStateException("BaseClass without clsdesc must be 'super'");
                }
                return local(e.cls);
            }
            return parse_descriptor(e.clsdesc);
        }
        if (op instanceof BinaryExpression) {
            BinaryExpression e = (BinaryExpression) op;
            Object lhs = e.var_map.get(e.arg1);
            Object rhs = e.var_map.get(e.arg2);
            Object expr = binaryInfix(e.op, visitExpr(lhs), visitExpr(rhs));
            if (!(op instanceof BinaryCompExpression)) expr = parenthesis(expr);
            return expr;
        }
        if (op instanceof CheckCastExpression) {
            CheckCastExpression e = (CheckCastExpression) op;
            Object lhs = e.var_map.get(e.arg);
            return parenthesis(cast(parse_descriptor(e.clsdesc), visitExpr(lhs)));
        }
        if (op instanceof ConditionalExpression) {
            ConditionalExpression e = (ConditionalExpression) op;
            Object lhs = e.var_map.get(e.arg1);
            Object rhs = e.var_map.get(e.arg2);
            return binaryInfix(e.op, visitExpr(lhs), visitExpr(rhs));
        }
        if (op instanceof ConditionalZExpression) {
            ConditionalZExpression e = (ConditionalZExpression) op;
            Object arg = e.var_map.get(e.arg);
            if (arg instanceof BinaryCompExpression) {
                ((BinaryCompExpression) arg).op = e.op;
                return visitExpr(arg);
            }
            Object expr = visitExpr(arg);
            String atype = String.valueOf(((IRForm) arg).getType());
            if ("Z".equals(atype)) {
                if (Op.EQUAL.equals(e.op)) expr = unaryPrefix("!", expr);
            } else if (atype != null && "VBSCIJFD".indexOf(atype) >= 0) {
                expr = binaryInfix(e.op, expr, literalInt(0));
            } else {
                expr = binaryInfix(e.op, expr, literalNull());
            }
            return expr;
        }
        if (op instanceof Constant) {
            Constant e = (Constant) op;
            if ("Ljava/lang/String;".equals(e.type)) return literalString(String.valueOf(e.cst));
            if ("Z".equals(e.type)) {
                Object cst = e.cst;
                boolean isZero = (cst instanceof Number && ((Number) cst).longValue() == 0L);
                return literalBool(isZero);
            }
            if (e.type != null && "ISCB".indexOf(e.type) >= 0) {
                return literalInt(toLongOrZero(e.cst2));
            }
            if ("J".equals(e.type)) return literalLong(toLongOrZero(e.cst2));
            if ("F".equals(e.type)) return literalFloat(String.valueOf(e.cst));
            if ("D".equals(e.type)) return literalDouble(String.valueOf(e.cst));
            if ("Ljava/lang/Class;".equals(e.type)) return literalClass(e.clsdesc);
            return dummy("??? Unexpected constant: " + e.type);
        }
        if (op instanceof FillArrayExpression) {
            FillArrayExpression e = (FillArrayExpression) op;
            Object array_expr = visitExpr(e.var_map.get(e.reg));
            Object rhs = visitArrData(e.value);
            return assignment(array_expr, rhs);
        }
        if (op instanceof FilledArrayExpression) {
            FilledArrayExpression e = (FilledArrayExpression) op;
            Object tn = parse_descriptor(e.type);
            List<Object> params = new ArrayList<>();
            for (Object x : e.args) params.add(visitExpr(e.var_map.get(x)));
            return arrayInitializer(params, tn);
        }
        if (op instanceof InstanceExpression) {
            InstanceExpression e = (InstanceExpression) op;
            List<Object> triple = Arrays.asList(stripL(e.clsdesc), e.name, e.ftype);
            Object expr = visitExpr(e.var_map.get(e.arg));
            return fieldAccess(triple, expr);
        }
        if (op instanceof InstanceInstruction) {
            InstanceInstruction e = (InstanceInstruction) op;
            List<Object> triple = Arrays.asList(stripL(e.clsdesc), e.name, e.atype);
            Object lhs = fieldAccess(triple, visitExpr(e.var_map.get(e.lhs)));
            Object rhs = visitExpr(e.var_map.get(e.rhs));
            return assignment(lhs, rhs);
        }
        if (op instanceof InvokeInstruction) {
            InvokeInstruction e = (InvokeInstruction) op;
            Object base = e.var_map.get(e.base);
            List<Object> params = new ArrayList<>();
            for (Object arg : e.args) params.add(visitExpr(e.var_map.get(arg)));
            if ("<init>".equals(e.name)) {
                if (base instanceof ThisParam) {
                    ThisParam tp = (ThisParam) base;
                    String tpType = tp.getType();
                    String inner = stripL(tpType);
                    String keyword = (inner != null && inner.equals(e.triple[0])) ? "this" : "super";
                    return methodInvocation(e.triple, keyword, null, params);
                } else if (base instanceof NewInstance) {
                    NewInstance ni = (NewInstance) base;
                    return Arrays.asList("ClassInstanceCreation", e.triple, params,
                            parse_descriptor(ni.type));
                }
                // fallthrough: dummy <init> call
            }
            return methodInvocation(e.triple, e.name, visitExpr(base), params);
        }
        if (op instanceof MonitorEnterExpression) {
            MonitorEnterExpression e = (MonitorEnterExpression) op;
            return dummy("monitor enter(", visitExpr(e.var_map.get(e.ref)), ")");
        }
        if (op instanceof MonitorExitExpression) {
            MonitorExitExpression e = (MonitorExitExpression) op;
            return dummy("monitor exit(", visitExpr(e.var_map.get(e.ref)), ")");
        }
        if (op instanceof MoveExpression) {
            MoveExpression e = (MoveExpression) op;
            Object lhs = e.var_map.get(e.lhs);
            Object rhs = e.var_map.get(e.rhs);
            return writeInplaceIfPossible(lhs, rhs);
        }
        if (op instanceof MoveResultExpression) {
            MoveResultExpression e = (MoveResultExpression) op;
            Object lhs = e.var_map.get(e.lhs);
            Object rhs = e.var_map.get(e.rhs);
            return assignment(visitExpr(lhs), visitExpr(rhs));
        }
        if (op instanceof NewArrayExpression) {
            NewArrayExpression e = (NewArrayExpression) op;
            Object tn = parse_descriptor(((String) e.type).substring(1));
            Object expr = visitExpr(e.var_map.get(e.size));
            return arrayCreation(tn, Collections.singletonList(expr), 1);
        }
        if (op instanceof NewInstance) {
            NewInstance e = (NewInstance) op;
            return dummy("new ", parse_descriptor(e.type));
        }
        if (op instanceof Param) {
            Param e = (Param) op;
            if (e instanceof ThisParam) return local("this");
            return local("p" + e.v);
        }
        if (op instanceof StaticExpression) {
            StaticExpression e = (StaticExpression) op;
            List<Object> triple = Arrays.asList(stripL(e.clsdesc), e.name, e.ftype);
            return fieldAccess(triple, parse_descriptor(e.clsdesc));
        }
        if (op instanceof StaticInstruction) {
            StaticInstruction e = (StaticInstruction) op;
            List<Object> triple = Arrays.asList(stripL(e.clsdesc), e.name, e.ftype);
            Object lhs = fieldAccess(triple, parse_descriptor(e.clsdesc));
            Object rhs = visitExpr(e.var_map.get(e.rhs));
            return assignment(lhs, rhs);
        }
        if (op instanceof SwitchExpression) {
            SwitchExpression e = (SwitchExpression) op;
            return visitExpr(e.var_map.get(e.src));
        }
        if (op instanceof UnaryExpression) {
            UnaryExpression e = (UnaryExpression) op;
            Object lhs = e.var_map.get(e.arg);
            Object expr;
            if (op instanceof CastExpression) {
                CastExpression ce = (CastExpression) op;
                expr = cast(parse_descriptor(ce.clsdesc), visitExpr(lhs));
            } else {
                expr = unaryPrefix(e.op, visitExpr(lhs));
            }
            return parenthesis(expr);
        }
        if (op instanceof Variable) {
            Variable e = (Variable) op;
            return local("v" + e.name);
        }
        return dummy("??? Unexpected op: " + (op == null ? "null" : op.getClass().getSimpleName()));
    }

    /**
     * 1:1 port of {@code visit_arr_data(value)}.  {@code value} is
     * upstream's fill-array-data payload object exposing
     * {@code element_width}, {@code size}, {@code get_data()}.
     */
    public Object visitArrData(Object value) {
        // Reflectively pull the three accessors – Python relies on duck
        // typing.  In production the payload comes from JandroGuard's
        // FillArrayDataPayload (B12 wiring); for now keep the access
        // open and produce an empty initializer when the shape doesn't
        // match.
        try {
            int elem_size = (Integer) value.getClass().getField("element_width").get(value);
            int size = (Integer) value.getClass().getField("size").get(value);
            byte[] data = (byte[]) value.getClass().getMethod("getData").invoke(value);
            List<Object> tab = new ArrayList<>();
            if (elem_size == 4) {
                for (int i = 0; i < size * 4; i += 4) {
                    int v = ByteBuffer.wrap(data, i, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                    tab.add(literalInt(v));
                }
            } else {
                for (int i = 0; i < size; i++) tab.add(literalInt(data[i] & 0xFF));
            }
            return arrayInitializer(tab, null);
        } catch (ReflectiveOperationException e) {
            return arrayInitializer(Collections.emptyList(), null);
        }
    }

    public Object visitDecl(Variable var, Object init_expr) {
        Object t = parse_descriptor(var.getType());
        Object v = local("v" + var.name);
        return localDeclStmt(init_expr, var_decl(t, v));
    }

    // -----------------------------------------------------------------
    //  AST node constructors – mirror Python's static helpers verbatim.
    // -----------------------------------------------------------------

    static Object literalNull()        { return literal("null", Arrays.asList(".null", 0)); }
    static Object literalDouble(Object f) { return literal(String.valueOf(f), Arrays.asList(".double", 0)); }
    static Object literalFloat(Object f)  { return literal(f + "f", Arrays.asList(".float", 0)); }
    static Object literalLong(Object b)   { return literal(b + "L", Arrays.asList(".long", 0)); }
    static Object literalInt(Object b)    { return literal(String.valueOf(b), Arrays.asList(".int", 0)); }
    static Object literalBool(Object b) {
        return literal(String.valueOf(b).toLowerCase(java.util.Locale.ROOT), Arrays.asList(".boolean", 0));
    }
    static Object literalClass(String desc) {
        return literal(parse_descriptor(desc), Arrays.asList("java/lang/Class", 0));
    }
    static Object literalString(String s) {
        return literal(s, Arrays.asList("java/lang/String", 0));
    }

    /** 1:1 port of {@code parse_descriptor}. */
    public static Object parse_descriptor(String desc) {
        if (desc == null) return dummy("None");
        int dim = 0;
        while (!desc.isEmpty() && desc.charAt(0) == '[') {
            desc = desc.substring(1);
            dim++;
        }
        Map<String, String> td = Util.TYPE_DESCRIPTOR;
        if (td.containsKey(desc)) {
            return typen("." + td.get(desc), dim);
        }
        if (!desc.isEmpty() && desc.charAt(0) == 'L' && desc.endsWith(";")) {
            return typen(desc.substring(1, desc.length() - 1), dim);
        }
        return dummy(desc);
    }

    @SuppressWarnings("unchecked")
    static void _append(List<Object> sb, Object stmt) {
        if (!"BlockStatement".equals(sb.get(0))) {
            throw new IllegalStateException("_append target is not BlockStatement");
        }
        if (stmt != null) {
            ((List<Object>) sb.get(2)).add(stmt);
        }
    }

    static List<Object> statementBlock() {
        List<Object> sb = new ArrayList<>();
        sb.add("BlockStatement");
        sb.add(null);
        sb.add(new ArrayList<>());
        return sb;
    }

    static Object switchStmt(Object cond_expr, Object ksv_pairs)         { return Arrays.asList("SwitchStatement", null, cond_expr, ksv_pairs); }
    static Object ifStmt(Object cond_expr, Object scopes)                { return Arrays.asList("IfStatement", null, cond_expr, scopes); }
    static Object tryStmt(Object tryb, Object pairs)                     { return Arrays.asList("TryStatement", null, tryb, pairs); }
    static Object loopStmt(boolean isdo, Object cond_expr, Object body)  {
        return Arrays.asList(isdo ? "DoStatement" : "WhileStatement", null, cond_expr, body);
    }
    static Object jumpStmt(String keyword)                               { return Arrays.asList("JumpStatement", keyword, null); }
    static Object throwStmt(Object expr)                                 { return Arrays.asList("ThrowStatement", expr); }
    static Object returnStmt(Object expr)                                { return Arrays.asList("ReturnStatement", expr); }
    static Object localDeclStmt(Object expr, Object decl)                { return Arrays.asList("LocalDeclarationStatement", expr, decl); }
    static Object expressionStmt(Object expr)                            { return Arrays.asList("ExpressionStatement", expr); }
    static Object dummy(Object... args)                                  { return Arrays.asList("Dummy", Arrays.asList(args)); }
    static Object var_decl(Object typen, Object var)                     { return Arrays.asList(typen, var); }
    static Object unaryPostfix(Object left, String op)                   { return Arrays.asList("Unary", Collections.singletonList(left), op, true); }
    static Object unaryPrefix(String op, Object left)                    { return Arrays.asList("Unary", Collections.singletonList(left), op, false); }
    static Object typen(String baset, int dim)                           { return Arrays.asList("TypeName", Arrays.asList(baset, dim)); }
    static Object parenthesis(Object expr)                               { return Arrays.asList("Parenthesis", Collections.singletonList(expr)); }
    static Object methodInvocation(Object triple, String name, Object base, List<Object> params) {
        if (base == null) return Arrays.asList("MethodInvocation", params, triple, name, false);
        List<Object> all = new ArrayList<>(); all.add(base); all.addAll(params);
        return Arrays.asList("MethodInvocation", all, triple, name, true);
    }
    static Object local(Object name)                                     { return Arrays.asList("Local", name); }
    static Object literal(Object result, Object tt)                      { return Arrays.asList("Literal", result, tt); }
    static Object fieldAccess(Object triple, Object left)                { return Arrays.asList("FieldAccess", Collections.singletonList(left), triple); }
    static Object cast(Object tn, Object arg)                            { return Arrays.asList("Cast", Arrays.asList(tn, arg)); }
    static Object binaryInfix(String op, Object left, Object right)      { return Arrays.asList("BinaryInfix", Arrays.asList(left, right), op); }
    static Object assignment(Object lhs, Object rhs)                     { return assignment(lhs, rhs, ""); }
    static Object assignment(Object lhs, Object rhs, String op)          { return Arrays.asList("Assignment", Arrays.asList(lhs, rhs), op); }
    static Object arrayInitializer(List<Object> params, Object tn)       { return Arrays.asList("ArrayInitializer", params, tn); }
    static Object arrayCreation(Object tn, List<Object> params, int dim) {
        List<Object> children = new ArrayList<>(); children.add(tn); children.addAll(params);
        return Arrays.asList("ArrayCreation", children, dim);
    }
    static Object arrayAccess(Object arr, Object ind)                    { return Arrays.asList("ArrayAccess", Arrays.asList(arr, ind)); }

    // -----------------------------------------------------------------
    //  small helpers
    // -----------------------------------------------------------------

    private static Node top(List<Node> stack) {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    /** Strip the leading {@code L} and trailing {@code ;} from a descriptor. */
    private static String stripL(String desc) {
        if (desc == null) return null;
        if (desc.startsWith("L") && desc.endsWith(";")) {
            return desc.substring(1, desc.length() - 1);
        }
        return desc;
    }

    private static long toLongOrZero(Object o) {
        if (o instanceof Number) return ((Number) o).longValue();
        if (o instanceof String) {
            try { return Long.parseLong((String) o); } catch (NumberFormatException ignored) { return 0L; }
        }
        return 0L;
    }
}
