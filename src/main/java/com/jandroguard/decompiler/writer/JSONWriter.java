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
 * Visitor that converts a decompiled method graph to an AST represented as nested Lists/Maps.
 * Produces JSON-like output suitable for serialization or further processing.
 * Converted from androguard.decompiler.dast.JSONWriter.
 */
public class JSONWriter {
    private static final Logger logger = LoggerFactory.getLogger(JSONWriter.class);

    private static final Map<String, String> TYPE_DESCRIPTOR = Map.ofEntries(
        Map.entry("V", "void"),
        Map.entry("Z", "boolean"),
        Map.entry("B", "byte"),
        Map.entry("S", "short"),
        Map.entry("C", "char"),
        Map.entry("I", "int"),
        Map.entry("J", "long"),
        Map.entry("F", "float"),
        Map.entry("D", "double")
    );

    private Graph graph;
    private Set<Node> visitedNodes;
    private List<Node> loopFollow;
    private List<Node> ifFollow;
    private List<Node> switchFollow;
    private List<Node> latchNode;
    private List<Node> tryFollow;

    private Node nextCase;
    private boolean needBreak;
    private boolean constructor;

    private List<String> access;
    private String clsName;
    private String methodName;
    private String returnType;
    private List<Integer> localParams;
    private List<String> paramsType;

    private Deque<List<Object>> context;

    /**
     * Create a JSONWriter for a decompiled method.
     */
    public JSONWriter(Graph graph, List<String> access, String clsName, String methodName,
                      String returnType, List<Integer> localParams, List<String> paramsType) {
        this.graph = graph;
        this.access = access != null ? access : new ArrayList<>();
        this.clsName = clsName;
        this.methodName = methodName;
        this.returnType = returnType;
        this.localParams = localParams != null ? localParams : new ArrayList<>();
        this.paramsType = paramsType != null ? paramsType : new ArrayList<>();

        this.visitedNodes = new HashSet<>();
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
        this.needBreak = true;
        this.constructor = "void".equals(returnType) && methodName.equals(clsName);
        this.context = new LinkedList<>();
    }

    // ============================================================
    // Static AST Builder Methods
    // ============================================================

    public static List<Object> statementBlock() {
        List<Object> block = new ArrayList<>();
        block.add("BlockStatement");
        block.add(null);
        block.add(new ArrayList<>());
        return block;
    }

    public static List<Object> switchStmt(Object cond, List<Object> pairs) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("SwitchStatement");
        stmt.add(null);
        stmt.add(cond);
        stmt.add(pairs);
        return stmt;
    }

    public static List<Object> ifStmt(Object cond, List<Object> scopes) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("IfStatement");
        stmt.add(null);
        stmt.add(cond);
        stmt.add(scopes);
        return stmt;
    }

    public static List<Object> tryStmt(List<Object> tryb, List<Object> pairs) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("TryStatement");
        stmt.add(null);
        stmt.add(tryb);
        stmt.add(pairs);
        return stmt;
    }

    public static List<Object> loopStmt(boolean isDo, Object cond, List<Object> body) {
        List<Object> stmt = new ArrayList<>();
        stmt.add(isDo ? "DoStatement" : "WhileStatement");
        stmt.add(null);
        stmt.add(cond);
        stmt.add(body);
        return stmt;
    }

    public static List<Object> jumpStmt(String keyword) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("JumpStatement");
        stmt.add(keyword);
        stmt.add(null);
        return stmt;
    }

    public static List<Object> throwStmt(Object expr) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("ThrowStatement");
        stmt.add(expr);
        return stmt;
    }

    public static List<Object> returnStmt(Object expr) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("ReturnStatement");
        stmt.add(expr);
        return stmt;
    }

    public static List<Object> localDeclStmt(Object expr, Object decl) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("LocalDeclarationStatement");
        stmt.add(expr);
        stmt.add(decl);
        return stmt;
    }

    public static List<Object> expressionStmt(Object expr) {
        List<Object> stmt = new ArrayList<>();
        stmt.add("ExpressionStatement");
        stmt.add(expr);
        return stmt;
    }

    public static List<Object> dummy(Object... args) {
        List<Object> node = new ArrayList<>();
        node.add("Dummy");
        for (Object arg : args) {
            node.add(arg);
        }
        return node;
    }

    public static List<Object> varDecl(String type, String var) {
        List<Object> decl = new ArrayList<>();
        decl.add(type);
        decl.add(var);
        return decl;
    }

    public static List<Object> unaryPostfix(Object left, String op) {
        List<Object> expr = new ArrayList<>();
        expr.add("Unary");
        List<Object> argList = new ArrayList<>();
        argList.add(left);
        expr.add(argList);
        expr.add(op);
        expr.add(true);
        return expr;
    }

    public static List<Object> unaryPrefix(String op, Object left) {
        List<Object> expr = new ArrayList<>();
        expr.add("Unary");
        List<Object> argList = new ArrayList<>();
        argList.add(left);
        expr.add(argList);
        expr.add(op);
        expr.add(false);
        return expr;
    }

    public static List<Object> typen(String baseT, int dim) {
        List<Object> type = new ArrayList<>();
        type.add("TypeName");
        List<Object> parts = new ArrayList<>();
        parts.add(baseT);
        parts.add(dim);
        type.add(parts);
        return type;
    }

    public static List<Object> parenthesis(Object expr) {
        List<Object> paren = new ArrayList<>();
        paren.add("Parenthesis");
        List<Object> exprList = new ArrayList<>();
        exprList.add(expr);
        paren.add(exprList);
        return paren;
    }

    public static List<Object> methodInvocation(Object triple, String name, Object base, List<Object> params) {
        List<Object> invocation = new ArrayList<>();
        invocation.add("MethodInvocation");
        invocation.add(triple);
        invocation.add(name);
        invocation.add(base);
        invocation.add(params);
        return invocation;
    }

    public static List<Object> local(String name) {
        List<Object> local = new ArrayList<>();
        local.add("Local");
        local.add(name);
        return local;
    }

    public static List<Object> literal(Object result, String tt) {
        List<Object> lit = new ArrayList<>();
        lit.add("Literal");
        lit.add(result);
        lit.add(tt);
        return lit;
    }

    public static List<Object> fieldAccess(Object triple, Object left) {
        List<Object> access = new ArrayList<>();
        access.add("FieldAccess");
        List<Object> leftList = new ArrayList<>();
        leftList.add(left);
        access.add(leftList);
        access.add(triple);
        return access;
    }

    public static List<Object> cast(Object tn, Object arg) {
        List<Object> castExpr = new ArrayList<>();
        castExpr.add("Cast");
        List<Object> argList = new ArrayList<>();
        argList.add(tn);
        argList.add(arg);
        castExpr.add(argList);
        return castExpr;
    }

    public static List<Object> binaryInfix(String op, Object left, Object right) {
        List<Object> binary = new ArrayList<>();
        binary.add("BinaryInfix");
        List<Object> argList = new ArrayList<>();
        argList.add(left);
        argList.add(right);
        binary.add(argList);
        binary.add(op);
        return binary;
    }

    public static List<Object> assignment(Object lhs, Object rhs, String op) {
        List<Object> assign = new ArrayList<>();
        assign.add("Assignment");
        List<Object> argList = new ArrayList<>();
        argList.add(lhs);
        argList.add(rhs);
        assign.add(argList);
        assign.add(op);
        return assign;
    }

    public static List<Object> arrayInitializer(List<Object> params, String tn) {
        List<Object> init = new ArrayList<>();
        init.add("ArrayInitializer");
        init.add(params);
        init.add(tn);
        return init;
    }

    public static List<Object> arrayCreation(Object tn, List<Object> params, List<Object> dim) {
        List<Object> creation = new ArrayList<>();
        creation.add("ArrayCreation");
        creation.add(tn);
        creation.add(params);
        creation.add(dim);
        return creation;
    }

    public static List<Object> arrayAccess(Object arr, Object ind) {
        List<Object> access = new ArrayList<>();
        access.add("ArrayAccess");
        List<Object> argList = new ArrayList<>();
        argList.add(arr);
        argList.add(ind);
        access.add(argList);
        return access;
    }

    // ============================================================
    // Literal Helper Methods
    // ============================================================

    public static List<Object> literalNull() {
        return literal(null, "null");
    }

    public static List<Object> literalDouble(double d) {
        return literal(d, "double");
    }

    public static List<Object> literalFloat(float f) {
        return literal(f, "float");
    }

    public static List<Object> literalLong(long l) {
        return literal(l, "long");
    }

    public static List<Object> literalHexInt(int i) {
        return literal("0x" + Integer.toHexString(i), "int");
    }

    public static List<Object> literalInt(int i) {
        return literal(i, "int");
    }

    public static List<Object> literalBool(boolean b) {
        return literal(b, "boolean");
    }

    public static List<Object> literalClass(String desc) {
        return literal(desc, "class");
    }

    public static List<Object> literalString(String s) {
        return literal(s, "string");
    }

    // ============================================================
    // Descriptor Parsing
    // ============================================================

    /**
     * Parse a type descriptor (e.g., "Ljava/lang/String;", "[I", "Z") into an AST node.
     */
    public static Object parseDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) {
            return typen("void", 0);
        }

        int dim = 0;
        int i = 0;
        while (i < desc.length() && desc.charAt(i) == '[') {
            dim++;
            i++;
        }

        String baseType = desc.substring(i);

        // Check primitive types
        if (TYPE_DESCRIPTOR.containsKey(baseType)) {
            return typen(TYPE_DESCRIPTOR.get(baseType), dim);
        }

        // Object type: Lcom/example/Class;
        if (baseType.startsWith("L") && baseType.endsWith(";")) {
            String className = baseType.substring(1, baseType.length() - 1).replace('/', '.');
            return typen(className, dim);
        }

        // Default
        return typen(baseType, dim);
    }

    // ============================================================
    // Context and Traversal Methods
    // ============================================================

    /**
     * Add an object to the current statement block.
     */
    public void add(Object val) {
        if (!context.isEmpty()) {
            List<Object> current = context.peek();
            current.add(val);
        }
    }

    /**
     * Visit an instruction and add its AST to the current context.
     */
    public void visitIns(Object op) {
        if (op instanceof IRForm) {
            add(visitIns((IRForm) op, constructor));
        }
    }

    /**
     * Build the complete method AST as a Map.
     */
    public Map<String, Object> getAst() {
        Map<String, Object> methodAst = new LinkedHashMap<>();
        methodAst.put("access", access);
        methodAst.put("class", clsName);
        methodAst.put("name", methodName);
        methodAst.put("type", returnType);
        methodAst.put("params", paramsType);

        // Create statement context and visit entry node
        List<Object> methodBody = statementBlock();
        context.push((List<Object>) methodBody.get(2));

        if (graph != null && graph.getEntry() != null) {
            visitNode(graph.getEntry());
        }

        context.pop();
        methodAst.put("body", methodBody);

        return methodAst;
    }

    /**
     * Extract condition expression from a node.
     */
    public Object getCond(Node node) {
        if (node == null) {
            return literalBool(true);
        }

        List<IRForm> instructions = node.getInstructions();
        if (instructions != null && !instructions.isEmpty()) {
            IRForm lastIns = instructions.get(instructions.size() - 1);
            return visitExpr(lastIns);
        }

        return literalBool(true);
    }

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

        // Visit the node based on its type
        if (node instanceof LoopBlock) {
            visitLoopNode((LoopBlock) node);
        } else if (node instanceof CondBlock) {
            visitCondNode((CondBlock) node);
        } else if (node instanceof SwitchBlock) {
            visitSwitchNode((SwitchBlock) node);
        } else if (node instanceof TryBlock) {
            visitTryNode((TryBlock) node);
        } else if (node instanceof ReturnBlock) {
            visitReturnNode(node);
        } else if (node instanceof ThrowBlock) {
            visitThrowNode(node);
        } else {
            visitStatementNode(node);
        }
    }

    /**
     * Visit a loop block and produce loop AST.
     */
    public void visitLoopNode(LoopBlock loop) {
        if (loop == null) {
            return;
        }

        Node follow = loop.getFollowNode();
        loopFollow.set(loopFollow.size() - 1, follow);

        boolean isDo = loop.isPosttest();
        Object cond = getCond(loop.getCondNode());

        List<Object> body = new ArrayList<>();
        List<Object> loopAst = loopStmt(isDo, cond, body);

        add(loopAst);

        context.push(body);
        Node bodyNode = loop.getBody();
        if (bodyNode != null) {
            visitNode(bodyNode);
        }
        context.pop();

        loopFollow.set(loopFollow.size() - 1, null);
    }

    /**
     * Visit a conditional block and produce if/else AST.
     */
    public void visitCondNode(CondBlock cond) {
        if (cond == null) {
            return;
        }

        Node follow = cond.getFollowNode();
        ifFollow.set(ifFollow.size() - 1, follow);

        Object condition = getCond(cond.getCondition());
        List<Object> scopes = new ArrayList<>();

        List<Object> ifAst = ifStmt(condition, scopes);
        add(ifAst);

        // Then branch
        List<Object> thenScope = new ArrayList<>();
        scopes.add(thenScope);
        context.push(thenScope);
        Node thenBranch = cond.getThenBranch();
        if (thenBranch != null) {
            visitNode(thenBranch);
        }
        context.pop();

        // Else branch
        Node elseBranch = cond.getElseBranch();
        if (elseBranch != null) {
            List<Object> elseScope = new ArrayList<>();
            scopes.add(elseScope);
            context.push(elseScope);
            visitNode(elseBranch);
            context.pop();
        }

        ifFollow.set(ifFollow.size() - 1, null);
    }

    /**
     * Visit a switch block and produce switch AST.
     */
    public void visitSwitchNode(SwitchBlock switchBlock) {
        if (switchBlock == null) {
            return;
        }

        Node follow = switchBlock.getFollowNode();
        switchFollow.set(switchFollow.size() - 1, follow);

        IRForm switchVar = switchBlock.getSwitchVar();
        Object switchExpr = switchVar != null ? visitExpr(switchVar) : literalInt(0);

        List<Object> pairs = new ArrayList<>();
        List<Object> switchAst = switchStmt(switchExpr, pairs);
        add(switchAst);

        List<Node> cases = switchBlock.getCases();
        if (cases != null) {
            for (Node caseNode : cases) {
                List<Object> caseBody = new ArrayList<>();
                pairs.add(caseBody);
                context.push(caseBody);
                visitNode(caseNode);
                if (needBreak) {
                    add(jumpStmt("break"));
                }
                context.pop();
            }
        }

        Node defaultNode = switchBlock.getDefaultCase();
        if (defaultNode != null) {
            List<Object> defaultBody = new ArrayList<>();
            pairs.add(defaultBody);
            context.push(defaultBody);
            visitNode(defaultNode);
            context.pop();
        }

        switchFollow.set(switchFollow.size() - 1, null);
    }

    /**
     * Visit a statement node (basic block with instructions).
     */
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

    /**
     * Visit a try block and produce try/catch AST.
     */
    public void visitTryNode(TryBlock tryBlock) {
        if (tryBlock == null) {
            return;
        }

        Node follow = tryBlock.getFollowSingle();
        tryFollow.set(tryFollow.size() - 1, follow);

        List<Object> tryBody = new ArrayList<>();
        List<Object> pairs = new ArrayList<>();

        List<Object> tryAst = tryStmt(tryBody, pairs);
        add(tryAst);

        context.push(tryBody);
        Node body = tryBlock.getBody();
        if (body != null) {
            visitNode(body);
        }
        context.pop();

        List<CatchBlock> catches = tryBlock.getCatches();
        if (catches != null) {
            for (CatchBlock catchBlock : catches) {
                List<Object> catchBody = new ArrayList<>();
                List<Object> catchPair = new ArrayList<>();
                catchPair.add(catchBlock.getExceptionType());
                catchPair.add(catchBody);
                pairs.add(catchPair);

                context.push(catchBody);
                Node catchNode = catchBlock.getNode();
                if (catchNode != null) {
                    visitNode(catchNode);
                }
                context.pop();
            }
        }

        tryFollow.set(tryFollow.size() - 1, null);
    }

    /**
     * Visit a return node and add return statement.
     */
    public void visitReturnNode(Node ret) {
        if (ret == null) {
            return;
        }

        List<IRForm> instructions = ret.getInstructions();
        Object returnExpr = null;

        if (instructions != null && !instructions.isEmpty()) {
            for (IRForm ins : instructions) {
                if (ins instanceof ReturnInstruction) {
                    ReturnInstruction retIns = (ReturnInstruction) ins;
                    IRForm arg = retIns.getArg();
                    if (arg != null) {
                        returnExpr = visitExpr(arg);
                    }
                    break;
                }
            }
        }

        add(returnStmt(returnExpr));
    }

    /**
     * Visit a throw node and add throw statement.
     */
    public void visitThrowNode(Node throwNode) {
        if (throwNode == null) {
            return;
        }

        List<IRForm> instructions = throwNode.getInstructions();
        Object throwExpr = null;

        if (instructions != null && !instructions.isEmpty()) {
            for (IRForm ins : instructions) {
                if (ins instanceof ThrowExpression) {
                    ThrowExpression throwIns = (ThrowExpression) ins;
                    IRForm arg = throwIns.getArg();
                    if (arg != null) {
                        throwExpr = visitExpr(arg);
                    }
                    break;
                }
            }
        }

        add(throwStmt(throwExpr));
    }

    /**
     * Convert an IR instruction to an AST statement.
     */
    private Object visitIns(IRForm op, boolean isCtor) {
        if (op instanceof AssignExpression) {
            AssignExpression assign = (AssignExpression) op;
            Object lhsObj = assign.getLhs();
            IRForm lhsIR = lhsObj instanceof IRForm ? (IRForm) lhsObj : new Variable(lhsObj);
            Object lhs = visitExpr(lhsIR);
            Object rhs = visitExpr(assign.getRhs());

            return expressionStmt(assignment(lhs, rhs, "="));
        } else if (op instanceof ReturnInstruction) {
            ReturnInstruction ret = (ReturnInstruction) op;
            Object expr = ret.getArg() != null ? visitExpr(ret.getArg()) : null;
            return returnStmt(expr);
        } else if (op instanceof ThrowExpression) {
            ThrowExpression thrown = (ThrowExpression) op;
            Object expr = thrown.getArg() != null ? visitExpr(thrown.getArg()) : null;
            return throwStmt(expr);
        } else if (op instanceof NopExpression) {
            return null;
        } else {
            return expressionStmt(visitExpr(op));
        }
    }

    /**
     * Check if assignment can be written as inplace operation (++, --, +=, etc.)
     */
    private boolean writeInplaceIfPossible(IRForm lhs, IRForm rhs) {
        if (rhs instanceof BinaryExpression) {
            BinaryExpression binOp = (BinaryExpression) rhs;
            String op = binOp.getOp();
            IRForm arg1 = binOp.getArg1();

            if (lhs != null && lhs.equals(arg1)) {
                IRForm arg2 = binOp.getArg2();

                if (arg2 instanceof Constant) {
                    Object val = ((Constant) arg2).getValue();
                    if (val instanceof Integer) {
                        int intVal = (Integer) val;
                        if ("+".equals(op) && intVal == 1) {
                            add(expressionStmt(unaryPostfix(visitExpr(lhs), "++")));
                            return true;
                        }
                        if ("-".equals(op) && intVal == 1) {
                            add(expressionStmt(unaryPostfix(visitExpr(lhs), "--")));
                            return true;
                        }
                    }
                }

                String[] compoundOps = {"+", "-", "*", "/", "%", "&", "|", "^", "<<", ">>", ">>>"};
                for (String compOp : compoundOps) {
                    if (compOp.equals(op)) {
                        add(expressionStmt(assignment(visitExpr(lhs), visitExpr(arg2), compOp + "=")));
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Convert an IR expression to an AST expression.
     */
    public Object visitExpr(IRForm op) {
        if (op == null) {
            return literalNull();
        }

        if (op instanceof Constant) {
            Constant c = (Constant) op;
            Object value = c.getValue();
            if (value == null) {
                return literalNull();
            } else if (value instanceof String) {
                return literalString((String) value);
            } else if (value instanceof Boolean) {
                return literalBool((Boolean) value);
            } else if (value instanceof Integer) {
                return literalInt((Integer) value);
            } else if (value instanceof Long) {
                return literalLong((Long) value);
            } else if (value instanceof Float) {
                return literalFloat((Float) value);
            } else if (value instanceof Double) {
                return literalDouble((Double) value);
            } else {
                return literal(value, "unknown");
            }
        } else if (op instanceof Variable) {
            Variable var = (Variable) op;
            return local(var.getName());
        } else if (op instanceof BinaryExpression) {
            BinaryExpression bin = (BinaryExpression) op;
            return binaryInfix(bin.getOp(), visitExpr(bin.getArg1()), visitExpr(bin.getArg2()));
        } else if (op instanceof UnaryExpression) {
            UnaryExpression unary = (UnaryExpression) op;
            if (unary.getOp().startsWith("!") || unary.getOp().startsWith("-")) {
                return unaryPrefix(unary.getOp(), visitExpr(unary.getArg()));
            } else {
                return unaryPostfix(visitExpr(unary.getArg()), unary.getOp());
            }
        } else if (op instanceof CastExpression) {
            CastExpression cast = (CastExpression) op;
            Object type = parseDescriptor(cast.getType());
            return cast(type, visitExpr(cast.getArg()));
        } else if (op instanceof ArrayLoadExpression) {
            ArrayLoadExpression arrLoad = (ArrayLoadExpression) op;
            return arrayAccess(visitExpr(arrLoad.getArray()), visitExpr(arrLoad.getIndex()));
        } else if (op instanceof InstanceExpression) {
            InstanceExpression inst = (InstanceExpression) op;
            return fieldAccess(inst.getField(), visitExpr(inst.getInstance()));
        } else if (op instanceof StaticExpression) {
            StaticExpression stat = (StaticExpression) op;
            return fieldAccess(stat.getField(), null);
        } else if (op instanceof InvokeInstruction || op instanceof InvokeDirectInstruction ||
                   op instanceof InvokeStaticInstruction) {
            // Generic method invocation handling
            return local("invoke");
        } else if (op instanceof FilledArrayExpression) {
            FilledArrayExpression filled = (FilledArrayExpression) op;
            List<Object> elements = new ArrayList<>();
            List<Object> values = filled.getValues();
            if (values != null) {
                for (Object v : values) {
                    if (v instanceof IRForm) {
                        elements.add(visitExpr((IRForm) v));
                    }
                }
            }
            String type = filled.getType();
            return arrayInitializer(elements, type);
        } else if (op instanceof NewArrayExpression) {
            NewArrayExpression newArr = (NewArrayExpression) op;
            List<Object> dims = new ArrayList<>();
            IRForm size = newArr.getSize();
            if (size != null) {
                dims.add(visitExpr(size));
            }
            Object type = parseDescriptor(newArr.getType());
            return arrayCreation(type, new ArrayList<>(), dims);
        } else if (op instanceof NewInstance) {
            NewInstance newInst = (NewInstance) op;
            return methodInvocation(null, "<init>", null, new ArrayList<>());
        } else if (op instanceof CheckCastExpression) {
            CheckCastExpression checkCast = (CheckCastExpression) op;
            Object type = parseDescriptor(checkCast.getType());
            return cast(type, visitExpr(checkCast.getArg()));
        } else if (op instanceof ConditionalExpression) {
            // Ternary operator: cond ? true : false
            ConditionalExpression cond = (ConditionalExpression) op;
            return dummy("Conditional", visitExpr(cond.getCond()),
                         visitExpr(cond.getTrueExpr()), visitExpr(cond.getFalseExpr()));
        } else {
            return dummy(op.getClass().getSimpleName());
        }
    }

    /**
     * Convert array data payload to AST nodes.
     */
    public Object visitArrData(Object value) {
        if (value == null) {
            return literalNull();
        } else if (value instanceof IRForm) {
            return visitExpr((IRForm) value);
        } else if (value instanceof String) {
            return literalString((String) value);
        } else if (value instanceof Number) {
            return literal(value, "number");
        } else if (value instanceof List) {
            List<Object> result = new ArrayList<>();
            for (Object item : (List<?>) value) {
                result.add(visitArrData(item));
            }
            return result;
        } else {
            return literal(value, "unknown");
        }
    }

    /**
     * Produce local declaration AST for a variable.
     */
    public void visitDecl(Variable var, Object initExpr) {
        if (var != null) {
            String varType = var.getType() != null ? var.getType() : "Object";
            List<Object> decl = varDecl(varType, var.getName());
            add(localDeclStmt(initExpr, decl));
        }
    }
}
