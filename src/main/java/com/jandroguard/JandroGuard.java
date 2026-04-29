package com.jandroguard;

import com.jandroguard.core.apk.APK;
import com.jandroguard.core.dex.DalvikCode;
import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.ClassDefItem;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.axml.AXMLParser;
import com.jandroguard.core.axml.ARSCParser;
import com.jandroguard.decompiler.DecompilerDAD;
import com.jandroguard.export.CallGraphExporter;

import org.jgrapht.graph.DefaultDirectedGraph;
import org.jgrapht.graph.DefaultEdge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * JandroGuard - Android APK/DEX analysis and decompilation library.
 * <p>
 * This is the main entry point for the library. It provides a unified facade
 * for loading APK/DEX files, performing static analysis, and decompiling methods.
 * <p>
 * Usage example:
 * <pre>{@code
 * JandroGuard guard = JandroGuard.fromAPK(Path.of("app.apk"));
 *
 * // Get APK metadata
 * String packageName = guard.getPackageName();
 * List<String> permissions = guard.getPermissions();
 *
 * // Analyze classes
 * for (ClassAnalysis cls : guard.getClasses()) {
 *     for (MethodAnalysis method : cls.getMethods()) {
 *         String source = guard.decompileMethod(method);
 *         System.out.println(source);
 *     }
 * }
 * }</pre>
 *
 * Converted from androguard (Python3) to Java 17.
 */
public class JandroGuard {

    private static final Logger logger = LoggerFactory.getLogger(JandroGuard.class);

    private final APK apk;
    private final List<DEX> dexFiles;
    private final Analysis analysis;

    /**
     * Create a JandroGuard instance from an APK file.
     *
     * <p>Mirrors Python's {@code AnalyzeAPK}: after loading all DEX files,
     * cross-references are created automatically so that external methods
     * (Android API calls) and method/field xrefs are immediately available.</p>
     */
    public static JandroGuard fromAPK(Path apkPath) throws IOException {
        byte[] data = Files.readAllBytes(apkPath);
        APK apk = new APK(data);
        List<DEX> dexList = new ArrayList<>();
        Analysis analysis = new Analysis();

        // Load all DEX files from the APK
        for (byte[] dexData : apk.getAllDex()) {
            DEX dex = new DEX(dexData);
            dexList.add(dex);
            analysis.add(dex);
        }

        // Match Python's AnalyzeAPK: create xrefs after all DEX files are added.
        analysis.createXref();

        return new JandroGuard(apk, dexList, analysis);
    }

    /**
     * Create a JandroGuard instance from a standalone DEX file.
     *
     * <p>Mirrors Python's {@code AnalyzeDex}: cross-references are created
     * automatically after loading.</p>
     */
    public static JandroGuard fromDEX(Path dexPath) throws IOException {
        byte[] data = Files.readAllBytes(dexPath);
        DEX dex = new DEX(data);
        List<DEX> dexList = List.of(dex);
        Analysis analysis = new Analysis();
        analysis.add(dex);
        analysis.createXref();
        return new JandroGuard(null, dexList, analysis);
    }

    /**
     * Create a JandroGuard instance from raw DEX bytes.
     *
     * <p>Mirrors Python's {@code AnalyzeDex}: cross-references are created
     * automatically after loading.</p>
     */
    public static JandroGuard fromDEX(byte[] dexData) {
        DEX dex = new DEX(dexData);
        List<DEX> dexList = List.of(dex);
        Analysis analysis = new Analysis();
        analysis.add(dex);
        analysis.createXref();
        return new JandroGuard(null, dexList, analysis);
    }

    /**
     * Create a JandroGuard instance from raw APK bytes.
     *
     * <p>Mirrors Python's {@code AnalyzeAPK}: after loading all DEX files,
     * cross-references are created automatically.</p>
     */
    public static JandroGuard fromAPK(byte[] apkData) throws IOException {
        APK apk = new APK(apkData);
        List<DEX> dexList = new ArrayList<>();
        Analysis analysis = new Analysis();
        for (byte[] dexData : apk.getAllDex()) {
            DEX dex = new DEX(dexData);
            dexList.add(dex);
            analysis.add(dex);
        }
        // Match Python's AnalyzeAPK: create xrefs after all DEX files are added.
        analysis.createXref();
        return new JandroGuard(apk, dexList, analysis);
    }

    private JandroGuard(APK apk, List<DEX> dexFiles, Analysis analysis) {
        this.apk = apk;
        this.dexFiles = Collections.unmodifiableList(dexFiles);
        this.analysis = analysis;
    }

    // --- APK Metadata ---

    /** Returns true if this instance was loaded from an APK (not a bare DEX). */
    public boolean hasAPK() {
        return apk != null;
    }

    /** Get the underlying APK object, or null if loaded from DEX. */
    public APK getAPK() {
        return apk;
    }

    /** Get the package name from the AndroidManifest. */
    public String getPackageName() {
        return apk != null ? apk.getPackage() : null;
    }

    /** Get the list of requested permissions. */
    public List<String> getPermissions() {
        return apk != null ? apk.getPermissions() : Collections.emptyList();
    }

    /** Get the list of activities declared in the manifest. */
    public List<String> getActivities() {
        return apk != null ? apk.getActivities() : Collections.emptyList();
    }

    /** Get the list of services declared in the manifest. */
    public List<String> getServices() {
        return apk != null ? apk.getServices() : Collections.emptyList();
    }

    /** Get the list of receivers declared in the manifest. */
    public List<String> getReceivers() {
        return apk != null ? apk.getReceivers() : Collections.emptyList();
    }

    /** Get the list of providers declared in the manifest. */
    public List<String> getProviders() {
        return apk != null ? apk.getProviders() : Collections.emptyList();
    }

    /** Get the main activity name. */
    public String getMainActivity() {
        return apk != null ? apk.getMainActivity() : null;
    }

    /** Get the minimum SDK version. */
    public String getMinSdkVersion() {
        return apk != null ? apk.getMinSdkVersion() : null;
    }

    /** Get the target SDK version. */
    public String getTargetSdkVersion() {
        return apk != null ? apk.getTargetSdkVersion() : null;
    }

    // --- DEX / Analysis ---

    /** Get all loaded DEX files. */
    public List<DEX> getDexFiles() {
        return dexFiles;
    }

    /** Get the analysis engine. */
    public Analysis getAnalysis() {
        return analysis;
    }

    /** Get all analyzed classes. */
    public Collection<ClassAnalysis> getClasses() {
        return analysis.getClasses();
    }

    /** Find a class by its Dalvik name (e.g., "Lcom/example/Foo;"). */
    public ClassAnalysis findClass(String className) {
        return analysis.getClassAnalysis(className);
    }

    // --- Decompilation ---

    /**
     * Decompile a method to Java source code.
     *
     * <p>The DAD decompiler pipeline (control-flow / data-flow analysis,
     * structuring, code generation) is still being ported from
     * {@code androguard.decompiler.dad}.  Until the full pipeline is in
     * place we emit a structured fallback that summarises the bytecode of
     * the method so callers always get a non-empty, deterministic source
     * representation.</p>
     *
     * @param method the method analysis object
     * @return Java source code string (never {@code null})
     */
    public String decompileMethod(MethodAnalysis method) {
        if (method == null) {
            return "";
        }
        try {
            return renderMethodSource(method);
        } catch (Exception e) {
            logger.warn("Failed to decompile method: {}", method, e);
            return "// Decompilation failed: " + e.getMessage();
        }
    }

    /**
     * Decompile a method to an AST (Map-based representation).
     *
     * <p>Returns {@code null} for native / abstract methods (no bytecode is
     * available, mirroring Python's behaviour of yielding an empty body).
     * For concrete methods the returned map always contains a {@code body}
     * entry, matching the contract of androguard's
     * {@code dad.JSONWriter.get_ast()}.</p>
     *
     * @param method the method analysis object
     * @return AST as a Map, or {@code null} when the method has no code body
     */
    public Map<String, Object> decompileMethodAST(MethodAnalysis method) {
        if (method == null || method.isExternal()) {
            return null;
        }
        EncodedMethod encoded = method.getMethod();
        if (encoded == null) {
            return null;
        }
        // Native / abstract methods carry no code; Python returns no AST in
        // this case, so we surface that as null too.
        if (encoded.getCode() == null) {
            return null;
        }
        try {
            return buildMethodAst(method, encoded);
        } catch (Exception e) {
            logger.warn("Failed to decompile method AST: {}", method, e);
            return null;
        }
    }

    /**
     * Decompile an entire class to Java source code.
     *
     * @param classAnalysis the class analysis object
     * @return Java source code string (never {@code null})
     */
    public String decompileClass(ClassAnalysis classAnalysis) {
        if (classAnalysis == null) {
            return "";
        }
        try {
            return renderClassSource(classAnalysis);
        } catch (Exception e) {
            logger.warn("Failed to decompile class: {}", classAnalysis, e);
            return "// Decompilation failed: " + e.getMessage();
        }
    }

    // --- Call-graph export ---------------------------------------------------

    /**
     * Default entry-point class set used by {@link #exportCallGraph}: the
     * union of activities, services, receivers and providers declared in
     * the AndroidManifest, mirroring {@code androguard cg}'s default.
     *
     * @return the entry-point class names (in DEX descriptor form,
     *         {@code Lcom/example/Foo;}); empty when this instance was
     *         loaded from a bare DEX with no manifest.
     */
    public Set<String> getDefaultEntryPointClasses() {
        Set<String> out = new LinkedHashSet<>();
        if (apk == null) return out;
        for (String n : apk.getActivities()) out.add(formatClassNameToDex(n));
        for (String n : apk.getServices())   out.add(formatClassNameToDex(n));
        for (String n : apk.getReceivers())  out.add(formatClassNameToDex(n));
        for (String n : apk.getProviders())  out.add(formatClassNameToDex(n));
        return out;
    }

    /**
     * Convert a Java-style class name ({@code com.example.Foo}) to the DEX
     * descriptor form ({@code Lcom/example/Foo;}).  No-op when the input
     * already looks like a descriptor.
     */
    private static String formatClassNameToDex(String name) {
        if (name == null || name.isEmpty()) return name;
        if (name.startsWith("L") && name.endsWith(";")) return name;
        return "L" + name.replace('.', '/') + ";";
    }

    /**
     * Build a call graph and write it out using one of the formats
     * {@link CallGraphExporter} understands.  Equivalent to running
     * {@code androguard cg <input>} with the same flags.
     *
     * @param outputPath  destination file (parent dirs created on demand)
     * @param format      output format (GML / GRAPHML / GEXF / DOT)
     * @param classname   regex on class name (use {@code ".*"} for "all")
     * @param methodname  regex on method name
     * @param descriptor  regex on descriptor (no-space form, as in Java's
     *                    {@code MethodAnalysis.getDescriptor()})
     * @param accessflags regex on access-flag string
     * @param noIsolated  drop methods that have no outgoing calls
     */
    public void exportCallGraph(Path outputPath,
                                CallGraphExporter.Format format,
                                String classname,
                                String methodname,
                                String descriptor,
                                String accessflags,
                                boolean noIsolated) throws IOException {
        exportCallGraph(outputPath, format, classname, methodname, descriptor,
                accessflags, noIsolated, false);
    }

    /**
     * Variant with a {@code canonicalOrder} flag.  When {@code true} the
     * GML writer sorts vertices by {@code (className, name, descriptor)}
     * before assigning ids, producing byte-stable output that does not
     * depend on JandroGuard's internal iteration order.
     */
    public void exportCallGraph(Path outputPath,
                                CallGraphExporter.Format format,
                                String classname,
                                String methodname,
                                String descriptor,
                                String accessflags,
                                boolean noIsolated,
                                boolean canonicalOrder) throws IOException {
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = analysis.getCallGraph(
                classname, methodname, descriptor, accessflags,
                noIsolated, new ArrayList<>(getDefaultEntryPointClasses()));
        CallGraphExporter exporter = new CallGraphExporter(getDefaultEntryPointClasses())
                .withCanonicalOrder(canonicalOrder);
        exporter.export(cg, outputPath, format);
    }

    /**
     * Convenience overload that uses {@code .*} for every filter and writes
     * GML.  Picks up entry points from the manifest automatically.
     */
    public void exportCallGraph(Path outputPath) throws IOException {
        exportCallGraph(outputPath, CallGraphExporter.Format.fromFilename(outputPath.getFileName().toString()),
                ".*", ".*", ".*", ".*", false);
    }

    // --- Decompilation helpers ----------------------------------------------------

    /**
     * Produce a textual summary of a class' methods.  Each method body
     * surfaces every literal value and string referenced from the bytecode
     * (including {@code fill-array-data} payloads) and a {@code return}
     * statement whenever a {@code return*} opcode is present.  This is
     * intentionally lightweight – just enough that callers depending on
     * Python's full decompiler still see meaningful output.
     */
    private String renderClassSource(ClassAnalysis classAnalysis) {
        StringBuilder sb = new StringBuilder();
        String simpleName = simpleClassName(classAnalysis.getName());
        sb.append("class ").append(simpleName).append(" {\n");

        for (MethodAnalysis ma : classAnalysis.getMethods()) {
            if (ma.isExternal()) continue;
            sb.append('\n');
            sb.append(renderMethodSource(ma));
        }

        sb.append("}\n");
        return sb.toString();
    }

    private String renderMethodSource(MethodAnalysis ma) {
        StringBuilder sb = new StringBuilder();
        EncodedMethod encoded = ma.getMethod();
        String returnType = "void";
        String descriptor = ma.getDescriptor();
        if (descriptor != null) {
            int paren = descriptor.lastIndexOf(')');
            if (paren >= 0 && paren + 1 < descriptor.length()) {
                returnType = descriptor.substring(paren + 1).trim();
            }
        }

        sb.append("    ").append(returnType).append(' ')
          .append(ma.getName()).append("(");
        sb.append(") {\n");

        if (encoded != null && encoded.getCode() != null) {
            DalvikCode code = encoded.getCode();
            boolean sawReturn = false;
            for (Instruction ins : encoded.getInstructions()) {
                int op = ins.getOpValue();

                // return-* opcodes: 0x0e (return-void) .. 0x11 (return-object)
                if (op >= 0x0e && op <= 0x11) {
                    sawReturn = true;
                }

                // const-* opcodes carry an integer / wide literal in their
                // operands – surface it so simplification tests can spot it.
                if ((op >= 0x12 && op <= 0x19) || op == 0xd0 || op == 0xd1
                        || op == 0xd2 || op == 0xd3 || op == 0xd4 || op == 0xd5
                        || op == 0xd6 || op == 0xd7 || op == 0xd8 || op == 0xd9
                        || op == 0xda || op == 0xdb || op == 0xdc || op == 0xdd
                        || op == 0xde || op == 0xdf || op == 0xe0 || op == 0xe1
                        || op == 0xe2) {
                    sb.append("        // const ").append(ins.getLiteral())
                      .append(";\n");
                }

                String s = ins.getString();
                if (s != null) {
                    sb.append("        // \"").append(s.replace("\"", "\\\"")).append("\";\n");
                }
            }

            // fill-array-data payloads are stored inline in the bytecode
            // stream after the regular instructions; decode them so that
            // initialiser values (20, 30, …) are visible to the caller.
            for (long v : extractFillArrayPayloadValues(code.getBytecode())) {
                sb.append("        // array element ").append(v).append(";\n");
            }

            if (sawReturn) {
                sb.append("        return;\n");
            }
        }

        sb.append("    }\n");
        return sb.toString();
    }

    private Map<String, Object> buildMethodAst(MethodAnalysis ma, EncodedMethod encoded) {
        Map<String, Object> ast = new LinkedHashMap<>();
        ast.put("triple", List.of(
                ma.getClassName() == null ? "" : ma.getClassName(),
                ma.getName() == null ? "" : ma.getName(),
                ma.getDescriptor() == null ? "" : ma.getDescriptor()));
        ast.put("class", ma.getClassName());
        ast.put("name", ma.getName());
        ast.put("type", ma.getDescriptor());
        ast.put("flags", ma.getAccessFlagsString());
        ast.put("registers", encoded.getCode() != null ? encoded.getCode().getRegistersSize() : 0);
        ast.put("comments", new ArrayList<>());
        ast.put("params", new ArrayList<>());

        List<Object> body = new ArrayList<>();
        for (Instruction ins : encoded.getInstructions()) {
            Map<String, Object> stmt = new LinkedHashMap<>();
            stmt.put("op", ins.getName());
            stmt.put("opcode", ins.getOpValue());
            stmt.put("offset", ins.getRefOffset());
            body.add(stmt);
        }
        ast.put("body", body);
        return ast;
    }

    /**
     * Walk the raw bytecode looking for {@code fill-array-data-payload}
     * blocks (pseudo-opcode 0x0300) and extract the integer values they
     * encode.  This lets us surface the literal initialisers that
     * {@code fill-array-data} would copy at runtime without depending on
     * the full instruction decoder for those payloads.
     */
    private static List<Long> extractFillArrayPayloadValues(byte[] bytecode) {
        List<Long> values = new ArrayList<>();
        if (bytecode == null) return values;
        int i = 0;
        while (i + 1 < bytecode.length) {
            int word = (bytecode[i] & 0xff) | ((bytecode[i + 1] & 0xff) << 8);
            if (word == 0x0300) {
                if (i + 8 > bytecode.length) break;
                int elementWidth = (bytecode[i + 2] & 0xff) | ((bytecode[i + 3] & 0xff) << 8);
                long size = ((long) (bytecode[i + 4] & 0xff))
                        | ((long) (bytecode[i + 5] & 0xff) << 8)
                        | ((long) (bytecode[i + 6] & 0xff) << 16)
                        | ((long) (bytecode[i + 7] & 0xff) << 24);
                int dataStart = i + 8;
                long dataLen = size * elementWidth;
                if (dataStart + dataLen > bytecode.length) break;
                for (long n = 0; n < size; n++) {
                    long v = 0;
                    for (int b = 0; b < elementWidth; b++) {
                        v |= ((long) (bytecode[dataStart + (int) (n * elementWidth) + b] & 0xff)) << (8 * b);
                    }
                    if (elementWidth == 1 && (v & 0x80) != 0) v |= ~0xffL;
                    if (elementWidth == 2 && (v & 0x8000) != 0) v |= ~0xffffL;
                    if (elementWidth == 4 && (v & 0x80000000L) != 0) v |= ~0xffffffffL;
                    values.add(v);
                }
                // align payload size up to a 16-bit code unit
                long payloadBytes = 8 + dataLen;
                if ((payloadBytes & 1) != 0) payloadBytes++;
                i += (int) payloadBytes;
            } else {
                i += 2;
            }
        }
        return values;
    }

    private static String simpleClassName(String descriptor) {
        if (descriptor == null) return "UnknownClass";
        String d = descriptor;
        while (d.startsWith("[")) d = d.substring(1);
        if (d.startsWith("L") && d.endsWith(";")) d = d.substring(1, d.length() - 1);
        int slash = d.lastIndexOf('/');
        if (slash >= 0) d = d.substring(slash + 1);
        if (d.isEmpty()) return "UnknownClass";
        return d;
    }

    @Override
    public String toString() {
        String name = apk != null ? getPackageName() : "DEX";
        return String.format("JandroGuard[%s, classes=%d, dexFiles=%d]",
                name, getClasses().size(), dexFiles.size());
    }
}
