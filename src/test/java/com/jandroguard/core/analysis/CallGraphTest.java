package com.jandroguard.core.analysis;

import com.jandroguard.JandroGuard;
import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the call graph API.
 * Ported from AndroGuard test_callgraph.py.
 */
@DisplayName("Call Graph Tests")
class CallGraphTest {

    private static Analysis dx;

    @BeforeAll
    static void setUpClass() throws IOException {
        JandroGuard jg = JandroGuard.fromAPK(
                Path.of("src/test/resources/data/APK/TestActivity.apk"));
        dx = jg.getAnalysis();
        dx.createXref();
    }

    private long countExternal(DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg) {
        return cg.vertexSet().stream().filter(MethodAnalysis::isExternal).count();
    }

    private long countInternal(DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg) {
        return cg.vertexSet().stream().filter(m -> !m.isExternal()).count();
    }

    @Test
    @DisplayName("Default call graph - total nodes and edges")
    void testCallgraphTotalNodesEdges() {
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph();

        int totalNodes = cg.vertexSet().size();
        long externalNodes = countExternal(cg);
        long internalNodes = countInternal(cg);

        // Ensure internal + external = total
        assertEquals(totalNodes, externalNodes + internalNodes);

        // Values match Python AndroGuard reference
        assertEquals(3600, totalNodes, "Total nodes");
        assertEquals(1000, externalNodes, "External nodes");
        assertEquals(2600, internalNodes, "Internal nodes");
        assertEquals(4490, cg.edgeSet().size(), "Total edges");
    }

    @Test
    @DisplayName("Call graph filtered by classname")
    void testCallgraphFilterClassname() {
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph(
                "Ltests/androguard/.*", ".*", ".*", ".*", false, List.of());

        assertEquals(165, cg.vertexSet().size(), "Total nodes");
        assertEquals(41, countExternal(cg), "External nodes");
        assertEquals(124, countInternal(cg), "Internal nodes");
        assertEquals(197, cg.edgeSet().size(), "Total edges");
    }

    @Test
    @DisplayName("Call graph filtered by methodname")
    void testCallgraphFilterMethodname() {
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph(
                ".*", "Test.*", ".*", ".*", false, List.of());

        assertEquals(36, cg.vertexSet().size(), "Total nodes");
        assertEquals(12, countExternal(cg), "External nodes");
        assertEquals(24, countInternal(cg), "Internal nodes");
        assertEquals(42, cg.edgeSet().size(), "Total edges");
    }

    @Test
    @DisplayName("Call graph filtered by descriptor")
    void testCallgraphFilterDescriptor() {
        // Java DEX descriptor format has no spaces between param types
        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph(
                ".*", ".*",
                "\\(LTestDefaultPackage;IILTestDefaultPackage\\$TestInnerClass;\\)V",
                ".*", false, List.of());

        assertEquals(2, cg.vertexSet().size(), "Total nodes");
        assertEquals(0, countExternal(cg), "External nodes");
        assertEquals(2, countInternal(cg), "Internal nodes");
        assertEquals(1, cg.edgeSet().size(), "Total edges");

        // Check the edge details
        DefaultEdge edge = cg.edgeSet().iterator().next();
        MethodAnalysis src = cg.getEdgeSource(edge);
        MethodAnalysis dst = cg.getEdgeTarget(edge);

        assertEquals("LTestDefaultPackage$TestInnerClass;", src.getClassName());
        assertEquals("<init>", src.getName());

        assertEquals("LTestDefaultPackage$TestInnerClass;", dst.getClassName());
        assertEquals("<init>", dst.getName());
    }
}
