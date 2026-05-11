package com.jandroguard.decompiler.dad.decompile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Node;
import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.basicblocks.BlockSource;
import com.jandroguard.decompiler.dad.control.ControlFlow;
import com.jandroguard.decompiler.dad.dast.JSONWriter;
import com.jandroguard.decompiler.dad.dast.MethodInfo;
import com.jandroguard.decompiler.dad.dataflow.DataFlow;
import com.jandroguard.decompiler.dad.graph.Graph;
import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Param;
import com.jandroguard.decompiler.dad.instruction.ThisParam;
import com.jandroguard.decompiler.dad.writer.Writer;

/**
 * 1:1 port of {@code androguard/decompiler/decompile.py DvMethod}.
 *
 * <p>Wraps a {@link MethodAnalysisLike} method analysis and runs the
 * full DAD pipeline against it: CFG construction, def-use chains,
 * SSA-style register splitting, dead-code elimination, register
 * propagation, declaration placement, if-node splitting, graph
 * simplification, control-flow structuring, and finally either source
 * emission ({@link Writer}) or AST emission ({@link JSONWriter}).</p>
 *
 * <p>Implements {@link MethodInfo} so the produced graph can be fed
 * straight into {@link Writer} / {@link JSONWriter} – mirrors Python's
 * shape where the {@code DvMethod} object IS the {@code method} arg
 * to those visitors.</p>
 */
public class DvMethod implements MethodInfo {

    private static final Logger logger = LoggerFactory.getLogger(DvMethod.class);

    /**
     * Per-method ticker used by the optional
     * {@code -DdadControlFlowTrace=true} probe.  Mirrors the same
     * counter in {@code probe_uf_cfg.py} so traces from the two sides
     * line up by method index.
     */
    private static final java.util.concurrent.atomic.AtomicInteger CFG_TRACE_IDX =
            new java.util.concurrent.atomic.AtomicInteger(0);

    /**
     * Dump the {@code graph.rpo} contents at a given pipeline stage in
     * the same format as {@code probe_uf_cfg.py}'s {@code [cfg-py #N]}
     * trace.  Helper used only when {@code -DdadControlFlowTrace=true}.
     */
    private static void dumpRpoForCfgTrace(Graph graph, String tag, int idx) {
        List<Node> rpo = graph.rpo;
        System.out.printf(java.util.Locale.ROOT,
                "  [cfg-java #%3d] %s: %d nodes%n", idx, tag, rpo.size());
        for (int i = 0; i < rpo.size(); i++) {
            Node node = rpo.get(i);
            String nodeType = node.getClass().getSimpleName();
            int nIns = 0;
            int[] insRange = null;
            String markers = "";
            if (node instanceof com.jandroguard.decompiler.dad.basicblocks.BasicBlock) {
                com.jandroguard.decompiler.dad.basicblocks.BasicBlock bb =
                        (com.jandroguard.decompiler.dad.basicblocks.BasicBlock) node;
                nIns = bb.getLocWithIns().size();
                insRange = bb.ins_range;
                List<String> marks = new ArrayList<>();
                if (node.type != null) {
                    if (node.type.is_cond) marks.add("is_cond=True");
                    if (node.type.is_switch) marks.add("is_switch=True");
                    if (node.type.is_return) marks.add("is_return=True");
                    if (node.type.is_throw) marks.add("is_throw=True");
                    if (node.type.is_stmt) marks.add("is_stmt=True");
                }
                if (node.in_catch) marks.add("in_catch");
                if (!marks.isEmpty()) markers = " [" + String.join(",", marks) + "]";
            }
            String rangeStr = insRange != null
                    ? "[" + insRange[0] + ", " + insRange[1] + "]"
                    : "None";
            System.out.printf(java.util.Locale.ROOT,
                    "  [cfg-java #%3d]   #%2d %-18s ins=%3d range=%s%s%n",
                    idx, i, nodeType, nIns, rangeStr, markers);
        }
    }

    private final MethodAnalysisLike method;
    private final BlockSource start_block;
    private final String cls_name;
    private final String name;
    /** Initial parameter register identifiers (Integers). */
    private final List<Object> lparams = new ArrayList<>();
    /** {@code register-id → IRForm} map – populated from descriptor + this/static. */
    private final Map<Object, IRForm> var_to_name = new LinkedHashMap<>();
    private Writer writer;
    private Graph graph;
    private Map<String, Object> ast;
    private final List<String> access;
    private final String type;
    private final List<String> params_type;
    private final List<String> triple;
    private final Iterable<BlockSource.ExceptionAnalysis> exceptions;

    public DvMethod(MethodAnalysisLike methanalysis) {
        this.method = methanalysis;
        this.start_block = methanalysis.firstBasicBlock();
        this.cls_name = methanalysis.getClassName();
        this.name = methanalysis.getName();

        this.access = Util.getAccessMethod(methanalysis.getAccessFlags());

        String desc = methanalysis.getDescriptor();
        // type = desc.split(')')[-1]
        int close = desc.lastIndexOf(')');
        this.type = (close >= 0 && close + 1 <= desc.length()) ? desc.substring(close + 1) : desc;
        this.params_type = Util.getParamsType(desc);

        String[] tt = methanalysis.getTriple();
        this.triple = (tt == null) ? new ArrayList<>() : new ArrayList<>(java.util.Arrays.asList(tt));
        this.exceptions = methanalysis.getExceptions();

        if (!methanalysis.hasCode()) {
            logger.debug("No code : {} {}", name, cls_name);
        } else {
            int start = methanalysis.getRegistersSize() - methanalysis.getInsSize();
            if (!access.contains("static")) {
                ThisParam tp = new ThisParam(start, cls_name);
                var_to_name.put(start, tp);
                lparams.add(start);
                start += 1;
            }
            int num_param = 0;
            for (String ptype : params_type) {
                int param = start + num_param;
                lparams.add(param);
                var_to_name.put(param, new Param(param, ptype));
                num_param += Util.getTypeSize(ptype);
            }
        }
    }

    /**
     * 1:1 port of {@code DvMethod.process(doAST=False)}.
     *
     * <p>Two modes: {@code doAST=false} produces a {@link Writer}
     * holding Java source text; {@code doAST=true} produces a
     * {@link JSONWriter}-rendered AST stored in {@link #ast}.</p>
     */
    public void process(boolean doAST) {
        logger.debug("METHOD : {}", name);

        // Native methods – no blocks, just emit a stub.
        if (start_block == null) {
            logger.debug("Native Method.");
            if (doAST) {
                this.ast = new JSONWriter(null, this).getAst();
            } else {
                this.writer = new Writer(null, this);
                this.writer.writeMethod();
            }
            return;
        }

        // 1) Construct the CFG.
        Graph graph = Graph.construct(start_block, var_to_name, exceptions);
        this.graph = graph;

        // 2) Build def-use / use-def chains.
        List<IRForm> lparamIRs = new ArrayList<>();
        for (Object reg : lparams) {
            IRForm ir = var_to_name.get(reg);
            if (ir != null) lparamIRs.add(ir);
        }
        Map<DataFlow.VarLoc, List<Integer>>[] chains = DataFlow.buildDefUse(graph, lparamIRs);
        Map<DataFlow.VarLoc, List<Integer>> use_defs = chains[0];
        Map<DataFlow.VarLoc, List<Integer>> def_uses = chains[1];

        // 3) SSA-style versioning.
        DataFlow.splitVariables(graph, var_to_name, def_uses, use_defs);

        // 4) Dead-code elimination + register propagation.
        DataFlow.deadCodeElimination(graph, def_uses, use_defs);
        DataFlow.registerPropagation(graph, def_uses, use_defs);

        // FIXME (mirrors python): make sure the freshly-issued tmp
        // variables are reachable from var_to_name even though
        // splitVariables only inserted the canonical ones.  In Python
        // upstream upper-cases the var name when it isn't an int – we
        // just replicate that key shape for compatibility.
        for (DataFlow.VarLoc key : def_uses.keySet()) {
            Object v = key.var;
            if (!(v instanceof Integer) && !var_to_name.containsKey(v)) {
                // Python: self.var_to_name[var] = var.upper().  We keep
                // a sentinel-string under the same key so the lookup
                // doesn't blow up later passes.
                var_to_name.put(v, null);
            }
        }

        // 5) Variable declaration placement.
        DataFlow.placeDeclarations(graph, var_to_name, def_uses, use_defs);

        // Optional control-flow trace: matches probe_uf_cfg.py's
        // [cfg-py #N] format so per-method graph evolution at each
        // pipeline stage can be compared 1:1 against androguard.
        // Off by default; opt in via -DdadControlFlowTrace=true.
        int cfgIdx = -1;
        if (Boolean.getBoolean("dadControlFlowTrace")) {
            cfgIdx = CFG_TRACE_IDX.incrementAndGet();
            dumpRpoForCfgTrace(graph, "after construct (pre-split)", cfgIdx);
        }

        // 6) Restructure: split if-nodes + simplify graph.
        Graph.splitIfNodes(graph);
        if (cfgIdx > 0) dumpRpoForCfgTrace(graph, "after splitIfNodes", cfgIdx);
        Graph.simplify(graph);
        if (cfgIdx > 0) dumpRpoForCfgTrace(graph, "after simplify", cfgIdx);
        graph.computeRpo();

        // 7) Control-flow structuring.
        Map<Node, Node> idoms = graph.immediateDominators();
        ControlFlow.identifyStructures(graph, idoms);
        if (cfgIdx > 0) dumpRpoForCfgTrace(graph, "after identifyStructures", cfgIdx);

        // 8) Emit source or AST.
        if (doAST) {
            this.ast = new JSONWriter(graph, this).getAst();
        } else {
            this.writer = new Writer(graph, this);
            this.writer.writeMethod();
        }
    }

    /** 1:1 port of {@code get_ast()}. */
    public Map<String, Object> getAst() {
        return ast;
    }

    /** 1:1 port of {@code get_source()}. */
    public String getSource() {
        return writer != null ? writer.toString() : "";
    }

    /** 1:1 port of {@code get_source_ext()}. */
    public List<Object[]> getSourceExt() {
        return writer != null ? writer.strExt() : new ArrayList<>();
    }

    @Override public String toString() {
        return "<class DvMethod(object): " + name + ">";
    }

    // -----------------------------------------------------------------
    //  MethodInfo – exposes our own state to {@link Writer} / {@link JSONWriter}.
    // -----------------------------------------------------------------

    @Override public List<String> access()       { return access; }
    @Override public List<Object> lparams()      { return lparams; }
    @Override public List<String> params_type()  { return params_type; }
    @Override public List<String> triple()       { return triple; }
    @Override public String type()               { return type; }
    @Override public String name()               { return name; }
    @Override public String cls_name()           { return cls_name; }
}
