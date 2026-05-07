package com.jandroguard;

import com.jandroguard.core.apk.APK;
import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.ClassAnalysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.axml.AXMLParser;
import com.jandroguard.core.axml.ARSCParser;
import com.jandroguard.decompiler.dad.Decompiler;
import com.jandroguard.decompiler.dad.adapter.JandroClassDefItem;
import com.jandroguard.decompiler.dad.adapter.JandroMethodAnalysis;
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
     * <p>Routes through the {@code com.jandroguard.decompiler.dad}
     * pipeline alongside {@link #decompileClass} – the same
     * {@code DvMethod} code path the class-level decompile uses, so
     * per-method output matches the per-method slice of the
     * class-level golden corpus line-for-line.</p>
     *
     * @param method the method analysis object
     * @return Java source code string (never {@code null})
     */
    public String decompileMethod(MethodAnalysis method) {
        if (method == null) {
            return "";
        }
        try {
            return new Decompiler().getSourceMethod(
                    new JandroMethodAnalysis(method));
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
     * {@code dad.JSONWriter.get_ast()}.  Routes through the
     * {@code com.jandroguard.decompiler.dad} pipeline for the actual
     * AST construction (same {@code DvMethod} the source-level path
     * uses).</p>
     *
     * @param method the method analysis object
     * @return AST as a Map, or {@code null} when the method has no code body
     */
    public Map<String, Object> decompileMethodAST(MethodAnalysis method) {
        if (method == null || method.isExternal()) {
            return null;
        }
        // Native / abstract methods carry no code; Python returns no AST in
        // this case, so we surface that as null too.
        if (method.getMethod() == null || method.getMethod().getCode() == null) {
            return null;
        }
        try {
            return new Decompiler().getAstMethod(
                    new JandroMethodAnalysis(method));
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
            JandroClassDefItem adapter = new JandroClassDefItem(
                    classAnalysis.getVmClass(),
                    this.analysis
            );
            return new Decompiler().getSourceClass(adapter);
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

    // Decompilation helpers used to live here – method signature
    // rendering, type prettification, AST construction.  All of that
    // is now handled by the dad/ pipeline (DvMethod / Writer /
    // JSONWriter), routed through the public decompileMethod /
    // decompileMethodAST entry points above.

    @Override
    public String toString() {
        String name = apk != null ? getPackageName() : "DEX";
        return String.format("JandroGuard[%s, classes=%d, dexFiles=%d]",
                name, getClasses().size(), dexFiles.size());
    }
}
