package com.jandroguard.decompiler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.reflect.Method;
import java.util.*;

/**
 * DecompilerDAD is the top-level orchestration entry point for Android dex decompilation.
 * Provides the public API for decompiling individual methods and classes to either
 * AST (Abstract Syntax Tree) or Java source code.
 *
 * Bridges between androguard's DEX/Analysis objects and JandroGuard's native decompiler.
 */
public class DecompilerDAD {
    private static final Logger logger = LoggerFactory.getLogger(DecompilerDAD.class);

    // androguard references
    private final Object vmx;  // Analysis (androguard.core.analysis.analysis.Analysis)

    /**
     * Initialize DecompilerDAD with androguard Analysis.
     *
     * @param analysis Analysis object from androguard (com.jandroguard.core.analysis.Analysis)
     */
    public DecompilerDAD(Object analysis) {
        this.vmx = analysis;
        logger.info("Initialized DecompilerDAD with analysis={}", analysis.getClass().getName());
    }

    /**
     * Decompile a single method to Java source code.
     *
     * @param method EncodedMethod or MethodAnalysis object from androguard
     * @return Java source code of the method
     */
    public String getSourceMethod(Object method) {
        logger.debug("Decompiling method to source: {}", method);
        try {
            // Get MethodAnalysis from Analysis
            Object mx = getMethodAnalysis(method);
            if (mx == null) {
                logger.warn("Method analysis not found for: {}", method);
                return "// Method analysis not available";
            }

            DvMethod dvMethod = new DvMethod(mx);
            dvMethod.process(false);

            String source = dvMethod.getSource();
            logger.info("Successfully decompiled method to source");
            return source;
        } catch (Exception e) {
            logger.error("Failed to decompile method to source", e);
            return "// Decompilation failed: " + e.getMessage();
        }
    }

    /**
     * Decompile a single method to Abstract Syntax Tree (AST).
     *
     * @param method EncodedMethod or MethodAnalysis object from androguard
     * @return AST representation as a Map
     */
    public Map<String, Object> getAstMethod(Object method) {
        logger.debug("Decompiling method to AST: {}", method);
        try {
            Object mx = getMethodAnalysis(method);
            if (mx == null) {
                logger.warn("Method analysis not found for: {}", method);
                return createErrorAst("Method analysis not available");
            }

            DvMethod dvMethod = new DvMethod(mx);
            dvMethod.process(true);

            Map<String, Object> ast = dvMethod.getAst();
            logger.info("Successfully decompiled method to AST");
            return ast;
        } catch (Exception e) {
            logger.error("Failed to decompile method to AST", e);
            return createErrorAst(e.getMessage());
        }
    }

    /**
     * Decompile an entire class to Java source code.
     *
     * @param classDefItem ClassDefItem or ClassAnalysis object from androguard
     * @return Complete Java source code of the class
     */
    public String getSourceClass(Object classDefItem) {
        logger.debug("Decompiling class to source: {}", classDefItem);
        try {
            DvClass dvClass = new DvClass(classDefItem, vmx);
            dvClass.process(false);

            String source = dvClass.getSource();
            logger.info("Successfully decompiled class to source");
            return source;
        } catch (Exception e) {
            logger.error("Failed to decompile class to source", e);
            return "// Class decompilation failed: " + e.getMessage();
        }
    }

    /**
     * Decompile an entire class to Abstract Syntax Tree (AST).
     *
     * @param classDefItem ClassDefItem or ClassAnalysis object from androguard
     * @return AST representation as a Map
     */
    public Map<String, Object> getAstClass(Object classDefItem) {
        logger.debug("Decompiling class to AST: {}", classDefItem);
        try {
            DvClass dvClass = new DvClass(classDefItem, vmx);
            dvClass.process(true);

            Map<String, Object> ast = dvClass.getAst();
            logger.info("Successfully decompiled class to AST");
            return ast;
        } catch (Exception e) {
            logger.error("Failed to decompile class to AST", e);
            return createErrorAst(e.getMessage());
        }
    }

    /**
     * Get extended source representation for a class with metadata.
     * Returns tuples of (type, index/name, content).
     *
     * @param classDefItem ClassDefItem or ClassAnalysis object from androguard
     * @return List of extended source tuples
     */
    public List<Object[]> getSourceClassExt(Object classDefItem) {
        logger.debug("Decompiling class to extended source: {}", classDefItem);
        try {
            DvClass dvClass = new DvClass(classDefItem, vmx);
            dvClass.process(false);

            List<Object[]> extSource = dvClass.getSourceExt();
            logger.info("Successfully decompiled class to extended source with {} tuples", extSource.size());
            return extSource;
        } catch (Exception e) {
            logger.error("Failed to decompile class to extended source", e);
            List<Object[]> errorList = new ArrayList<>();
            errorList.add(new Object[]{"error", "Class decompilation failed", e.getMessage()});
            return errorList;
        }
    }

    /**
     * Get extended source representation for a method with metadata.
     * Returns tuples of (type, index, content).
     *
     * @param method EncodedMethod or MethodAnalysis object from androguard
     * @return Array of extended source tuples
     */
    public Object[] getSourceMethodExt(Object method) {
        logger.debug("Decompiling method to extended source: {}", method);
        try {
            Object mx = getMethodAnalysis(method);
            if (mx == null) {
                logger.warn("Method analysis not found for: {}", method);
                return new Object[]{"error", "Method analysis not available"};
            }

            DvMethod dvMethod = new DvMethod(mx);
            dvMethod.process(false);

            Object[] extSource = dvMethod.getSourceExt();
            logger.info("Successfully decompiled method to extended source");
            return extSource;
        } catch (Exception e) {
            logger.error("Failed to decompile method to extended source", e);
            return new Object[]{"error", e.getMessage()};
        }
    }

    /**
     * Get MethodAnalysis from Analysis object using reflection.
     * MethodAnalysis is the intermediate representation created by androguard Analysis.
     *
     * @param method EncodedMethod from androguard
     * @return MethodAnalysis object, or null if not found
     */
    private Object getMethodAnalysis(Object method) {
        try {
            // Attempt to call Analysis.getMethod(EncodedMethod)
            Method getMethodCall = findMethod(vmx.getClass(), "getMethod", new Class[]{Object.class});

            if (getMethodCall != null) {
                getMethodCall.setAccessible(true);
                Object methodAnalysis = getMethodCall.invoke(vmx, method);
                logger.debug("Retrieved MethodAnalysis via getMethod()");
                return methodAnalysis;
            }

            // Fallback: try getMethodAnalysis
            Method getMethodAnalysisCall = findMethod(vmx.getClass(), "getMethodAnalysis", new Class[]{Object.class});
            if (getMethodAnalysisCall != null) {
                getMethodAnalysisCall.setAccessible(true);
                Object methodAnalysis = getMethodAnalysisCall.invoke(vmx, method);
                logger.debug("Retrieved MethodAnalysis via getMethodAnalysis()");
                return methodAnalysis;
            }

            logger.warn("Could not find getMethod/getMethodAnalysis in Analysis");
            return null;
        } catch (Exception e) {
            logger.error("Failed to get method analysis via reflection", e);
            return null;
        }
    }

    /**
     * Find method by name and parameter types using reflection.
     *
     * @param clazz Class to search
     * @param methodName Method name
     * @param paramTypes Parameter types
     * @return Method if found, null otherwise
     */
    private Method findMethod(Class<?> clazz, String methodName, Class<?>[] paramTypes) {
        try {
            return clazz.getMethod(methodName, paramTypes);
        } catch (NoSuchMethodException e) {
            // Try superclasses
            if (clazz.getSuperclass() != null) {
                return findMethod(clazz.getSuperclass(), methodName, paramTypes);
            }
            return null;
        }
    }

    /**
     * Create an error AST map for error reporting.
     *
     * @param errorMessage Error message
     * @return Map representing an error AST
     */
    private Map<String, Object> createErrorAst(String errorMessage) {
        Map<String, Object> errorAst = new HashMap<>();
        errorAst.put("type", "error");
        errorAst.put("message", errorMessage);
        errorAst.put("timestamp", System.currentTimeMillis());
        return errorAst;
    }

    // ============ Accessors ============

    /**
     * Get the Analysis object.
     */
    public Object getAnalysis() {
        return vmx;
    }

    // ============ Builder ============

    /**
     * Fluent builder for DecompilerDAD.
     */
    public static class Builder {
        private Object analysis;
        private boolean verbose = false;

        public Builder withAnalysis(Object analysis) {
            this.analysis = analysis;
            return this;
        }

        public Builder verbose(boolean verbose) {
            this.verbose = verbose;
            return this;
        }

        public DecompilerDAD build() {
            if (analysis == null) {
                throw new IllegalStateException("Analysis is required");
            }
            if (verbose) {
                logger.debug("Building DecompilerDAD with verbose logging enabled");
            }
            return new DecompilerDAD(analysis);
        }
    }

    /**
     * Create a new builder.
     */
    public static Builder builder() {
        return new Builder();
    }
}
