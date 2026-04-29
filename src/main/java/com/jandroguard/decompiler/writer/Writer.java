package com.jandroguard.decompiler.writer;

import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.node.Node;
import com.jandroguard.decompiler.block.*;
import com.jandroguard.decompiler.instruction.*;
import com.jandroguard.decompiler.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Visitor that converts a decompiled method graph to Java source code.
 * Walks the control flow graph and generates source text with proper formatting.
 */
public class Writer {
    private static final Logger logger = LoggerFactory.getLogger(Writer.class);

    private Graph graph;
    private Object method;
    private Set<Node> visitedNodes;
    private int ind;
    private List<String> buffer;
    private List<Object[]> buffer2;

    private List<Node> loopFollow;
    private List<Node> ifFollow;
    private List<Node> switchFollow;
    private List<Node> latchNode;
    private List<Node> tryFollow;

    private Node nextCase;
    private boolean skip;
    private boolean needBreak;
    private boolean constructor;

    private List<String> access;
    private String clsName;
    private String methodName;
    private String returnType;
    private List<Integer> localParams;
    private List<String> paramsType;
    private Map<String, Variable> declaredVars;

    /**
     * Create a Writer for a decompiled method.
     */
    public Writer(Graph graph, List<String> access, String clsName, String methodName,
                  String returnType, List<Integer> localParams, List<String> paramsType) {
        this.graph = graph;
        this.method = null;
        this.access = access != null ? access : new ArrayList<>();
        this.clsName = clsName;
        this.methodName = methodName;
        this.returnType = returnType;
        this.localParams = localParams != null ? localParams : new ArrayList<>();
        this.paramsType = paramsType != null ? paramsType : new ArrayList<>();

        this.visitedNodes = new HashSet<>();
        this.ind = 4;
        this.buffer = new ArrayList<>();
        this.buffer2 = new ArrayList<>();

        this.loopFollow = new ArrayList<>();
        loopFollow.add(null);
        this.ifFollow = new ArrayList<>();
        ifFollow.add(null);
        this.switchFollow = new ArrayList<>();
        switchFollow.add(null);
        this.latchNode = new ArrayList<>();
        latchNode.add(null);
        this.tryFollow = new ArrayList<>();
        tryFollow.add(null);

        this.nextCase = null;
        this.skip = true;
        this.needBreak = true;
        this.constructor = "void".equals(returnType) && methodName.equals(clsName);

        this.declaredVars = new HashMap<>();
    }

    // ============================================================
    // Utility Methods
    // ============================================================

    @Override
    public String toString() {
        return String.join("", buffer);
    }

    public List<Object[]> strExt() {
        return buffer2;
    }

    public void incInd(int i) {
        ind += 4 * i;
    }

    public void decInd(int i) {
        ind -= 4 * i;
    }

    private String space() {
        if (skip) {
            skip = false;
            return "";
        }
        return " ".repeat(ind);
    }

    private void writeInd() {
        write(space());
    }

    public void write(String s) {
        buffer.add(s);
    }

    public void write(String s, Object data) {
        buffer.add(s);
        if (data != null) {
            buffer2.add(new Object[]{s, data});
        }
    }

    public void writeExt(Object[] t) {
        if (t != null && t.length >= 2) {
            write((String) t[0], t[1]);
        }
    }

    public void endIns() {
        write(";\n");
    }

    public void writeIndVisitEnd(IRForm lhs, String s, IRForm rhs) {
        writeInd();
        if (lhs != null) {
            lhs.visit(this);
        }
        write(s);
        if (rhs != null) {
            rhs.visit(this);
        }
        endIns();
    }

    /**
     * Check if assignment can be written as inplace operation (++, --, +=, etc.)
     */
    public boolean writeInplaceIfPossible(IRForm lhs, IRForm rhs) {
        if (rhs instanceof BinaryExpression) {
            BinaryExpression binOp = (BinaryExpression) rhs;
            String op = binOp.getOp();

            // Check if lhs == rhs.arg1 (or lhs == rhs.varMap.get(rhs.arg1) in Python terms)
            IRForm arg1 = binOp.getArg1();

            if (lhs != null && lhs.equals(arg1)) {
                IRForm arg2 = binOp.getArg2();

                // Check for ++ (arg2 == 1) or -- (arg2 == -1)
                if (arg2 instanceof Constant) {
                    Object val = ((Constant) arg2).getValue();
                    if (val instanceof Integer) {
                        int intVal = (Integer) val;
                        if ("+".equals(op) && intVal == 1) {
                            writeInd();
                            lhs.visit(this);
                            write("++");
                            endIns();
                            return true;
                        }
                        if ("-".equals(op) && intVal == 1) {
                            writeInd();
                            lhs.visit(this);
                            write("--");
                            endIns();
                            return true;
                        }
                    }
                }

                // Compound assignment (+=, -=, etc.)
                String compoundOps[] = {"+", "-", "*", "/", "%", "&", "|", "^", "<<", ">>", ">>>"};
                for (String compOp : compoundOps) {
                    if (compOp.equals(op)) {
                        writeInd();
                        lhs.visit(this);
                        write(" " + compOp + "= ");
                        arg2.visit(this);
                        endIns();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public void visitIns(IRForm ins) {
        if (ins != null) {
            ins.visit(this);
        }
    }

    /**
     * Escape string for Java source code.
     */
    public static String string(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '\"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 32 || c >= 127) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append("\"");
        return sb.toString();
    }

    // ============================================================
    // Method Writing
    // ============================================================

    public void writeMethod() {
        // Write access modifiers
        for (String acc : access) {
            write(acc);
            write(" ");
        }

        // Write return type (or nothing for constructor)
        if (!constructor) {
            write(returnType);
            write(" ");
        }

        // Write method name
        write(methodName);
        write("(");

        // Write parameters
        List<String> paramStrs = new ArrayList<>();
        for (int i = 0; i < paramsType.size(); i++) {
            String pType = paramsType.get(i);
            paramStrs.add(pType + " p" + i);
        }
        write(String.join(", ", paramStrs));
        write(") {\n");

        incInd(1);
        skip = true;

        // Visit the graph entry node if present
        if (graph != null) {
            Node entry = graph.getEntry();
            if (entry != null) {
                visitNode(entry);
            }
        }

        decInd(1);
        writeInd();
        write("}\n");
    }

    // ============================================================
    // Node Visitor Methods
    // ============================================================

    /**
     * Visit a node in the control flow graph.
     */
    public void visitNode(Node node) {
        if (node == null) {
            return;
        }

        // Check if we should skip this node
        if (node.equals(loopFollow.get(loopFollow.size() - 1)) ||
            node.equals(ifFollow.get(ifFollow.size() - 1)) ||
            node.equals(switchFollow.get(switchFollow.size() - 1)) ||
            node.equals(latchNode.get(latchNode.size() - 1)) ||
            node.equals(tryFollow.get(tryFollow.size() - 1))) {
            return;
        }

        if (visitedNodes.contains(node)) {
            if (!(node instanceof ReturnBlock)) {
                return;
            }
        }

        visitedNodes.add(node);

        // Declare variables needed at this node
        declareVariables(node);

        // Visit the node's block
        node.visit(this);
    }

    /**
     * Declare variables that are live at this node.
     */
    private void declareVariables(Node node) {
        Set<Variable> vars = node.getLiveVariables();
        if (vars != null) {
            for (Variable var : vars) {
                if (!declaredVars.containsKey(var.getName())) {
                    visitDecl(var);
                    declaredVars.put(var.getName(), var);
                }
            }
        }
    }

    public void visitLoopNode(LoopBlock loop) {
        if (loop == null) {
            return;
        }

        Node follow = loop.getFollowNode();
        loopFollow.set(loopFollow.size() - 1, follow);

        if (loop.isPretest()) {
            // while (condition) { ... }
            writeInd();
            write("while (");
            Node condNode = loop.getCondNode();
            if (condNode != null) {
                condNode.visit(this);
            }
            write(") {\n");
        } else if (loop.isPosttest()) {
            // do { ... } while (condition);
            writeInd();
            write("do {\n");
        } else {
            // Endless loop
            writeInd();
            write("while (true) {\n");
        }

        incInd(1);
        skip = true;

        // Visit loop body
        Node body = loop.getBody();
        if (body != null) {
            visitNode(body);
        }

        decInd(1);

        if (loop.isPosttest()) {
            writeInd();
            write("} while (");
            Node condNode = loop.getCondNode();
            if (condNode != null) {
                condNode.visit(this);
            }
            write(");\n");
        } else {
            writeInd();
            write("}\n");
        }

        loopFollow.set(loopFollow.size() - 1, null);
    }

    public void visitCondNode(CondBlock cond) {
        if (cond == null) {
            return;
        }

        Node follow = cond.getFollowNode();
        ifFollow.set(ifFollow.size() - 1, follow);

        writeInd();
        write("if (");

        Node condNode = cond.getCondition();
        if (condNode != null) {
            condNode.visit(this);
        }

        write(") {\n");
        incInd(1);
        skip = true;

        Node thenBranch = cond.getThenBranch();
        if (thenBranch != null) {
            visitNode(thenBranch);
        }

        decInd(1);

        Node elseBranch = cond.getElseBranch();
        if (elseBranch != null) {
            writeInd();
            write("} else {\n");
            incInd(1);
            skip = true;
            visitNode(elseBranch);
            decInd(1);
        }

        writeInd();
        write("}\n");

        ifFollow.set(ifFollow.size() - 1, null);
    }

    public void visitShortCircuitCondition(boolean nnot, boolean aand, CondBlock cond1, CondBlock cond2) {
        if (nnot) write("!");
        write("(");
        if (cond1 != null) cond1.visit(this);
        write(") ");
        write(aand ? "&&" : "||");
        write(" (");
        if (cond2 != null) cond2.visit(this);
        write(")");
    }

    public void visitSwitchNode(SwitchBlock switchBlock) {
        if (switchBlock == null) {
            return;
        }

        Node follow = switchBlock.getFollowNode();
        switchFollow.set(switchFollow.size() - 1, follow);

        writeInd();
        write("switch (");
        IRForm switchVar = switchBlock.getSwitchVar();
        if (switchVar != null) {
            switchVar.visit(this);
        }
        write(") {\n");

        incInd(1);

        List<Node> cases = switchBlock.getCases();
        if (cases != null) {
            for (Node caseNode : cases) {
                writeInd();
                write("case ");
                // TODO: Write case value
                write(":\n");
                incInd(1);
                skip = true;
                visitNode(caseNode);
                decInd(1);
            }
        }

        writeInd();
        write("default:\n");
        incInd(1);
        skip = true;
        Node defaultNode = switchBlock.getDefaultCase();
        if (defaultNode != null) {
            visitNode(defaultNode);
        }
        decInd(1);

        decInd(1);
        writeInd();
        write("}\n");

        switchFollow.set(switchFollow.size() - 1, null);
    }

    public void visitStatementNode(Node stmt) {
        if (stmt == null) {
            return;
        }

        List<IRForm> instructions = stmt.getInstructions();
        if (instructions != null) {
            for (IRForm ins : instructions) {
                visitIns(ins);
            }
        }

        // Follow single successor
        List<Node> successors = stmt.getSuccessors();
        if (successors != null && successors.size() == 1) {
            Node next = successors.get(0);
            if (next != null) {
                visitNode(next);
            }
        }
    }

    public void visitTryNode(TryBlock tryBlock) {
        if (tryBlock == null) {
            return;
        }

        writeInd();
        write("try {\n");
        incInd(1);
        skip = true;

        Node tryBody = tryBlock.getBody();
        if (tryBody != null) {
            visitNode(tryBody);
        }

        decInd(1);

        List<CatchBlock> catches = tryBlock.getCatches();
        if (catches != null) {
            for (CatchBlock catchBlock : catches) {
                visitCatchNode(catchBlock);
            }
        }

        Node finallyNode = tryBlock.getFinallyBlock();
        if (finallyNode != null) {
            writeInd();
            write("} finally {\n");
            incInd(1);
            skip = true;
            visitNode(finallyNode);
            decInd(1);
        }

        writeInd();
        write("}\n");
    }

    public void visitCatchNode(CatchBlock catchBlock) {
        if (catchBlock == null) {
            return;
        }

        writeInd();
        write("} catch (");
        String exceptionType = catchBlock.getExceptionType();
        write(exceptionType != null ? exceptionType : "Exception");
        write(" e) {\n");
        incInd(1);
        skip = true;

        Node catchBody = catchBlock.getBody();
        if (catchBody != null) {
            visitNode(catchBody);
        }

        decInd(1);
    }

    public void visitReturnNode(Node ret) {
        if (ret == null) {
            return;
        }

        List<IRForm> instructions = ret.getInstructions();
        if (instructions != null) {
            for (IRForm ins : instructions) {
                visitIns(ins);
            }
        }
    }

    public void visitThrowNode(Node throwNode) {
        if (throwNode == null) {
            return;
        }

        List<IRForm> instructions = throwNode.getInstructions();
        if (instructions != null) {
            for (IRForm ins : instructions) {
                visitIns(ins);
            }
        }
    }

    // ============================================================
    // Expression Visitor Methods
    // ============================================================

    public void visitDecl(Variable var) {
        if (var == null) {
            return;
        }
        writeInd();
        write(var.getType());
        write(" ");
        write(var.getName());
        write(";\n");
    }

    public void visitConstant(Object cst) {
        if (cst == null) {
            write("null");
        } else if (cst instanceof String) {
            write(string((String) cst));
        } else if (cst instanceof Integer) {
            write(cst.toString());
        } else if (cst instanceof Long) {
            write(cst.toString() + "L");
        } else if (cst instanceof Float) {
            write(cst.toString() + "f");
        } else if (cst instanceof Double) {
            write(cst.toString());
        } else if (cst instanceof Boolean) {
            write((Boolean) cst ? "true" : "false");
        } else {
            write(cst.toString());
        }
    }

    public void visitBaseClass(String cls) {
        if (cls != null) {
            write(cls);
        }
    }

    public void visitVariable(Variable var) {
        if (var != null) {
            write(var.getType());
            write(" ");
            write(var.getName());
        }
    }

    public void visitParam(int paramIndex, String data) {
        write("p" + paramIndex);
    }

    public void visitThis() {
        write("this");
    }

    public void visitSuper() {
        write("super");
    }

    public void visitAssign(IRForm lhs, IRForm rhs) {
        if (lhs == null || rhs == null) {
            return;
        }

        // Try inplace operations first
        if (writeInplaceIfPossible(lhs, rhs)) {
            return;
        }

        writeInd();
        lhs.visit(this);
        write(" = ");
        rhs.visit(this);
        endIns();
    }

    public void visitMoveResult(IRForm lhs, IRForm rhs) {
        if (lhs == null || rhs == null) {
            return;
        }
        writeInd();
        lhs.visit(this);
        write(" = ");
        rhs.visit(this);
        endIns();
    }

    public void visitMove(IRForm lhs, IRForm rhs) {
        if (lhs == null || rhs == null) {
            return;
        }
        if (lhs.equals(rhs)) {
            return;
        }
        writeInd();
        lhs.visit(this);
        write(" = ");
        rhs.visit(this);
        endIns();
    }

    public void visitAstore(IRForm array, IRForm index, IRForm rhs, Object data) {
        if (array == null || index == null || rhs == null) {
            return;
        }
        writeInd();
        array.visit(this);
        write("[");
        index.visit(this);
        write("] = ");
        rhs.visit(this);
        endIns();
    }

    public void visitPutStatic(String cls, String name, IRForm rhs) {
        if (cls == null || name == null || rhs == null) {
            return;
        }
        writeInd();
        write(cls);
        write(".");
        write(name);
        write(" = ");
        rhs.visit(this);
        endIns();
    }

    public void visitPutInstance(IRForm lhs, String name, IRForm rhs, Object data) {
        if (lhs == null || name == null || rhs == null) {
            return;
        }
        writeInd();
        lhs.visit(this);
        write(".");
        write(name);
        write(" = ");
        rhs.visit(this);
        endIns();
    }

    public void visitNew(String atype, Object data) {
        if (atype == null) {
            return;
        }
        write("new ");
        write(atype);
        write("()");
    }

    public void visitInvoke(String name, IRForm base, List<String> ptype, String rtype, List<IRForm> args, Object invokeInstr) {
        writeInd();
        if (base != null) {
            base.visit(this);
            write(".");
        }
        write(name);
        write("(");
        if (args != null) {
            for (int i = 0; i < args.size(); i++) {
                if (i > 0) write(", ");
                args.get(i).visit(this);
            }
        }
        write(")");
        endIns();
    }

    public void visitReturnVoid() {
        writeInd();
        write("return");
        endIns();
    }

    public void visitReturn(IRForm arg) {
        if (arg == null) {
            visitReturnVoid();
            return;
        }
        writeInd();
        write("return ");
        arg.visit(this);
        endIns();
    }

    public void visitNop() {
        // No operation
    }

    public void visitSwitch(IRForm arg) {
        if (arg != null) {
            arg.visit(this);
        }
    }

    public void visitCheckCast(IRForm arg, String atype) {
        if (arg == null || atype == null) {
            return;
        }
        write("((");
        write(atype);
        write(") ");
        arg.visit(this);
        write(")");
    }

    public void visitAload(IRForm array, IRForm index) {
        if (array == null || index == null) {
            return;
        }
        array.visit(this);
        write("[");
        index.visit(this);
        write("]");
    }

    public void visitAlength(IRForm array) {
        if (array == null) {
            return;
        }
        array.visit(this);
        write(".length");
    }

    public void visitNewArray(String atype, IRForm size) {
        if (atype == null || size == null) {
            return;
        }
        write("new ");
        write(atype);
        write("[");
        size.visit(this);
        write("]");
    }

    public void visitFilledNewArray(String atype, int size, List<IRForm> args) {
        if (atype == null) {
            return;
        }
        write("new ");
        write(atype);
        write("[] {");
        if (args != null) {
            for (int i = 0; i < args.size(); i++) {
                if (i > 0) write(", ");
                args.get(i).visit(this);
            }
        }
        write("}");
    }

    public void visitFillArray(IRForm array, Object value) {
        if (array == null) {
            return;
        }
        writeInd();
        array.visit(this);
        write(" = ");
        if (value != null) {
            write(value.toString());
        }
        endIns();
    }

    public void visitMoveException(Variable var, Object data) {
        if (var != null) {
            writeInd();
            write(var.getType());
            write(" ");
            write(var.getName());
            endIns();
        }
    }

    public void visitMonitorEnter(IRForm ref) {
        if (ref == null) {
            return;
        }
        writeInd();
        write("synchronized (");
        ref.visit(this);
        write(") {\n");
        incInd(1);
        skip = true;
    }

    public void visitMonitorExit(IRForm ref) {
        decInd(1);
        writeInd();
        write("}\n");
    }

    public void visitThrow(IRForm ref) {
        if (ref == null) {
            return;
        }
        writeInd();
        write("throw ");
        ref.visit(this);
        endIns();
    }

    public void visitBinaryExpression(String op, IRForm arg1, IRForm arg2) {
        if (arg1 == null || arg2 == null || op == null) {
            return;
        }
        write("(");
        arg1.visit(this);
        write(" ");
        write(op);
        write(" ");
        arg2.visit(this);
        write(")");
    }

    public void visitUnaryExpression(String op, IRForm arg) {
        if (op == null || arg == null) {
            return;
        }
        write("(");
        write(op);
        write(" ");
        arg.visit(this);
        write(")");
    }

    public void visitCast(String op, IRForm arg) {
        if (op == null || arg == null) {
            return;
        }
        write("((");
        write(op);
        write(") ");
        arg.visit(this);
        write(")");
    }

    public void visitCondExpression(String op, IRForm arg1, IRForm arg2) {
        if (arg1 == null || arg2 == null || op == null) {
            return;
        }
        arg1.visit(this);
        write(" ");
        write(op);
        write(" ");
        arg2.visit(this);
    }

    public void visitCondzExpression(String op, IRForm arg) {
        if (op == null || arg == null) {
            return;
        }
        arg.visit(this);
        write(" ");
        write(op);
        write(" 0");
    }

    public void visitGetInstance(IRForm arg, String name, Object data) {
        if (arg == null || name == null) {
            return;
        }
        arg.visit(this);
        write(".");
        write(name);
    }

    public void visitGetStatic(String cls, String name) {
        if (cls == null || name == null) {
            return;
        }
        write(cls);
        write(".");
        write(name);
    }
}
