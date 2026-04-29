package com.jandroguard.export;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.jgrapht.graph.DefaultEdge;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit-level checks for the {@link CallGraphExporter} output, focused on
 * the subset of androguard's GML format that downstream tooling actually
 * relies on.
 */
@DisplayName("CallGraphExporter")
class CallGraphExporterTest {

    private static final Path TEST_ACTIVITY =
            Path.of("src/test/resources/data/APK/TestActivity.apk");

    @Test
    @DisplayName("GML output for TestActivity reproduces androguard's labels")
    void gmlLabelsMatchAndroguard(@TempDir Path tmp) throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(TEST_ACTIVITY);
        Analysis dx = jg.getAnalysis();
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph();

        Set<String> entryPoints = jg.getDefaultEntryPointClasses();
        StringWriter sw = new StringWriter();
        new CallGraphExporter(entryPoints).export(cg, sw, CallGraphExporter.Format.GML);
        String body = sw.toString();

        // Spot-check a known internal method, including its access-flag and
        // offset suffix (the offset value itself is parser-dependent so we
        // only assert structural shape, not the exact hex digits).
        assertTrue(
                body.contains("Ltests/androguard/"),
                "Expected a TestActivity-style class label in GML");
        assertTrue(body.contains("[access_flags="),
                "Internal-method labels should retain the access_flags suffix");
        assertTrue(body.contains(" @ 0x"),
                "Internal-method labels should retain the offset suffix");

        // External methods (Java SDK, Android framework) should NOT carry
        // the access_flags / offset suffix because androguard omits them.
        // We verify by spotting a label that ends right after the
        // descriptor for a known external call (Object.<init>).  The label
        // form is: Ljava/lang/Object;-><init>()V
        assertTrue(body.contains("Ljava/lang/Object;-><init>()V"),
                "External-method label should look like androguard's");
    }

    @Test
    @DisplayName("entrypoint=1 set when class is in the entry-point list")
    void entryPointsLightUp(@TempDir Path tmp) throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(TEST_ACTIVITY);
        Analysis dx = jg.getAnalysis();
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph();

        // Pick a class we know is in TestActivity.apk and use only that as
        // the synthetic entry-point set.  Activities live in DEX form as
        // L<package>/<Class>; .
        String knownActivity = "Ltests/androguard/TestActivity;";
        Set<String> entry = new HashSet<>(Collections.singleton(knownActivity));

        StringWriter sw = new StringWriter();
        new CallGraphExporter(entry).export(cg, sw, CallGraphExporter.Format.GML);
        String body = sw.toString();

        // We expect at least one node to claim entrypoint=1.  GML uses
        // `entrypoint 1` (no quotes around integer values).
        assertTrue(body.contains("entrypoint 1"),
                "Expected entrypoint=1 for at least one node in: " + knownActivity);
    }

    @Test
    @DisplayName("GraphML and DOT outputs are well-formed and non-empty")
    void otherFormatsRoundTrip(@TempDir Path tmp) throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(TEST_ACTIVITY);
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = jg.getAnalysis().getCallGraph();

        for (CallGraphExporter.Format f : CallGraphExporter.Format.values()) {
            Path out = tmp.resolve("cg." + f.token());
            new CallGraphExporter().export(cg, out, f);
            long size = Files.size(out);
            assertTrue(size > 0, f + " should produce a non-empty file");
            String body = Files.readString(out, StandardCharsets.UTF_8);
            switch (f) {
                case GRAPHML:
                    assertTrue(body.contains("graphml"), "GraphML namespace missing");
                    break;
                case GEXF:
                    assertTrue(body.contains("gexf"), "GEXF root element missing");
                    break;
                case DOT:
                    assertTrue(body.contains("digraph"), "DOT digraph block missing");
                    break;
                case GML:
                    assertTrue(body.contains("graph"), "GML graph block missing");
                    break;
            }
        }
    }
}
