package com.jandroguard.decompiler.dad;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pin-tests for {@link LoopType}, {@link NodeType}, {@link Node},
 * and {@link Interval} – the 1:1 port of
 * {@code androguard/decompiler/node.py}.
 */
@DisplayName("dad/node.py parity tests")
class NodeTest {

    // -----------------------------------------------------------------
    @Nested @DisplayName("LoopType mutual-exclusion semantics")
    class LoopTypeSemantics {
        @Test @DisplayName("setting one flag to true clears the others")
        void setTrueClearsOthers() {
            LoopType lt = new LoopType();
            lt.setPretest(true);
            assertTrue(lt.is_pretest);
            assertFalse(lt.is_posttest);
            assertFalse(lt.is_endless);

            lt.setPosttest(true);
            assertFalse(lt.is_pretest);
            assertTrue(lt.is_posttest);
            assertFalse(lt.is_endless);

            lt.setEndless(true);
            assertFalse(lt.is_pretest);
            assertFalse(lt.is_posttest);
            assertTrue(lt.is_endless);
        }

        @Test @DisplayName("setting any flag to false clears all")
        void setFalseClearsAll() {
            LoopType lt = new LoopType();
            lt.setPretest(true);
            assertTrue(lt.is_pretest);
            // Mirror Python: setting EITHER flag to false clears all three.
            lt.setPosttest(false);
            assertFalse(lt.is_pretest);
            assertFalse(lt.is_posttest);
            assertFalse(lt.is_endless);
        }

        @Test @DisplayName("copy() yields an independent snapshot")
        void copy() {
            LoopType lt = new LoopType();
            lt.setEndless(true);
            LoopType copy = lt.copy();
            assertTrue(copy.is_endless);
            // Mutating the copy doesn't affect the original.
            copy.setPretest(true);
            assertTrue(copy.is_pretest);
            assertFalse(copy.is_endless);
            // Original is untouched.
            assertTrue(lt.is_endless);
            assertFalse(lt.is_pretest);
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("NodeType mutual-exclusion semantics")
    class NodeTypeSemantics {
        @Test @DisplayName("flips between is_cond / is_switch / is_stmt / is_return / is_throw")
        void flips() {
            NodeType nt = new NodeType();
            nt.setCond(true);   assertTrue(nt.is_cond);
            nt.setSwitch(true); assertTrue(nt.is_switch); assertFalse(nt.is_cond);
            nt.setStmt(true);   assertTrue(nt.is_stmt);   assertFalse(nt.is_switch);
            nt.setReturn(true); assertTrue(nt.is_return); assertFalse(nt.is_stmt);
            nt.setThrow(true);  assertTrue(nt.is_throw);  assertFalse(nt.is_return);
        }

        @Test @DisplayName("copy preserves the flagged bit")
        void copy() {
            NodeType nt = new NodeType();
            nt.setSwitch(true);
            NodeType copy = nt.copy();
            assertTrue(copy.is_switch);
            assertFalse(copy.is_cond);
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("Node base class")
    class NodeBase {
        @Test @DisplayName("default fields match Python __init__")
        void defaults() {
            Node n = new Node("entry");
            assertEquals("entry", n.name);
            assertEquals(0, n.num);
            assertNotNull(n.follow);
            assertEquals(3, n.follow.size());
            assertTrue(n.follow.containsKey("if"));
            assertTrue(n.follow.containsKey("loop"));
            assertTrue(n.follow.containsKey("switch"));
            assertNotNull(n.looptype);
            assertNotNull(n.type);
            assertFalse(n.in_catch);
            assertFalse(n.startloop);
            // num/po start at 0
            assertEquals(0, n.num);
            assertEquals(0, n.po);
            // toString matches Python's intended `name` (rather than
            // the broken upstream __repr__).
            assertEquals("entry", n.toString());
        }

        @Test @DisplayName("copy_from clones types/follow/loop_nodes")
        void copyFrom() {
            Node a = new Node("a");
            a.num = 7;
            a.startloop = true;
            a.looptype.setPretest(true);
            a.type.setSwitch(true);
            a.follow.put("if", new Node("ifTarget"));
            Node b = new Node("b");
            b.copyFrom(a);
            assertEquals(7, b.num);
            assertTrue(b.startloop);
            assertTrue(b.looptype.is_pretest);
            assertTrue(b.type.is_switch);
            // follow is a shallow copy: contents shared, but a fresh map.
            assertEquals("ifTarget", b.follow.get("if").name);
        }

        @Test @DisplayName("update_attribute_with rewrites latch / follow / loop_nodes")
        void updateAttr() {
            Node a = new Node("a");
            Node b = new Node("b");
            Node c = new Node("c");
            a.latch = b;
            a.follow.put("if", b);
            a.loop_nodes = new java.util.ArrayList<>();
            a.loop_nodes.add(b);
            Map<Node, Node> nMap = new HashMap<>();
            nMap.put(b, c);
            a.updateAttributeWith(nMap);
            assertSame(c, a.latch);
            assertSame(c, a.follow.get("if"));
            assertEquals(1, a.loop_nodes.size());
            assertSame(c, a.loop_nodes.get(0));
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("Interval contains() / addNode() / computeEnd()")
    class IntervalSemantics {
        @Test @DisplayName("constructor wires head.interval back to interval")
        void ctorWiresInterval() {
            Node head = new Node("head");
            Interval iv = new Interval(head);
            assertSame(iv, head.interval);
            assertEquals(1, iv.size());
            assertTrue(iv.contains(head));
        }

        @Test @DisplayName("addNode is idempotent")
        void addNodeIdempotent() {
            Node head = new Node("head");
            Interval iv = new Interval(head);
            Node n = new Node("n");
            assertTrue(iv.addNode(n));
            assertFalse(iv.addNode(n)); // already present
            assertSame(iv, n.interval);
        }

        @Test @DisplayName("contains is recursive across nested intervals")
        void containsRecursive() {
            Node a = new Node("a");
            Node b = new Node("b");
            Interval inner = new Interval(b);
            Interval outer = new Interval(a);
            outer.addNode(inner);
            // outer contains inner directly, and inner contains b → outer.contains(b) is true
            assertTrue(outer.contains(inner));
            assertTrue(outer.contains(b));
            assertFalse(outer.contains(new Node("nope")));
        }

        @Test @DisplayName("computeEnd uses successor provider's outside-edge")
        void computeEndExternalEdge() {
            Node h = new Node("h");
            Node a = new Node("a");
            Node out = new Node("out");
            Interval iv = new Interval(h);
            iv.addNode(a);
            // h -> a (internal) ; a -> out (external, makes a the end)
            Map<Node, java.util.List<Node>> sucs = new HashMap<>();
            sucs.put(h, java.util.List.of(a));
            sucs.put(a, java.util.List.of(out));
            sucs.put(out, java.util.List.of());
            Util.SuccessorProvider<Node> graph = sucs::get;
            iv.computeEnd(graph);
            assertSame(a, iv.end);
        }

        @Test @DisplayName("computeEnd falls back to head when no external edge")
        void computeEndNoExternal() {
            Node h = new Node("h");
            Interval iv = new Interval(h);
            Map<Node, java.util.List<Node>> sucs = new HashMap<>();
            sucs.put(h, java.util.List.of());
            iv.computeEnd(sucs::get);
            assertSame(h, iv.end);
        }
    }
}
