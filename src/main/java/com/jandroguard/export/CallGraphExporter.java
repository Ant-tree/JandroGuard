package com.jandroguard.export;

import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.util.DescriptorUtil;

import org.jgrapht.Graph;
import org.jgrapht.nio.Attribute;
import org.jgrapht.nio.AttributeType;
import org.jgrapht.nio.DefaultAttribute;
import org.jgrapht.nio.GraphExporter;
import org.jgrapht.nio.dot.DOTExporter;
import org.jgrapht.nio.gexf.GEXFAttributeType;
import org.jgrapht.nio.gexf.GEXFExporter;
import org.jgrapht.nio.graphml.GraphMLExporter;
import org.jgrapht.graph.DefaultEdge;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Serialises a {@code MethodAnalysis} call graph to one of the file
 * formats supported by androguard's {@code androguard cg} CLI.
 *
 * <p>The output node attributes match upstream byte-for-byte (see the
 * GML produced by {@code androguard cg <apk> -o cg.gml --output-type gml})
 * so a graph round-tripped through JandroGuard is interchangeable with one
 * produced by the Python tool:</p>
 *
 * <pre>
 * node [
 *   id 0
 *   label "Lcom/example/Foo;-&gt;bar(I I)V [access_flags=public] @ 0x100"
 *   external 0
 *   entrypoint 0
 *   methodname "bar"
 *   descriptor "(I I)V"
 *   accessflags "public"
 *   classname "Lcom/example/Foo;"
 * ]
 * </pre>
 *
 * <p>Three things to keep in mind:</p>
 *
 * <ul>
 *   <li>Descriptors use androguard's space-separated form
 *       (e.g. {@code (I Landroid/view/MenuItem;)Z}), built with
 *       {@link DescriptorUtil#spacedDescriptor(String)}.</li>
 *   <li>Internal-method labels carry {@code [access_flags=…] @ 0x<offset>}
 *       suffixes; external methods do not (matching androguard).</li>
 *   <li>{@code entrypoint} is set when the method's class is in the entry
 *       point list — typically the union of an APK's activities, services,
 *       receivers and providers.</li>
 * </ul>
 */
public final class CallGraphExporter {

    /**
     * Output formats supported, mirroring androguard's
     * {@code write_methods} dict.
     */
    public enum Format {
        GML("gml"),
        GRAPHML("graphml"),
        GEXF("gexf"),
        DOT("dot");

        private final String token;

        Format(String token) { this.token = token; }

        /** The lowercase token a CLI user would type. */
        public String token() { return token; }

        /** Parse a {@code --output-type} value or filename extension. */
        public static Format fromToken(String token) {
            if (token == null) return GML;
            String t = token.toLowerCase(Locale.ROOT);
            for (Format f : values()) if (f.token.equals(t)) return f;
            throw new IllegalArgumentException(
                    "Unknown call-graph output format: " + token
                    + " (expected one of: gml, graphml, gexf, dot)");
        }

        /** Best-effort guess from a filename suffix; defaults to GML. */
        public static Format fromFilename(String filename) {
            int dot = filename.lastIndexOf('.');
            if (dot < 0 || dot >= filename.length() - 1) return GML;
            try {
                return fromToken(filename.substring(dot + 1));
            } catch (IllegalArgumentException ignored) {
                return GML;
            }
        }
    }

    private final Set<String> entryPointClasses;

    /**
     * Sort vertices by (className, name, descriptor) before assigning
     * GML node ids.  Off by default so the output retains androguard's
     * "first-encountered" ordering; flip on for deterministic, diff-
     * friendly output that does not depend on iteration internals.
     */
    private boolean canonicalOrder = false;

    /**
     * @param entryPointClasses class names (in DEX descriptor form, i.e.
     *                          {@code Lcom/example/Foo;}) that should be
     *                          flagged as entry points in the output.  May
     *                          be {@code null} or empty.
     */
    public CallGraphExporter(Set<String> entryPointClasses) {
        this.entryPointClasses = entryPointClasses == null
                ? Collections.emptySet()
                : new TreeSet<>(entryPointClasses);
    }

    public CallGraphExporter() {
        this(Collections.emptySet());
    }

    /**
     * When {@code true}, GML output sorts vertices by their canonical
     * key {@code (className, name, descriptor)} before numbering them.
     * Two graphs with the same set of nodes/edges then produce
     * byte-identical GML regardless of internal iteration order.
     */
    public CallGraphExporter withCanonicalOrder(boolean enabled) {
        this.canonicalOrder = enabled;
        return this;
    }

    /** Write the graph to {@code path} using the requested format. */
    public void export(Graph<MethodAnalysis, DefaultEdge> graph,
                       Path path,
                       Format format) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent() == null
                ? path.toAbsolutePath()
                : path.toAbsolutePath().getParent());
        try (Writer w = new OutputStreamWriter(
                Files.newOutputStream(path), StandardCharsets.UTF_8)) {
            export(graph, w, format);
        }
    }

    /** Write the graph to a caller-supplied writer. */
    public void export(Graph<MethodAnalysis, DefaultEdge> graph,
                       Writer writer,
                       Format format) {
        if (format == Format.GML) {
            // GML goes through the hand-rolled writer so the output
            // matches `androguard cg` byte-for-byte.  See writeGml().
            try {
                writeGml(graph, writer);
            } catch (IOException e) {
                throw new RuntimeException("Failed to write GML", e);
            }
            return;
        }
        GraphExporter<MethodAnalysis, DefaultEdge> exporter = buildExporter(format);
        exporter.exportGraph(graph, writer);
    }

    // ----- format wiring -----------------------------------------------------

    private GraphExporter<MethodAnalysis, DefaultEdge> buildExporter(Format format) {
        switch (format) {
            case GRAPHML: return buildGraphMLExporter();
            case GEXF:    return buildGexfExporter();
            case DOT:     return buildDotExporter();
            case GML:
                throw new IllegalStateException(
                        "GML uses the hand-rolled writer in export(); see writeGml()");
            default:
                throw new IllegalArgumentException("Unsupported format: " + format);
        }
    }

    /**
     * Custom GML serialiser that mimics networkx's {@code write_gml} +
     * {@code androguard cg} output exactly: no header, two-space
     * indentation, node IDs starting at 0, and the same key order
     * (id, label, external, entrypoint, methodname, descriptor,
     * accessflags, classname).  JGraphT's bundled {@code GmlExporter}
     * stamps a {@code Creator "JGraphT GML Exporter"} preamble, uses
     * tab indentation and 1-based ids, none of which are configurable
     * in 1.5.2 – so we own this branch instead.
     */
    private void writeGml(Graph<MethodAnalysis, DefaultEdge> graph,
                          Writer w) throws IOException {
        // Order in which we emit vertices = order in which we hand out
        // numeric ids.  By default we follow JGraphT's vertexSet order,
        // which for a call graph mirrors androguard's "first-encountered"
        // discovery order.  When canonicalOrder is on we sort by
        // (className, name, descriptor) so the output is deterministic
        // and trivially diffable across implementations.
        java.util.List<MethodAnalysis> ordered =
                new java.util.ArrayList<>(graph.vertexSet());
        if (canonicalOrder) {
            ordered.sort((a, b) -> {
                int n = nullSafeCompare(a.getClassName(), b.getClassName());
                if (n != 0) return n;
                n = nullSafeCompare(a.getName(), b.getName());
                if (n != 0) return n;
                return nullSafeCompare(
                        DescriptorUtil.spacedDescriptor(a.getDescriptor()),
                        DescriptorUtil.spacedDescriptor(b.getDescriptor()));
            });
        }
        Map<MethodAnalysis, Integer> ids = new java.util.IdentityHashMap<>();
        int next = 0;
        for (MethodAnalysis m : ordered) {
            ids.put(m, next++);
        }

        w.write("graph [\n");
        w.write("  directed 1\n");
        for (MethodAnalysis m : ordered) {
            w.write("  node [\n");
            w.write("    id ");
            w.write(Integer.toString(ids.get(m)));
            w.write('\n');
            writeStringAttr(w, "label", vertexLabel(m));
            writeIntAttr(w, "external", m.isExternal() ? 1 : 0);
            int entry = entryPointClasses.contains(m.getClassName()) ? 1 : 0;
            writeIntAttr(w, "entrypoint", entry);
            writeStringAttr(w, "methodname", orEmpty(m.getName()));
            writeStringAttr(w, "descriptor",
                    orEmpty(DescriptorUtil.spacedDescriptor(m.getDescriptor())));
            writeStringAttr(w, "accessflags", orEmpty(m.getAccessFlagsString()));
            writeStringAttr(w, "classname", orEmpty(m.getClassName()));
            w.write("  ]\n");
        }
        // Edge emission order: sort by (source-id, target-id) when in
        // canonical mode so the file is fully deterministic; otherwise
        // keep JGraphT's iteration order (matches androguard's
        // "iterate sources then xrefs" pattern).
        java.util.List<DefaultEdge> edges = new java.util.ArrayList<>(graph.edgeSet());
        if (canonicalOrder) {
            edges.sort((a, b) -> {
                int sa = ids.get(graph.getEdgeSource(a));
                int sb = ids.get(graph.getEdgeSource(b));
                if (sa != sb) return Integer.compare(sa, sb);
                int ta = ids.get(graph.getEdgeTarget(a));
                int tb = ids.get(graph.getEdgeTarget(b));
                return Integer.compare(ta, tb);
            });
        }
        for (DefaultEdge e : edges) {
            int src = ids.get(graph.getEdgeSource(e));
            int tgt = ids.get(graph.getEdgeTarget(e));
            w.write("  edge [\n");
            w.write("    source ");
            w.write(Integer.toString(src));
            w.write('\n');
            w.write("    target ");
            w.write(Integer.toString(tgt));
            w.write('\n');
            w.write("  ]\n");
        }
        w.write("]\n");
    }

    private static void writeStringAttr(Writer w, String key, String value) throws IOException {
        w.write("    ");
        w.write(key);
        w.write(' ');
        w.write('"');
        // GML strings are double-quoted; networkx escapes embedded
        // quotes as &quot; and leaves <>& alone.  We do the same so a
        // diff against `androguard cg` stays clean.
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"') w.write("&quot;");
            else if (c == '&') w.write("&amp;");
            else w.write(c);
        }
        w.write('"');
        w.write('\n');
    }

    private static void writeIntAttr(Writer w, String key, int value) throws IOException {
        w.write("    ");
        w.write(key);
        w.write(' ');
        w.write(Integer.toString(value));
        w.write('\n');
    }

    private GraphMLExporter<MethodAnalysis, DefaultEdge> buildGraphMLExporter() {
        GraphMLExporter<MethodAnalysis, DefaultEdge> e = new GraphMLExporter<>();
        e.setVertexIdProvider(this::vertexIdString);
        registerNodeAttributesGraphML(e);
        e.setVertexAttributeProvider(this::vertexAttributes);
        return e;
    }

    private GEXFExporter<MethodAnalysis, DefaultEdge> buildGexfExporter() {
        GEXFExporter<MethodAnalysis, DefaultEdge> e = new GEXFExporter<>();
        // GEXFExporter.Parameter in jgrapht-io 1.5.2 only covers
        // EXPORT_EDGE_LABELS / EXPORT_EDGE_TYPES / EXPORT_EDGE_WEIGHTS /
        // EXPORT_META – there is no EXPORT_LABELS knob.  Vertex labels
        // are controlled via the registered attributes below instead.
        e.setVertexIdProvider(this::vertexIdString);
        e.setVertexAttributeProvider(this::vertexAttributes);
        registerNodeAttributesGEXF(e);
        return e;
    }

    private DOTExporter<MethodAnalysis, DefaultEdge> buildDotExporter() {
        DOTExporter<MethodAnalysis, DefaultEdge> e = new DOTExporter<>();
        e.setVertexIdProvider(m -> "n" + Integer.toHexString(System.identityHashCode(m)));
        e.setVertexAttributeProvider(this::vertexAttributes);
        return e;
    }

    private void registerNodeAttributesGraphML(GraphMLExporter<MethodAnalysis, DefaultEdge> e) {
        e.registerAttribute("external", GraphMLExporter.AttributeCategory.NODE, AttributeType.INT);
        e.registerAttribute("entrypoint", GraphMLExporter.AttributeCategory.NODE, AttributeType.INT);
        e.registerAttribute("methodname", GraphMLExporter.AttributeCategory.NODE, AttributeType.STRING);
        e.registerAttribute("descriptor", GraphMLExporter.AttributeCategory.NODE, AttributeType.STRING);
        e.registerAttribute("accessflags", GraphMLExporter.AttributeCategory.NODE, AttributeType.STRING);
        e.registerAttribute("classname", GraphMLExporter.AttributeCategory.NODE, AttributeType.STRING);
    }

    private void registerNodeAttributesGEXF(GEXFExporter<MethodAnalysis, DefaultEdge> e) {
        // GEXFExporter has its own type enum (GEXFAttributeType) – the
        // generic org.jgrapht.nio.AttributeType is rejected at compile
        // time, hence the slightly different vocabulary below.
        e.registerAttribute("external", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.INTEGER);
        e.registerAttribute("entrypoint", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.INTEGER);
        e.registerAttribute("methodname", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.STRING);
        e.registerAttribute("descriptor", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.STRING);
        e.registerAttribute("accessflags", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.STRING);
        e.registerAttribute("classname", GEXFExporter.AttributeCategory.NODE,
                GEXFAttributeType.STRING);
    }

    // ----- per-vertex content ------------------------------------------------

    private String vertexIdString(MethodAnalysis m) {
        // GmlExporter coerces unique ids to integers internally, so the
        // string content is only used as a fallback for formats that take
        // strings.  We keep it stable across runs by using full-name.
        return pythonFullName(m);
    }

    private String vertexLabel(MethodAnalysis m) {
        String spaced = DescriptorUtil.spacedDescriptor(m.getDescriptor());
        StringBuilder sb = new StringBuilder();
        sb.append(m.getClassName()).append("->").append(m.getName()).append(spaced);
        if (!m.isExternal()) {
            sb.append(" [access_flags=").append(orEmpty(m.getAccessFlagsString())).append("]");
            EncodedMethod em = m.getMethod();
            int codeOff = (em != null) ? em.getCodeOff() : 0;
            sb.append(" @ 0x").append(Integer.toHexString(codeOff));
        }
        return sb.toString();
    }

    /**
     * Per-vertex attribute set written out by every supported format.
     * The keys (and types) match androguard's GML output:
     * {@code label / external / entrypoint / methodname / descriptor /
     * accessflags / classname}.
     */
    private Map<String, Attribute> vertexAttributes(MethodAnalysis m) {
        Map<String, Attribute> attrs = new LinkedHashMap<>();
        attrs.put("label", DefaultAttribute.createAttribute(vertexLabel(m)));
        attrs.put("external", DefaultAttribute.createAttribute(m.isExternal() ? 1 : 0));
        boolean entry = entryPointClasses.contains(m.getClassName());
        attrs.put("entrypoint", DefaultAttribute.createAttribute(entry ? 1 : 0));
        attrs.put("methodname", DefaultAttribute.createAttribute(orEmpty(m.getName())));
        attrs.put("descriptor", DefaultAttribute.createAttribute(
                orEmpty(DescriptorUtil.spacedDescriptor(m.getDescriptor()))));
        attrs.put("accessflags", DefaultAttribute.createAttribute(orEmpty(m.getAccessFlagsString())));
        attrs.put("classname", DefaultAttribute.createAttribute(orEmpty(m.getClassName())));
        return attrs;
    }

    private static String pythonFullName(MethodAnalysis m) {
        return m.getClassName() + " " + m.getName() + " "
                + DescriptorUtil.spacedDescriptor(m.getDescriptor());
    }

    private static String orEmpty(String s) { return s == null ? "" : s; }

    private static int nullSafeCompare(String a, String b) {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    }
}
