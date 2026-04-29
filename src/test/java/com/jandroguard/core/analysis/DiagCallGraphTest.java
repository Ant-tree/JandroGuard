package com.jandroguard.core.analysis;

import com.jandroguard.JandroGuard;
import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

public class DiagCallGraphTest {

    @Test
    void diagnose() throws Exception {
        JandroGuard jg = JandroGuard.fromAPK(
                Path.of("src/test/resources/data/APK/TestActivity.apk"));
        Analysis dx = jg.getAnalysis();
        // fromAPK already runs createXref() (matches Python's AnalyzeAPK);
        // calling it again is a no-op thanks to the idempotency guard.
        dx.createXref();

        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg = dx.getCallGraph();
        int totalEdges = cg.edgeSet().size();
        System.out.println("Vertices: " + cg.vertexSet().size());
        System.out.println("Edges: " + totalEdges);

        // Surface duplicate vertices (same full_name) so any future
        // descriptor-format mismatch is immediately visible.
        Map<String, List<MethodAnalysis>> byName = new HashMap<>();
        for (MethodAnalysis m : cg.vertexSet()) {
            byName.computeIfAbsent(m.getFullName(), k -> new ArrayList<>()).add(m);
        }
        List<String> duplicates = new ArrayList<>();
        for (Map.Entry<String, List<MethodAnalysis>> e : byName.entrySet()) {
            if (e.getValue().size() > 1) {
                duplicates.add(e.getKey() + " (count=" + e.getValue().size() + ")");
            }
        }

        // Dump every edge in a stable order so we can diff against
        // Python's androguard reference output.
        List<String> edgeList = new ArrayList<>();
        for (DefaultEdge edge : cg.edgeSet()) {
            MethodAnalysis src = cg.getEdgeSource(edge);
            MethodAnalysis tgt = cg.getEdgeTarget(edge);
            edgeList.add(src.getFullName() + " -> " + tgt.getFullName());
        }
        Collections.sort(edgeList);
        java.nio.file.Files.write(
                Path.of("/tmp/java_callgraph_edges.txt"), edgeList);

        // Reference values come from running `dx.get_call_graph()` against
        // the same APK with the upstream Python AndroGuard.  Once the call
        // graph implementations match, this assertion passes; until then
        // the failure message points at the dump file for diffing.
        assertTrue(duplicates.isEmpty(),
                "Duplicate vertices by full_name: " + duplicates);
        assertEquals(4490, totalEdges,
                "Edge count diverges from Python reference; see /tmp/java_callgraph_edges.txt");
    }
}
