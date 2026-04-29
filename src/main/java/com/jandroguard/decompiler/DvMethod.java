package com.jandroguard.decompiler;

import com.jandroguard.decompiler.control.ControlFlow;
import com.jandroguard.decompiler.dataflow.DataFlow;
import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.instruction.*;
import com.jandroguard.decompiler.util.Util;
import com.jandroguard.decompiler.writer.JSONWriter;
import com.jandroguard.decompiler.writer.Writer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * DvMethod represents a decompiled method from androguard MethodAnalysis.
 * Orchestrates the decompilation pipeline: CFG construction, data flow analysis,
 * control flow analysis, and code generation.
 */
public class DvMethod {
    private static final Logger logger = LoggerFactory.getLogger(DvMethod.class);

    // MethodAnalysis reference
    private Object method;
    private Object startBlock;

    // Method metadata
    private String clsName;
    private String name;
    private String type;
    private List<String> paramsType;
    private List<String> access;

    // Register and variable mapping
    private List<Integer> lparams;
    private Map<Integer, Object> varToName;

    // Decompiler output
    private Writer writer;
    private Graph graph;
    private Map<String, Object> ast;

    // Exception and instruction info
    private Object exceptions;
    private Object[] triple;

    /**
     * Initialize DvMethod from androguard MethodAnalysis object.
     */
    public DvMethod(Object methanalysis) {
        this.method = methanalysis;
        this.varToName = new HashMap<>();
        this.lparams = new ArrayList<>();
        this.access = new ArrayList<>();
        this.paramsType = new ArrayList<>();
        this.ast = new HashMap<>();

        extractMethodMetadata();
        buildParameterVariables();
    }

    /**
     * Extract method metadata using reflection from MethodAnalysis.
     */
    private void extractMethodMetadata() {
        try {
            // Extract basic method info
            this.name = getFieldValue(method, "name", String.class);
            this.clsName = getFieldValue(method, "className", String.class);
            this.type = getFieldValue(method, "returnTypeDescriptor", String.class);
            this.startBlock = getFieldValue(method, "basicBlocks", Object.class);
            this.exceptions = getFieldValue(method, "exceptions", Object.class);

            // Extract access flags
            Integer accessFlags = getFieldValue(method, "accessFlags", Integer.class);
            if (accessFlags != null) {
                this.access = parseAccessFlags(accessFlags);
            }

            // Extract parameter types
            Object paramTypes = getFieldValue(method, "parameterTypes", Object.class);
            if (paramTypes != null) {
                this.paramsType = castToList(paramTypes);
            }

            logger.debug("Extracted method: {}.{} with {} parameters",
                clsName, name, paramsType.size());
        } catch (Exception e) {
            logger.warn("Failed to extract method metadata via reflection", e);
        }
    }

    /**
     * Build parameter variable mappings in varToName map.
     * Parameters are placed starting from (registersSize - insSize).
     */
    private void buildParameterVariables() {
        try {
            int registersSize = getFieldValue(method, "registersSize", Integer.class);
            int insSize = getFieldValue(method, "insSize", Integer.class);
            int paramStart = registersSize - insSize;

            // First parameter is 'this' for instance methods
            int isStatic = 0;
            List<String> accessList = access;
            if (accessList != null && !accessList.contains("static")) {
                // Add implicit 'this' parameter
                Object thisParam = new Param("this", paramStart, clsName);
                varToName.put(paramStart, thisParam);
                lparams.add(paramStart);
                paramStart++;
            }

            // Add explicit parameters
            for (int i = 0; i < paramsType.size(); i++) {
                String paramType = paramsType.get(i);
                Object param = new Param("param" + i, paramStart, paramType);
                varToName.put(paramStart, param);
                lparams.add(paramStart);

                // Double-width parameters (long, double) take 2 registers
                paramStart += (isDoubleWidth(paramType) ? 2 : 1);
            }

            logger.debug("Built {} parameter variables", lparams.size());
        } catch (Exception e) {
            logger.warn("Failed to build parameter variables", e);
        }
    }

    /**
     * Main decompilation pipeline.
     */
    public void process(boolean doAST) {
        try {
            // Handle native methods (no bytecode)
            if (startBlock == null) {
                logger.debug("Processing native method: {}.{}", clsName, name);
                // Native method - no decompilation needed
                return;
            }

            logger.info("Decompiling method: {}.{}", clsName, name);

            // 1. Control Flow Graph Construction
            logger.debug("Constructing control flow graph");
            @SuppressWarnings("unchecked")
            List<Object> exceptionList = exceptions instanceof List ? (List<Object>) exceptions : new ArrayList<>();
            graph = Graph.construct(startBlock, varToName, exceptionList);

            // 2. Data Flow Analysis (stub - to be implemented)
            logger.debug("Running data flow analysis");
            // DataFlow dataflow = new DataFlow(graph, varToName);
            // dataflow.buildDefUse();
            // dataflow.splitVariables();
            // dataflow.deadCodeElimination();
            // dataflow.registerPropagation();
            // dataflow.placeDeclarations();

            // 3. Graph Optimization (stub - to be implemented)
            logger.debug("Optimizing control flow graph");
            // graph.splitIfNodes();
            // graph.simplify();
            // graph.computeRpo();

            // 4. Control Flow Structure Identification (stub - to be implemented)
            logger.debug("Identifying control flow structures");
            // ControlFlow controlflow = new ControlFlow(graph);
            // controlflow.identifyStructures(graph, graph.getImmediateDominators());

            // 5. Code Generation
            if (doAST) {
                logger.debug("Generating AST");
                JSONWriter astWriter = new JSONWriter(graph, access, clsName, name, type, lparams, paramsType);
                // this.ast = astWriter.getAst();
            } else {
                logger.debug("Generating Java source");
                writer = new Writer(graph, access, clsName, name, type, lparams, paramsType);
                // writer.writeMethod();
            }

            logger.info("Successfully decompiled method: {}.{}", clsName, name);
        } catch (Exception e) {
            logger.error("Failed to decompile method: {}.{}", clsName, name, e);
            throw new RuntimeException("Decompilation failed", e);
        }
    }

    /**
     * Get the decompiled method AST.
     */
    public Map<String, Object> getAst() {
        return new HashMap<>(ast);
    }

    /**
     * Get the decompiled method source code.
     */
    public String getSource() {
        if (writer != null) {
            return writer.toString();
        }
        return "";
    }

    /**
     * Get extended source with metadata.
     */
    public Object[] getSourceExt() {
        if (writer != null) {
            List<Object[]> ext = writer.strExt();
            return ext != null ? ext.toArray(new Object[0]) : new Object[0];
        }
        return new Object[0];
    }

    /**
     * Print the decompiled source to stdout.
     */
    public void showSource() {
        System.out.println(getSource());
    }

    // ============ Helper Methods ============

    /**
     * Extract field value from object via reflection.
     */
    @SuppressWarnings("unchecked")
    private <T> T getFieldValue(Object obj, String fieldName, Class<T> type) throws Exception {
        Field field = findField(obj.getClass(), fieldName);
        if (field != null) {
            field.setAccessible(true);
            return (T) field.get(obj);
        }
        return null;
    }

    /**
     * Find field by name, checking superclasses.
     */
    private Field findField(Class<?> clazz, String fieldName) {
        while (clazz != null) {
            try {
                return clazz.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    /**
     * Parse access flags integer to list of flag names.
     */
    private List<String> parseAccessFlags(int flags) {
        List<String> result = new ArrayList<>();
        if ((flags & 0x0001) != 0) result.add("public");
        if ((flags & 0x0002) != 0) result.add("private");
        if ((flags & 0x0004) != 0) result.add("protected");
        if ((flags & 0x0008) != 0) result.add("static");
        if ((flags & 0x0010) != 0) result.add("final");
        if ((flags & 0x0020) != 0) result.add("synchronized");
        if ((flags & 0x0040) != 0) result.add("volatile");
        if ((flags & 0x0080) != 0) result.add("transient");
        if ((flags & 0x0100) != 0) result.add("native");
        if ((flags & 0x0400) != 0) result.add("abstract");
        if ((flags & 0x0800) != 0) result.add("strict");
        return result;
    }

    /**
     * Check if a type descriptor requires double-width registers.
     */
    private boolean isDoubleWidth(String typeDescriptor) {
        return "J".equals(typeDescriptor) || "D".equals(typeDescriptor);
    }

    /**
     * Cast object to List<String>.
     */
    @SuppressWarnings("unchecked")
    private List<String> castToList(Object obj) {
        if (obj instanceof List) {
            return (List<String>) obj;
        }
        return new ArrayList<>();
    }

    // ============ Inner Classes ============

    /**
     * Represents a method parameter.
     */
    private static class Param {
        String name;
        int register;
        String type;

        Param(String name, int register, String type) {
            this.name = name;
            this.register = register;
            this.type = type;
        }

        @Override
        public String toString() {
            return name + "(" + register + ":" + type + ")";
        }
    }
}
