package com.jandroguard.decompiler.graph;

import com.jandroguard.decompiler.node.Node;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Comprehensive test suite for graph algorithms: dominators and reverse post-order (RPO) numbering.
 * Tests use various graph structures to validate the correctness of the Lengauer-Tarjan algorithm
 * for dominator computation and the RPO numbering algorithm.
 */
@DisplayName("Graph Algorithm Tests")
class GraphAlgorithmTest {

    /** Result holder for createGraph helper. */
    private static class GraphAndNodes {
        final Graph graph;
        final Map<String, Node> nodeMap;
        GraphAndNodes(Graph graph, Map<String, Node> nodeMap) {
            this.graph = graph;
            this.nodeMap = nodeMap;
        }
    }

    /**
     * Helper method to create a graph from edge definitions and set the entry node.
     */
    private GraphAndNodes createGraph(Map<String, List<String>> edges, String entryName) {
        Graph graph = new Graph();
        Map<String, Node> nodeMap = new LinkedHashMap<>();

        // Create all nodes
        for (String nodeName : edges.keySet()) {
            if (!nodeMap.containsKey(nodeName)) {
                Node node = new Node(nodeName);
                nodeMap.put(nodeName, node);
                graph.addNode(node);
            }
            for (String successor : edges.getOrDefault(nodeName, Collections.emptyList())) {
                if (!nodeMap.containsKey(successor)) {
                    Node node = new Node(successor);
                    nodeMap.put(successor, node);
                    graph.addNode(node);
                }
            }
        }

        // Add edges
        for (Map.Entry<String, List<String>> entry : edges.entrySet()) {
            Node from = nodeMap.get(entry.getKey());
            for (String toName : entry.getValue()) {
                graph.addEdge(from, nodeMap.get(toName));
            }
        }

        graph.setEntry(nodeMap.get(entryName));
        return new GraphAndNodes(graph, nodeMap);
    }

    /**
     * Helper method to convert dominator result from nodes to node names for easier assertion.
     */
    private Map<String, String> domToString(Map<Node, Node> domResult) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<Node, Node> entry : domResult.entrySet()) {
            String domName = entry.getValue() != null ? entry.getValue().getName() : null;
            result.put(entry.getKey().getName(), domName);
        }
        return result;
    }

    /**
     * Nested test class for immediate dominator computation tests.
     */
    @Nested
    @DisplayName("Immediate Dominator Tests")
    class DominatorTests {

        @Test
        @DisplayName("Test 1: Tarjan Graph")
        void testTarjanGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "b", "c"));
            edges.put("a", Collections.singletonList("d"));
            edges.put("b", Arrays.asList("a", "d", "e"));
            edges.put("c", Arrays.asList("f", "g"));
            edges.put("d", Collections.singletonList("l"));
            edges.put("e", Collections.singletonList("h"));
            edges.put("f", Collections.singletonList("i"));
            edges.put("g", Arrays.asList("i", "j"));
            edges.put("h", Arrays.asList("e", "k"));
            edges.put("i", Collections.singletonList("k"));
            edges.put("j", Collections.singletonList("i"));
            edges.put("k", Arrays.asList("i", "r"));
            edges.put("l", Collections.singletonList("h"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("a", "r");
            expected.put("b", "r");
            expected.put("c", "r");
            expected.put("d", "r");
            expected.put("e", "r");
            expected.put("f", "c");
            expected.put("g", "c");
            expected.put("h", "r");
            expected.put("i", "r");
            expected.put("j", "g");
            expected.put("k", "r");
            expected.put("l", "d");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 2: First Graph")
        void testFirstGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w1", "x1", "z5"));
            edges.put("w1", Collections.singletonList("w2"));
            edges.put("w2", Collections.singletonList("w3"));
            edges.put("w3", Collections.singletonList("w4"));
            edges.put("w4", Collections.singletonList("w5"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Collections.singletonList("x3"));
            edges.put("x3", Collections.singletonList("x4"));
            edges.put("x4", Collections.singletonList("x5"));
            edges.put("x5", Collections.singletonList("y1"));
            edges.put("y1", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y2"));
            edges.put("y2", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y3"));
            edges.put("y3", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y4"));
            edges.put("y4", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y5"));
            edges.put("y5", Arrays.asList("w1", "w2", "w3", "w4", "w5", "z1"));
            edges.put("z1", Collections.singletonList("z2"));
            edges.put("z2", Arrays.asList("z1", "z3"));
            edges.put("z3", Arrays.asList("z2", "z4"));
            edges.put("z4", Arrays.asList("z3", "z5"));
            edges.put("z5", Collections.singletonList("z4"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("w1", "r");
            expected.put("w2", "r");
            expected.put("w3", "r");
            expected.put("w4", "r");
            expected.put("w5", "r");
            expected.put("x1", "r");
            expected.put("x2", "x1");
            expected.put("x3", "x2");
            expected.put("x4", "x3");
            expected.put("x5", "x4");
            expected.put("y1", "x5");
            expected.put("y2", "y1");
            expected.put("y3", "y2");
            expected.put("y4", "y3");
            expected.put("y5", "y4");
            expected.put("z1", "r");
            expected.put("z2", "r");
            expected.put("z3", "r");
            expected.put("z4", "r");
            expected.put("z5", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 3: Second Graph")
        void testSecondGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("y1", "x12"));
            edges.put("y1", Arrays.asList("y2", "x11"));
            edges.put("y2", Collections.singletonList("x21"));
            edges.put("x11", Arrays.asList("x12", "x22"));
            edges.put("x12", Collections.singletonList("x11"));
            edges.put("x21", Collections.singletonList("x22"));
            edges.put("x22", Collections.singletonList("x21"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("y1", "r");
            expected.put("y2", "y1");
            expected.put("x11", "r");
            expected.put("x12", "r");
            expected.put("x21", "r");
            expected.put("x22", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 4: Third Graph")
        void testThirdGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w", "y1"));
            edges.put("w", Arrays.asList("x1", "x2"));
            edges.put("y1", Collections.singletonList("y2"));
            edges.put("y2", Collections.singletonList("x2"));
            edges.put("x2", Collections.singletonList("x1"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("w", "r");
            expected.put("x1", "r");
            expected.put("y1", "r");
            expected.put("y2", "y1");
            expected.put("x2", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 5: Fourth Graph")
        void testFourthGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("x1", "y1", "y2"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Arrays.asList("y1", "y2"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("x1", "r");
            expected.put("x2", "x1");
            expected.put("y1", "r");
            expected.put("y2", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 6: Fifth Graph")
        void testFifthGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "i"));
            edges.put("a", Arrays.asList("b", "c"));
            edges.put("b", Arrays.asList("c", "e", "g"));
            edges.put("c", Collections.singletonList("d"));
            edges.put("d", Collections.singletonList("i"));
            edges.put("e", Arrays.asList("c", "f"));
            edges.put("f", Collections.singletonList("i"));
            edges.put("g", Collections.singletonList("h"));
            edges.put("h", Arrays.asList("d", "f", "i"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("a", "r");
            expected.put("b", "a");
            expected.put("c", "a");
            expected.put("d", "a");
            expected.put("e", "b");
            expected.put("f", "b");
            expected.put("g", "b");
            expected.put("h", "g");
            expected.put("i", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 7: Linear Vit Graph")
        void testLinearVitGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w", "y"));
            edges.put("w", Collections.singletonList("x1"));
            edges.put("y", Collections.singletonList("x7"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Arrays.asList("x1", "x3"));
            edges.put("x3", Arrays.asList("x2", "x4"));
            edges.put("x4", Arrays.asList("x3", "x5"));
            edges.put("x5", Arrays.asList("x4", "x6"));
            edges.put("x6", Arrays.asList("x5", "x7"));
            edges.put("x7", Collections.singletonList("x6"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("w", "r");
            expected.put("y", "r");
            expected.put("x1", "r");
            expected.put("x2", "r");
            expected.put("x3", "r");
            expected.put("x4", "r");
            expected.put("x5", "r");
            expected.put("x6", "r");
            expected.put("x7", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 8: Cross Graph")
        void testCrossGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "d"));
            edges.put("a", Collections.singletonList("b"));
            edges.put("b", Collections.singletonList("c"));
            edges.put("c", Arrays.asList("a", "d", "g"));
            edges.put("d", Collections.singletonList("e"));
            edges.put("e", Collections.singletonList("f"));
            edges.put("f", Arrays.asList("a", "d", "g"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("r", null);
            expected.put("a", "r");
            expected.put("b", "a");
            expected.put("c", "b");
            expected.put("d", "r");
            expected.put("e", "d");
            expected.put("f", "e");
            expected.put("g", "r");

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("Test 9: TVerify Graph")
        void testTVerifyGraph() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("n1", Arrays.asList("n2", "n8"));
            edges.put("n2", Collections.singletonList("n3"));
            edges.put("n3", Arrays.asList("n4", "n8", "n9"));
            edges.put("n4", Arrays.asList("n3", "n5", "n6", "n7"));
            edges.put("n5", Collections.singletonList("n4"));
            edges.put("n6", Collections.singletonList("n5"));
            edges.put("n7", Collections.singletonList("n6"));
            edges.put("n8", Arrays.asList("n9", "n12"));
            edges.put("n9", Arrays.asList("n10", "n11", "n12"));
            edges.put("n10", Collections.singletonList("n11"));
            edges.put("n11", Collections.singletonList("n7"));
            edges.put("n12", Collections.singletonList("n10"));

            GraphAndNodes gn = createGraph(edges, "n1");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;

            Map<Node, Node> dominators = graph.immediateDominators();
            Map<String, String> result = domToString(dominators);

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("n1", null);
            expected.put("n2", "n1");
            expected.put("n3", "n1");
            expected.put("n4", "n1");
            expected.put("n5", "n1");
            expected.put("n6", "n1");
            expected.put("n7", "n1");
            expected.put("n8", "n1");
            expected.put("n9", "n1");
            expected.put("n10", "n1");
            expected.put("n11", "n1");
            expected.put("n12", "n1");

            assertEquals(expected, result);
        }
    }

    /**
     * Nested test class for reverse post-order (RPO) numbering tests.
     */
    @Nested
    @DisplayName("Reverse Post-Order Numbering Tests")
    class RpoTests {

        @Test
        @DisplayName("Test 1: Tarjan Graph")
        void testTarjanGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "b", "c"));
            edges.put("a", Collections.singletonList("d"));
            edges.put("b", Arrays.asList("a", "d", "e"));
            edges.put("c", Arrays.asList("f", "g"));
            edges.put("d", Collections.singletonList("l"));
            edges.put("e", Collections.singletonList("h"));
            edges.put("f", Collections.singletonList("i"));
            edges.put("g", Arrays.asList("i", "j"));
            edges.put("h", Arrays.asList("e", "k"));
            edges.put("i", Collections.singletonList("k"));
            edges.put("j", Collections.singletonList("i"));
            edges.put("k", Arrays.asList("i", "r"));
            edges.put("l", Collections.singletonList("h"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("a", 7);
            expected.put("b", 6);
            expected.put("c", 2);
            expected.put("d", 8);
            expected.put("e", 13);
            expected.put("f", 5);
            expected.put("g", 3);
            expected.put("h", 10);
            expected.put("i", 12);
            expected.put("j", 4);
            expected.put("k", 11);
            expected.put("l", 9);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 2: First Graph")
        void testFirstGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w1", "x1", "z5"));
            edges.put("w1", Collections.singletonList("w2"));
            edges.put("w2", Collections.singletonList("w3"));
            edges.put("w3", Collections.singletonList("w4"));
            edges.put("w4", Collections.singletonList("w5"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Collections.singletonList("x3"));
            edges.put("x3", Collections.singletonList("x4"));
            edges.put("x4", Collections.singletonList("x5"));
            edges.put("x5", Collections.singletonList("y1"));
            edges.put("y1", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y2"));
            edges.put("y2", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y3"));
            edges.put("y3", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y4"));
            edges.put("y4", Arrays.asList("w1", "w2", "w3", "w4", "w5", "y5"));
            edges.put("y5", Arrays.asList("w1", "w2", "w3", "w4", "w5", "z1"));
            edges.put("z1", Collections.singletonList("z2"));
            edges.put("z2", Arrays.asList("z1", "z3"));
            edges.put("z3", Arrays.asList("z2", "z4"));
            edges.put("z4", Arrays.asList("z3", "z5"));
            edges.put("z5", Collections.singletonList("z4"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("x1", 2);
            expected.put("x2", 3);
            expected.put("x3", 4);
            expected.put("x4", 5);
            expected.put("x5", 6);
            expected.put("w1", 17);
            expected.put("w2", 18);
            expected.put("w3", 19);
            expected.put("w4", 20);
            expected.put("w5", 21);
            expected.put("y1", 7);
            expected.put("y2", 8);
            expected.put("y3", 9);
            expected.put("y4", 10);
            expected.put("y5", 11);
            expected.put("z1", 12);
            expected.put("z2", 13);
            expected.put("z3", 14);
            expected.put("z4", 15);
            expected.put("z5", 16);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 3: Second Graph")
        void testSecondGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("y1", "x12"));
            edges.put("y1", Arrays.asList("y2", "x11"));
            edges.put("y2", Collections.singletonList("x21"));
            edges.put("x11", Arrays.asList("x12", "x22"));
            edges.put("x12", Collections.singletonList("x11"));
            edges.put("x21", Collections.singletonList("x22"));
            edges.put("x22", Collections.singletonList("x21"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("x11", 3);
            expected.put("x12", 4);
            expected.put("x21", 6);
            expected.put("x22", 7);
            expected.put("y1", 2);
            expected.put("y2", 5);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 4: Third Graph")
        void testThirdGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w", "y1"));
            edges.put("w", Arrays.asList("x1", "x2"));
            edges.put("y1", Collections.singletonList("y2"));
            edges.put("y2", Collections.singletonList("x2"));
            edges.put("x2", Collections.singletonList("x1"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("w", 4);
            expected.put("x1", 6);
            expected.put("x2", 5);
            expected.put("y1", 2);
            expected.put("y2", 3);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 5: Fourth Graph")
        void testFourthGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("x1", "y1", "y2"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Arrays.asList("y1", "y2"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("x1", 2);
            expected.put("x2", 3);
            expected.put("y1", 5);
            expected.put("y2", 4);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 6: Fifth Graph")
        void testFifthGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "i"));
            edges.put("a", Arrays.asList("b", "c"));
            edges.put("b", Arrays.asList("c", "e", "g"));
            edges.put("c", Collections.singletonList("d"));
            edges.put("d", Collections.singletonList("i"));
            edges.put("e", Arrays.asList("c", "f"));
            edges.put("f", Collections.singletonList("i"));
            edges.put("g", Collections.singletonList("h"));
            edges.put("h", Arrays.asList("d", "f", "i"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("a", 2);
            expected.put("b", 3);
            expected.put("c", 8);
            expected.put("d", 9);
            expected.put("e", 6);
            expected.put("f", 7);
            expected.put("g", 4);
            expected.put("h", 5);
            expected.put("i", 10);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 7: Linear Vit Graph")
        void testLinearVitGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("w", "y"));
            edges.put("w", Collections.singletonList("x1"));
            edges.put("y", Collections.singletonList("x7"));
            edges.put("x1", Collections.singletonList("x2"));
            edges.put("x2", Arrays.asList("x1", "x3"));
            edges.put("x3", Arrays.asList("x2", "x4"));
            edges.put("x4", Arrays.asList("x3", "x5"));
            edges.put("x5", Arrays.asList("x4", "x6"));
            edges.put("x6", Arrays.asList("x5", "x7"));
            edges.put("x7", Collections.singletonList("x6"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("w", 3);
            expected.put("y", 2);
            expected.put("x1", 4);
            expected.put("x2", 5);
            expected.put("x3", 6);
            expected.put("x4", 7);
            expected.put("x5", 8);
            expected.put("x6", 9);
            expected.put("x7", 10);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 8: Cross Graph")
        void testCrossGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("r", Arrays.asList("a", "d"));
            edges.put("a", Collections.singletonList("b"));
            edges.put("b", Collections.singletonList("c"));
            edges.put("c", Arrays.asList("a", "d", "g"));
            edges.put("d", Collections.singletonList("e"));
            edges.put("e", Collections.singletonList("f"));
            edges.put("f", Arrays.asList("a", "d", "g"));

            GraphAndNodes gn = createGraph(edges, "r");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("r", 1);
            expected.put("a", 2);
            expected.put("b", 3);
            expected.put("c", 4);
            expected.put("d", 5);
            expected.put("e", 6);
            expected.put("f", 7);
            expected.put("g", 8);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }

        @Test
        @DisplayName("Test 9: TVerify Graph")
        void testTVerifyGraphRpo() {
            Map<String, List<String>> edges = new LinkedHashMap<>();
            edges.put("n1", Arrays.asList("n2", "n8"));
            edges.put("n2", Collections.singletonList("n3"));
            edges.put("n3", Arrays.asList("n4", "n8", "n9"));
            edges.put("n4", Arrays.asList("n3", "n5", "n6", "n7"));
            edges.put("n5", Collections.singletonList("n4"));
            edges.put("n6", Collections.singletonList("n5"));
            edges.put("n7", Collections.singletonList("n6"));
            edges.put("n8", Arrays.asList("n9", "n12"));
            edges.put("n9", Arrays.asList("n10", "n11", "n12"));
            edges.put("n10", Collections.singletonList("n11"));
            edges.put("n11", Collections.singletonList("n7"));
            edges.put("n12", Collections.singletonList("n10"));

            GraphAndNodes gn = createGraph(edges, "n1");
            Graph graph = gn.graph;
            Map<String, Node> nodeMap = gn.nodeMap;
            graph.computeRpo();

            Map<String, Integer> expected = new LinkedHashMap<>();
            expected.put("n1", 1);
            expected.put("n2", 2);
            expected.put("n3", 3);
            expected.put("n4", 9);
            expected.put("n5", 12);
            expected.put("n6", 11);
            expected.put("n7", 10);
            expected.put("n8", 4);
            expected.put("n9", 5);
            expected.put("n10", 7);
            expected.put("n11", 8);
            expected.put("n12", 6);

            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                assertEquals(entry.getValue(), nodeMap.get(entry.getKey()).getNum(),
                        "Node " + entry.getKey() + " should have RPO number " + entry.getValue());
            }
        }
    }
}
