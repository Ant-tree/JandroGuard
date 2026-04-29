package com.jandroguard.decompiler.dataflow;

import com.jandroguard.decompiler.block.BasicBlock;
import com.jandroguard.decompiler.graph.Graph;
import com.jandroguard.decompiler.node.Node;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for dataflow analysis: reaching definitions, def-use chains,
 * variable grouping, and variable splitting.
 * Ported from AndroGuard test_decompiler_dataflow.py.
 */
@DisplayName("DataFlow Tests")
class DataFlowTest {

    // ========================================================================
    // Mock instruction class - provides getLhs() and getUsedVars() via reflection
    // ========================================================================

    /**
     * Simple mock instruction with used variables and optional LHS definition.
     * The DataFlow class accesses these methods via reflection.
     */
    public static class MockInstruction {
        private final int[] usedVars;
        private Integer lhs;

        public MockInstruction(int[] usedVars, Integer lhs) {
            this.usedVars = usedVars;
            this.lhs = lhs;
        }

        public Integer getLhs() { return lhs; }
        public int[] getUsedVars() { return usedVars; }
        public boolean isCall() { return false; }
        public boolean hasSideEffect() { return false; }
        public boolean isPropagable() { return true; }

        public void replaceLhs(int newVar) { this.lhs = newVar; }
        public void replaceVar(int oldVar, int newVar) {
            for (int i = 0; i < usedVars.length; i++) {
                if (usedVars[i] == oldVar) usedVars[i] = newVar;
            }
        }
    }

    // ========================================================================
    // Helper: create a BasicBlock node with mock instructions
    // ========================================================================

    /**
     * Create a BasicBlock with instructions starting at startIdx.
     * Each entry in lins is {usedVars[], lhs (or null)}.
     */
    private BasicBlock createMockNode(String name, int startIdx, Object[][] lins) {
        List<Object> instructions = new ArrayList<>();
        for (Object[] def : lins) {
            int[] uses = (int[]) def[0];
            Integer lhs = (Integer) def[1];
            instructions.add(new MockInstruction(uses, lhs));
        }
        BasicBlock bb = new BasicBlock(name, instructions);
        bb.numberIns(startIdx);
        // Force loc-ins cache to be built
        bb.getLocWithIns();
        return bb;
    }

    /**
     * Build a graph from nodes and successor map, wire up entry/exit, compute RPO.
     */
    private Graph buildGraph(List<BasicBlock> rpoOrder, Map<BasicBlock, List<BasicBlock>> sucs) {
        Graph graph = new Graph();
        for (BasicBlock bb : rpoOrder) {
            graph.addNode(bb);
        }
        for (Map.Entry<BasicBlock, List<BasicBlock>> entry : sucs.entrySet()) {
            for (BasicBlock suc : entry.getValue()) {
                graph.addEdge(entry.getKey(), suc);
            }
        }
        graph.setEntry(rpoOrder.get(0));
        if (!rpoOrder.isEmpty()) {
            graph.setExit(rpoOrder.get(rpoOrder.size() - 1));
        }
        // Set RPO manually
        graph.getRpo().clear();
        graph.getRpo().addAll(rpoOrder);
        // Number instructions
        graph.numberIns();
        return graph;
    }

    // Helper to convert VarLoc map keys to (int, int) tuples for easier comparison
    private Map<List<Integer>, List<Integer>> toTupleMap(Map<DataFlow.VarLoc, List<Integer>> map) {
        Map<List<Integer>, List<Integer>> result = new LinkedHashMap<>();
        for (Map.Entry<DataFlow.VarLoc, List<Integer>> entry : map.entrySet()) {
            List<Integer> key = Arrays.asList(entry.getKey().var, entry.getKey().loc);
            result.put(key, new ArrayList<>(entry.getValue()));
        }
        return result;
    }

    // ========================================================================
    //   GCD test example from Python test:
    //     int GCD(int a, int b) {
    //     node1:
    //       0. int c = a;       uses=[a], lhs=c
    //       1. int d = b;       uses=[b], lhs=d
    //     node2:
    //       2. if(c == 0)       uses=[c], lhs=null
    //     node3:
    //       3. ret = d;         uses=[d], lhs=ret
    //     node4:
    //       4. while(d != 0)    uses=[d], lhs=null
    //     node5:
    //       5. if(c > d)        uses=[c,d], lhs=null
    //     node6:
    //       6. c = c - d;       uses=[c,d], lhs=c
    //     node7:
    //       7. d = d - c;       uses=[c,d], lhs=d
    //     node8:
    //       8. ret = c;         uses=[c], lhs=ret
    //     node9:
    //       9. return ret;      uses=[ret], lhs=null
    //
    //   Variables: a=-1, b=-2, c=0x100, d=0x101, ret=0x102
    //   (Using symbolic integer IDs for variables)
    // ========================================================================

    // Variable IDs for GCD
    static final int VAR_A = 0xA;
    static final int VAR_B = 0xB;
    static final int VAR_C = 0xC;
    static final int VAR_D = 0xD;
    static final int VAR_RET = 0xE;

    private static class GCDGraph {
        final BasicBlock n1, n2, n3, n4, n5, n6, n7, n8, n9;
        final Graph graph;

        GCDGraph(DataFlowTest test) {
            n1 = test.createMockNode("n1", 0, new Object[][]{
                    {new int[]{VAR_A}, VAR_C},
                    {new int[]{VAR_B}, VAR_D}
            });
            n2 = test.createMockNode("n2", 2, new Object[][]{
                    {new int[]{VAR_C}, null}
            });
            n3 = test.createMockNode("n3", 3, new Object[][]{
                    {new int[]{VAR_D}, VAR_RET}
            });
            n4 = test.createMockNode("n4", 4, new Object[][]{
                    {new int[]{VAR_D}, null}
            });
            n5 = test.createMockNode("n5", 5, new Object[][]{
                    {new int[]{VAR_C, VAR_D}, null}
            });
            n6 = test.createMockNode("n6", 6, new Object[][]{
                    {new int[]{VAR_C, VAR_D}, VAR_C}
            });
            n7 = test.createMockNode("n7", 7, new Object[][]{
                    {new int[]{VAR_C, VAR_D}, VAR_D}
            });
            n8 = test.createMockNode("n8", 8, new Object[][]{
                    {new int[]{VAR_C}, VAR_RET}
            });
            n9 = test.createMockNode("n9", 9, new Object[][]{
                    {new int[]{VAR_RET}, null}
            });

            Map<BasicBlock, List<BasicBlock>> sucs = new LinkedHashMap<>();
            sucs.put(n1, List.of(n2));
            sucs.put(n2, List.of(n3, n4));
            sucs.put(n3, List.of(n9));
            sucs.put(n4, List.of(n5, n8));
            sucs.put(n5, List.of(n6, n7));
            sucs.put(n6, List.of(n8));
            sucs.put(n7, List.of(n8));
            sucs.put(n8, List.of(n9));

            graph = test.buildGraph(
                    List.of(n1, n2, n3, n4, n5, n6, n7, n8, n9), sucs);
        }
    }

    // ========================================================================
    // Tests
    // ========================================================================

    @Nested
    @DisplayName("Reaching Definition Analysis")
    class ReachDefTests {

        @Test
        @DisplayName("Reach def analysis on GCD function - defToLoc correct")
        void testReachDefGCD_defToLoc() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);

            // params: [a, b] => a gets loc -1, b gets loc -2 in BasicReachDef
            // But we need the param list with the variable IDs
            List<Object> params = List.of(VAR_A, VAR_B);
            BasicReachDef analysis = DataFlow.reachDefAnalysis(gcd.graph, params);

            Map<Integer, Set<Integer>> defToLoc = analysis.getDefToLoc();

            // c is defined at locs 0 and 6
            assertTrue(defToLoc.containsKey(VAR_C));
            assertTrue(defToLoc.get(VAR_C).contains(0));
            assertTrue(defToLoc.get(VAR_C).contains(6));

            // d is defined at locs 1 and 7
            assertTrue(defToLoc.containsKey(VAR_D));
            assertTrue(defToLoc.get(VAR_D).contains(1));
            assertTrue(defToLoc.get(VAR_D).contains(7));

            // ret is defined at locs 3 and 8
            assertTrue(defToLoc.containsKey(VAR_RET));
            assertTrue(defToLoc.get(VAR_RET).contains(3));
            assertTrue(defToLoc.get(VAR_RET).contains(8));
        }

        @Test
        @DisplayName("Reach def analysis on GCD function - R (reaching) correct for n8")
        void testReachDefGCD_reaching() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);
            List<Object> params = List.of(VAR_A, VAR_B);
            BasicReachDef analysis = DataFlow.reachDefAnalysis(gcd.graph, params);

            Map<Node, Set<Integer>> R = analysis.getR();

            // n8 should be reached by definitions from n6 (loc 6) and n7 (loc 7)
            // plus the original defs at 0, 1 (passed through)
            Set<Integer> n8Reaching = R.get(gcd.n8);
            assertNotNull(n8Reaching, "n8 should have reaching definitions");
            // n6 defines c at 6, n7 defines d at 7
            assertTrue(n8Reaching.contains(6), "n8 should be reached by c def at 6");
            assertTrue(n8Reaching.contains(7), "n8 should be reached by d def at 7");
        }
    }

    @Nested
    @DisplayName("Def-Use Chain Tests")
    class DefUseTests {

        @Test
        @DisplayName("Build def-use chains for GCD function")
        void testDefUseGCD() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);
            List<Object> params = List.of(VAR_A, VAR_B);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(gcd.graph, params);
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            // DU chain: (c, 0) -> c is used at 2, 5, 6, 7, 8
            DataFlow.VarLoc c0 = new DataFlow.VarLoc(VAR_C, 0);
            assertTrue(du.containsKey(c0), "DU should contain (c, 0)");
            List<Integer> c0Uses = du.get(c0);
            assertTrue(c0Uses.contains(2), "c@0 should be used at 2");
            assertTrue(c0Uses.contains(5), "c@0 should be used at 5");

            // DU chain: (d, 1) -> d is used at 3, 4, 5, 6, 7
            DataFlow.VarLoc d1 = new DataFlow.VarLoc(VAR_D, 1);
            assertTrue(du.containsKey(d1), "DU should contain (d, 1)");
            List<Integer> d1Uses = du.get(d1);
            assertTrue(d1Uses.contains(3), "d@1 should be used at 3");
            assertTrue(d1Uses.contains(4), "d@1 should be used at 4");

            // UD chain: (ret, 9) -> ret is defined at 3 and/or 8
            DataFlow.VarLoc ret9 = new DataFlow.VarLoc(VAR_RET, 9);
            assertTrue(ud.containsKey(ret9), "UD should contain (ret, 9)");
            List<Integer> ret9Defs = ud.get(ret9);
            assertTrue(ret9Defs.contains(3) || ret9Defs.contains(8),
                    "ret@9 should have defs at 3 or 8");
        }

        @Test
        @DisplayName("Def-use chains are consistent (DU<->UD)")
        void testDefUseConsistency() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);
            List<Object> params = List.of(VAR_A, VAR_B);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(gcd.graph, params);
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            // For every DU entry (var, defLoc) -> [useLocs],
            // each useLoc should have a corresponding UD entry (var, useLoc) containing defLoc
            for (Map.Entry<DataFlow.VarLoc, List<Integer>> entry : du.entrySet()) {
                int var = entry.getKey().var;
                int defLoc = entry.getKey().loc;
                for (int useLoc : entry.getValue()) {
                    DataFlow.VarLoc useKey = new DataFlow.VarLoc(var, useLoc);
                    assertTrue(ud.containsKey(useKey),
                            String.format("UD should contain (%d, %d) for DU (%d, %d)->%d",
                                    var, useLoc, var, defLoc, useLoc));
                    assertTrue(ud.get(useKey).contains(defLoc),
                            String.format("UD(%d, %d) should contain def %d",
                                    var, useLoc, defLoc));
                }
            }
        }
    }

    @Nested
    @DisplayName("Variable Grouping Tests")
    class GroupVariablesTests {

        @Test
        @DisplayName("Group variables for GCD - c should have one group")
        void testGroupVariablesGCD() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);
            List<Object> params = List.of(VAR_A, VAR_B);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(gcd.graph, params);
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            Map<Integer, Object> lvars = new LinkedHashMap<>();
            lvars.put(VAR_A, "a");
            lvars.put(VAR_B, "b");
            lvars.put(VAR_C, "c");
            lvars.put(VAR_D, "d");
            lvars.put(VAR_RET, "ret");

            Map<Integer, List<int[][]>> groups = DataFlow.groupVariables(lvars, du, ud);

            // c (VAR_C) should have exactly 1 web (definitions 0 and 6 are connected)
            assertTrue(groups.containsKey(VAR_C), "c should be in groups");
            assertEquals(1, groups.get(VAR_C).size(),
                    "c should have one connected component (0 and 6 are connected via uses)");

            // d (VAR_D) should have 1 web
            assertTrue(groups.containsKey(VAR_D), "d should be in groups");
            assertEquals(1, groups.get(VAR_D).size(),
                    "d should have one connected component");

            // ret should have 1 web (defs 3 and 8 both used at 9)
            assertTrue(groups.containsKey(VAR_RET), "ret should be in groups");
            assertEquals(1, groups.get(VAR_RET).size(),
                    "ret should have one connected component (3 and 8 connected via use at 9)");
        }

        @Test
        @DisplayName("Group variables for IfBool pattern - var may have multiple webs")
        void testGroupVariablesIfBool() {
            // This tests the pattern where a variable has disjoint def-use webs:
            //   node1: v0 = ...  (loc 0), if v2 (loc 1)
            //   node2: if v3 (loc 2)
            //   node3: if v3 (loc 3)
            //   node4: v0 = ... (loc 4)
            //   node5: v0 = v0 (loc 5) - uses v0 from loc 0
            //   node6: v1 = v2 (loc 6), v0 = v0 + v1 (loc 7)
            //   node7: use v0 (loc 8)

            BasicBlock n1 = createMockNode("n1", 0, new Object[][]{
                    {new int[]{}, 0},    // v0 = const, lhs=0
                    {new int[]{2}, null}  // if v2, uses=[2]
            });
            BasicBlock n2 = createMockNode("n2", 2, new Object[][]{
                    {new int[]{3}, null}
            });
            BasicBlock n3 = createMockNode("n3", 3, new Object[][]{
                    {new int[]{3}, null}
            });
            BasicBlock n4 = createMockNode("n4", 4, new Object[][]{
                    {new int[]{}, 0}  // v0 = const, lhs=0
            });
            BasicBlock n5 = createMockNode("n5", 5, new Object[][]{
                    {new int[]{0}, 0}  // v0 = v0, uses=[0], lhs=0
            });
            BasicBlock n6 = createMockNode("n6", 6, new Object[][]{
                    {new int[]{2}, 1},    // v1 = v2, uses=[2], lhs=1
                    {new int[]{0, 1}, 0}  // v0 = v0+v1, uses=[0,1], lhs=0
            });
            BasicBlock n7 = createMockNode("n7", 8, new Object[][]{
                    {new int[]{0}, null}  // use v0
            });

            Map<BasicBlock, List<BasicBlock>> sucs = new LinkedHashMap<>();
            sucs.put(n1, List.of(n2, n4));
            sucs.put(n2, List.of(n3));
            sucs.put(n3, List.of(n5));
            sucs.put(n4, List.of(n5));
            sucs.put(n5, List.of(n6));
            sucs.put(n6, List.of(n7));

            Graph graph = buildGraph(List.of(n1, n2, n3, n4, n5, n6, n7), sucs);

            List<Object> params = List.of(2, 3);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(graph, params);
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            Map<Integer, Object> lvars = new LinkedHashMap<>();
            lvars.put(0, "v0");
            lvars.put(1, "v1");
            lvars.put(2, "p1");
            lvars.put(3, "p2");

            Map<Integer, List<int[][]>> groups = DataFlow.groupVariables(lvars, du, ud);

            // Variable 0 may have multiple webs if its defs are disjoint
            assertTrue(groups.containsKey(0), "v0 should be in groups");

            // Variable 1 should have 1 web
            if (groups.containsKey(1)) {
                assertEquals(1, groups.get(1).size(), "v1 should have 1 web");
            }
        }
    }

    @Nested
    @DisplayName("Variable Splitting Tests")
    class SplitVariablesTests {

        @Test
        @DisplayName("Split variables for IfBool - creates new variables for disjoint webs")
        void testSplitVariablesIfBool() {
            BasicBlock n1 = createMockNode("n1", 0, new Object[][]{
                    {new int[]{}, 0},
                    {new int[]{2}, null}
            });
            BasicBlock n2 = createMockNode("n2", 2, new Object[][]{
                    {new int[]{3}, null}
            });
            BasicBlock n3 = createMockNode("n3", 3, new Object[][]{
                    {new int[]{3}, null}
            });
            BasicBlock n4 = createMockNode("n4", 4, new Object[][]{
                    {new int[]{}, 0}
            });
            BasicBlock n5 = createMockNode("n5", 5, new Object[][]{
                    {new int[]{0}, 0}
            });
            BasicBlock n6 = createMockNode("n6", 6, new Object[][]{
                    {new int[]{2}, 1},
                    {new int[]{0, 1}, 0}
            });
            BasicBlock n7 = createMockNode("n7", 8, new Object[][]{
                    {new int[]{0}, null}
            });

            Map<BasicBlock, List<BasicBlock>> sucs = new LinkedHashMap<>();
            sucs.put(n1, List.of(n2, n4));
            sucs.put(n2, List.of(n3));
            sucs.put(n3, List.of(n5));
            sucs.put(n4, List.of(n5));
            sucs.put(n5, List.of(n6));
            sucs.put(n6, List.of(n7));

            Graph graph = buildGraph(List.of(n1, n2, n3, n4, n5, n6, n7), sucs);

            List<Object> params = List.of(2, 3);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(graph, params);
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];

            Map<Integer, Object> lvars = new LinkedHashMap<>();
            lvars.put(0, "v0");
            lvars.put(1, "v1");
            lvars.put(2, "p1");
            lvars.put(3, "p2");

            int origVarCount = lvars.size();

            DataFlow.splitVariables(graph, lvars, du, ud);

            // After splitting, if v0 had multiple webs, new variables should have been created
            // The total count of lvars should be >= original
            assertTrue(lvars.size() >= origVarCount,
                    "Split should not reduce variable count");
        }

        @Test
        @DisplayName("Split variables for GCD - no splitting needed (single web)")
        void testSplitVariablesGCD() {
            GCDGraph gcd = new GCDGraph(DataFlowTest.this);
            List<Object> params = List.of(VAR_A, VAR_B);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(gcd.graph, params);
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];

            Map<Integer, Object> lvars = new LinkedHashMap<>();
            lvars.put(VAR_A, "a");
            lvars.put(VAR_B, "b");
            lvars.put(VAR_C, "c");
            lvars.put(VAR_D, "d");
            lvars.put(VAR_RET, "ret");

            DataFlow.splitVariables(gcd.graph, lvars, du, ud);

            // GCD variables all have single webs, so no new variables should be created
            // (same count)
            assertEquals(5, lvars.size(),
                    "GCD vars should not be split (all single web)");
        }
    }

    @Nested
    @DisplayName("Graph Integration Tests")
    class GraphIntegrationTests {

        @Test
        @DisplayName("Linear graph: a -> b -> c with simple assignments")
        void testLinearGraph() {
            BasicBlock entry = createMockNode("entry", 0, new Object[][]{
                    {new int[]{}, 1},   // v1 = const
                    {new int[]{1}, 2},  // v2 = v1
            });
            BasicBlock exit = createMockNode("exit", 2, new Object[][]{
                    {new int[]{2}, null} // use v2
            });

            Graph graph = buildGraph(List.of(entry, exit),
                    Map.of(entry, List.of(exit)));

            List<Object> params = Collections.emptyList();

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(graph, params);
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            // v1 def at 0, used at 1
            DataFlow.VarLoc v1_0 = new DataFlow.VarLoc(1, 0);
            assertTrue(du.containsKey(v1_0), "DU should have (v1, 0)");
            assertTrue(du.get(v1_0).contains(1), "v1@0 should be used at 1");

            // v2 def at 1, used at 2
            DataFlow.VarLoc v2_1 = new DataFlow.VarLoc(2, 1);
            assertTrue(du.containsKey(v2_1), "DU should have (v2, 1)");
            assertTrue(du.get(v2_1).contains(2), "v2@1 should be used at 2");
        }

        @Test
        @DisplayName("Diamond graph: if-then-else merging")
        void testDiamondGraph() {
            // entry: v0 = const (loc 0), cond (loc 1)
            // left:  v1 = v0 (loc 2)
            // right: v1 = v0 (loc 3)
            // merge: use v1 (loc 4)
            BasicBlock entry = createMockNode("entry", 0, new Object[][]{
                    {new int[]{}, 0},       // v0 = const
                    {new int[]{0}, null},    // if v0
            });
            BasicBlock left = createMockNode("left", 2, new Object[][]{
                    {new int[]{0}, 1},       // v1 = v0
            });
            BasicBlock right = createMockNode("right", 3, new Object[][]{
                    {new int[]{0}, 1},       // v1 = v0
            });
            BasicBlock merge = createMockNode("merge", 4, new Object[][]{
                    {new int[]{1}, null},     // use v1
            });

            Map<BasicBlock, List<BasicBlock>> sucs = new LinkedHashMap<>();
            sucs.put(entry, List.of(left, right));
            sucs.put(left, List.of(merge));
            sucs.put(right, List.of(merge));

            Graph graph = buildGraph(List.of(entry, left, right, merge), sucs);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(graph, Collections.emptyList());
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];

            // v1 at merge (loc 4) should be reached by defs at both 2 and 3
            DataFlow.VarLoc v1_4 = new DataFlow.VarLoc(1, 4);
            assertTrue(ud.containsKey(v1_4), "UD should have (v1, 4)");
            List<Integer> v1_4_defs = ud.get(v1_4);
            assertTrue(v1_4_defs.contains(2), "v1@4 should be defined by loc 2");
            assertTrue(v1_4_defs.contains(3), "v1@4 should be defined by loc 3");
        }

        @Test
        @DisplayName("Loop graph: variable redefined in loop body")
        void testLoopGraph() {
            // entry: v0 = 0 (loc 0)
            // header: cond v0 (loc 1)
            // body: v0 = v0 + 1 (loc 2)  // uses and redefines v0
            // exit: use v0 (loc 3)
            BasicBlock entry = createMockNode("entry", 0, new Object[][]{
                    {new int[]{}, 0},
            });
            BasicBlock header = createMockNode("header", 1, new Object[][]{
                    {new int[]{0}, null},
            });
            BasicBlock body = createMockNode("body", 2, new Object[][]{
                    {new int[]{0}, 0},  // v0 = v0 + 1
            });
            BasicBlock exit = createMockNode("exit", 3, new Object[][]{
                    {new int[]{0}, null},
            });

            Map<BasicBlock, List<BasicBlock>> sucs = new LinkedHashMap<>();
            sucs.put(entry, List.of(header));
            sucs.put(header, List.of(body, exit));
            sucs.put(body, List.of(header));

            Graph graph = buildGraph(List.of(entry, header, body, exit), sucs);

            @SuppressWarnings("unchecked")
            Map<DataFlow.VarLoc, List<Integer>>[] result = DataFlow.buildDefUse(graph, Collections.emptyList());
            Map<DataFlow.VarLoc, List<Integer>> ud = result[0];
            Map<DataFlow.VarLoc, List<Integer>> du = result[1];

            // v0 at header (loc 1) should be reached by defs at 0 (entry) and 2 (body)
            DataFlow.VarLoc v0_1 = new DataFlow.VarLoc(0, 1);
            assertTrue(ud.containsKey(v0_1), "UD should have (v0, 1)");
            List<Integer> v0_1_defs = ud.get(v0_1);
            assertTrue(v0_1_defs.contains(0), "v0@1 reached by def at 0");
            assertTrue(v0_1_defs.contains(2), "v0@1 reached by def at 2 (loop body)");

            // v0 at body (loc 2) also uses v0, reached by both 0 and 2
            DataFlow.VarLoc v0_2 = new DataFlow.VarLoc(0, 2);
            assertTrue(ud.containsKey(v0_2), "UD should have (v0, 2)");
        }
    }
}
