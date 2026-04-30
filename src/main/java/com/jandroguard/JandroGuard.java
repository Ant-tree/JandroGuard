package com.jandroguard;

import com.jandroguard.core.apk.APK;
import com.jandroguard.core.dex.DalvikCode;
import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.Instruction;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.axml.AXMLParser;
import com.jandroguard.core.axml.ARSCParser;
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
            // Constructors / <clinit> need to know their owning class'
            // simple name (androguard renders ctors as `ClassName(...)`).
            String simple = simpleClassName(method.getClassName());
            return renderMethodSource(method, simple);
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
     * <p>Routes through the {@code com.jandroguard.decompiler.dad}
     * pipeline – a 1:1 port of androguard's DAD decompiler – which
     * matches androguard's output line-for-line on the committed
     * golden corpus.</p>
     *
     * @param classAnalysis the class analysis object
     * @return Java source code string (never {@code null})
     */
    public String decompileClass(ClassAnalysis classAnalysis) {
        if (classAnalysis == null || classAnalysis.getVmClass() == null) {
            return "";
        }
        try {
            com.jandroguard.decompiler.dad.adapter.JandroClassDefItem adapter =
                    new com.jandroguard.decompiler.dad.adapter.JandroClassDefItem(
                            classAnalysis.getVmClass(), this.analysis);
            return new com.jandroguard.decompiler.dad.Decompiler().getSourceClass(adapter);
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

    // M2/M6 baseline `renderClassSource` / `renderFieldSource` were
    // deleted on the B14 -> C2 cleanup once the dad/ pipeline took
    // over decompileClass.  Method-level rendering (renderMethodSource
    // and friends) is still wired into decompileMethod – a follow-up
    // task will route that through dad/ as well.

    /**
     * Method signature + body skeleton matching androguard's
     * {@code writer.py} formatting.  See class javadoc for what is
     * already faithful and what is still a placeholder.
     */
    private String renderMethodSource(MethodAnalysis ma, String simpleClassName) {
        StringBuilder sb = new StringBuilder();
        String name = ma.getName();
        boolean isCtor = "<init>".equals(name);
        boolean isClinit = "<clinit>".equals(name);

        // Strip "constructor" – androguard hides this implicit modifier.
        String access = ma.getAccessFlagsString();
        String visibleAccess = (access == null ? "" : access)
                .replace("constructor", "")
                .trim()
                .replaceAll("\\s+", " ");

        sb.append("    ");
        if (isClinit) {
            // androguard renders `<clinit>` as `static <ClassName>(...)`,
            // collapsing access flags into the leading "static" keyword.
            if (!visibleAccess.contains("static")) {
                sb.append("static ");
            } else {
                sb.append(visibleAccess).append(' ');
            }
            sb.append(simpleClassName);
        } else if (isCtor) {
            if (!visibleAccess.isEmpty()) sb.append(visibleAccess).append(' ');
            sb.append(simpleClassName);
        } else {
            if (!visibleAccess.isEmpty()) sb.append(visibleAccess).append(' ');
            sb.append(prettifyType(extractReturnType(ma.getDescriptor())))
              .append(' ').append(name);
        }

        // Parameter list: each "<type> p<reg>" where reg is the register
        // the param sits in (registers_size - ins_size + this-offset, +
        // wide types take two registers).
        sb.append('(');
        List<String> paramTypes = extractParamTypes(ma.getDescriptor());
        EncodedMethod m = ma.getMethod();
        DalvikCode code = m == null ? null : m.getCode();
        boolean isStatic = visibleAccess.contains("static") || isClinit;
        int paramReg;
        if (code != null) {
            paramReg = code.getRegistersSize() - code.getInsSize();
        } else {
            // Without code we still want to render the signature; assume
            // params live in registers starting at 0/1 like androguard
            // does for native / abstract methods.
            paramReg = 0;
        }
        if (!isStatic) paramReg += 1; // skip "this"

        for (int i = 0; i < paramTypes.size(); i++) {
            if (i > 0) sb.append(", ");
            String pt = paramTypes.get(i);
            sb.append(prettifyType(pt)).append(" p").append(paramReg);
            paramReg += isWideType(pt) ? 2 : 1;
        }
        sb.append(")\n");

        // Body
        sb.append("    {\n");
        sb.append(renderMethodBody(m, ma));
        sb.append("    }\n");
        return sb.toString();
    }

    /**
     * Body emission for a method (M2 stub).
     *
     * <p>Still on the legacy {@code decompileMethod} path – emits an
     * empty body for native/abstract methods and a single
     * {@code return;} for any method that contains a return-* opcode.
     * A follow-up task will route {@code decompileMethod} through the
     * dad/ pipeline alongside {@link #decompileClass}; until then this
     * remains as the method-level fallback.</p>
     */
    private static String renderMethodBody(EncodedMethod m, MethodAnalysis ma) {
        if (m == null || m.getCode() == null) {
            // Native / abstract: androguard emits an empty body.
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean sawReturn = false;
        for (Instruction ins : m.getInstructions()) {
            int op = ins.getOpValue();
            if (op >= 0x0e && op <= 0x11) {
                sawReturn = true;
                break;
            }
        }
        if (sawReturn) sb.append("        return;\n");
        return sb.toString();
    }

    // ---- type / signature helpers ----

    private static String stripTrailingSemicolon(String dexClassName) {
        if (dexClassName == null) return "";
        if (dexClassName.endsWith(";")) {
            return dexClassName.substring(0, dexClassName.length() - 1);
        }
        return dexClassName;
    }

    /**
     * Reproduce {@code androguard.decompiler.util.get_type}.  Used for
     * fields, parameters and return types – the path that strips the
     * {@code java.lang} prefix via Python's per-character {@code lstrip}.
     *
     * <p>Examples (matching upstream byte-for-byte, including the
     * upstream {@code lstrip} quirk):</p>
     *
     * <ul>
     *   <li>{@code I}                       → {@code int}</li>
     *   <li>{@code Ljava/lang/String;}     → {@code String}</li>
     *   <li>{@code Ljava/lang/Object;}     → {@code Object}</li>
     *   <li>{@code Ljava/util/List;}       → {@code java.util.List}</li>
     *   <li>{@code [I}                     → {@code int[]}</li>
     *   <li>{@code [[Ljava/lang/String;}   → {@code String[][]}</li>
     * </ul>
     */
    static String prettifyType(String descriptor) {
        if (descriptor == null || descriptor.isEmpty()) return "void";
        int arrayDepth = 0;
        int i = 0;
        while (i < descriptor.length() && descriptor.charAt(i) == '[') {
            arrayDepth++;
            i++;
        }
        String core = descriptor.substring(i);
        String pretty;
        switch (core) {
            case "V": pretty = "void"; break;
            case "Z": pretty = "boolean"; break;
            case "B": pretty = "byte"; break;
            case "S": pretty = "short"; break;
            case "C": pretty = "char"; break;
            case "I": pretty = "int"; break;
            case "J": pretty = "long"; break;
            case "F": pretty = "float"; break;
            case "D": pretty = "double"; break;
            default:
                if (core.startsWith("L") && core.endsWith(";")) {
                    String inner = core.substring(1, core.length() - 1);
                    if (inner.startsWith("java/lang")) {
                        // androguard does inner.lstrip("java/lang/") which
                        // strips any prefix character that appears in the
                        // set {j,a,v,/,l,n,g}.  Replicate the per-char
                        // behaviour exactly (including the buggy edge
                        // cases) so output stays byte-identical.
                        inner = lstripCharSet(inner, "java/lang/");
                    }
                    pretty = inner.replace('/', '.');
                } else {
                    pretty = core;
                }
        }
        StringBuilder sb = new StringBuilder(pretty);
        for (int d = 0; d < arrayDepth; d++) sb.append("[]");
        return sb.toString();
    }

    /**
     * Used for {@code extends} and {@code implements} clauses, which
     * bypass {@link #prettifyType}'s {@code lstrip} shortening – e.g.
     * {@code Ljava/lang/Exception;} appears as {@code java.lang.Exception},
     * not {@code Exception}.
     */
    private static String descriptorToDottedName(String descriptor) {
        if (descriptor == null || descriptor.isEmpty()) return "";
        int i = 0;
        while (i < descriptor.length() && descriptor.charAt(i) == '[') i++;
        String core = descriptor.substring(i);
        if (core.startsWith("L") && core.endsWith(";")) {
            return core.substring(1, core.length() - 1).replace('/', '.');
        }
        return core;
    }

    /**
     * Mirror of Python's {@code str.lstrip(chars)} – strip each leading
     * character that appears in {@code chars} (treated as a set).
     */
    private static String lstripCharSet(String s, String chars) {
        int idx = 0;
        while (idx < s.length() && chars.indexOf(s.charAt(idx)) >= 0) {
            idx++;
        }
        return s.substring(idx);
    }

    static String extractReturnType(String descriptor) {
        if (descriptor == null) return "V";
        int paren = descriptor.lastIndexOf(')');
        if (paren < 0 || paren + 1 >= descriptor.length()) return "V";
        return descriptor.substring(paren + 1).trim();
    }

    static List<String> extractParamTypes(String descriptor) {
        List<String> out = new ArrayList<>();
        if (descriptor == null) return out;
        int open = descriptor.indexOf('(');
        int close = descriptor.indexOf(')');
        if (open < 0 || close < 0 || close <= open + 1) return out;
        // Tolerate the spaced and unspaced forms used elsewhere in this
        // codebase.
        String params = descriptor.substring(open + 1, close).replace(" ", "");
        int i = 0;
        while (i < params.length()) {
            int start = i;
            while (i < params.length() && params.charAt(i) == '[') i++;
            if (i >= params.length()) break;
            char c = params.charAt(i);
            if (c == 'L') {
                int semi = params.indexOf(';', i);
                if (semi < 0) { i = params.length(); break; }
                i = semi + 1;
            } else {
                i++;
            }
            out.add(params.substring(start, i));
        }
        return out;
    }

    private static boolean isWideType(String descriptor) {
        return "J".equals(descriptor) || "D".equals(descriptor);
    }

    // filterClassModifiers was the M2 access-flag filter; deleted in
    // C2 cleanup along with renderClassSource.  Class header rendering
    // now lives in the dad/ writer.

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
