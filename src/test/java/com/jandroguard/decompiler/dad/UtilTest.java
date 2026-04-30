package com.jandroguard.decompiler.dad;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pin-tests for {@link com.jandroguard.decompiler.dad.Util} – the 1:1
 * port of {@code androguard/decompiler/util.py}.
 *
 * <p>Each nested class targets one upstream function or constant and
 * locks the exact behaviour we expect after the port.  Anything here
 * failing means the port has drifted from Python.</p>
 */
@DisplayName("dad/Util.java parity tests")
class UtilTest {

    // -----------------------------------------------------------------
    @Nested @DisplayName("get_type / java.lang lstrip quirk")
    class GetType {
        @Test @DisplayName("primitive descriptors map to Java keywords")
        void primitives() {
            assertEquals("void",    Util.getType("V"));
            assertEquals("boolean", Util.getType("Z"));
            assertEquals("byte",    Util.getType("B"));
            assertEquals("short",   Util.getType("S"));
            assertEquals("char",    Util.getType("C"));
            assertEquals("int",     Util.getType("I"));
            assertEquals("long",    Util.getType("J"));
            assertEquals("float",   Util.getType("F"));
            assertEquals("double",  Util.getType("D"));
        }

        @Test @DisplayName("non-java/lang object types keep dotted package")
        void nonJavaLang() {
            assertEquals("java.util.List",
                    Util.getType("Ljava/util/List;"));
            assertEquals("com.example.Foo",
                    Util.getType("Lcom/example/Foo;"));
        }

        @Test @DisplayName("java/lang lstrip quirk – matches Python verbatim")
        void javaLangLstrip() {
            // Python's `inner.lstrip('java/lang/')` strips ANY leading
            // character from the set {j, a, v, /, l, n, g}.
            assertEquals("String", Util.getType("Ljava/lang/String;"));
            assertEquals("Object", Util.getType("Ljava/lang/Object;"));
            // Edge case: Ljava/langoid/X; -> 'oid/X' after lstrip,
            // then '/' -> '.' ⇒ 'oid.X' (the upstream quirk).
            assertEquals("oid.X", Util.getType("Ljava/langoid/X;"));
        }

        @Test @DisplayName("array types append [] per dimension")
        void arrays() {
            assertEquals("int[]",          Util.getType("[I"));
            assertEquals("String[][]",     Util.getType("[[Ljava/lang/String;"));
            assertEquals("byte[][][]",     Util.getType("[[[B"));
        }

        @Test @DisplayName("array type with explicit size")
        void arraysWithSize() {
            assertEquals("int[5]",          Util.getType("[I", 5));
            assertEquals("String[][3]",     Util.getType("[[Ljava/lang/String;", 3));
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("ACCESS_ORDER + get_access_*")
    class AccessOrder {
        @Test @DisplayName("methods emit in androguard's specific order")
        void methodOrder() {
            // public + protected + private + abstract + static + final
            // = 0x1 | 0x4 | 0x2 | 0x400 | 0x8 | 0x10 = 0x41F
            // Python ACCESS_ORDER: 0x1, 0x4, 0x2, 0x400, 0x8, 0x10 first.
            List<String> got = Util.getAccessMethod(0x41F);
            assertEquals(List.of(
                    "public", "protected", "private",
                    "abstract", "static", "final"),
                    got);
        }

        @Test @DisplayName("varargs precedes bridge precedes synchronized")
        void specialOrder() {
            // varargs (0x80) | bridge (0x40) | synchronized (0x20)
            // = 0xE0
            List<String> got = Util.getAccessMethod(0xE0);
            assertEquals(List.of("varargs", "bridge", "synchronized"), got);
        }

        @Test @DisplayName("classes drop method-only flags")
        void classFlags() {
            // public | static | final | interface
            int flags = 0x1 | 0x8 | 0x10 | 0x200;
            List<String> got = Util.getAccessClass(flags);
            assertEquals(List.of("public", "static", "final", "interface"), got);
        }

        @Test @DisplayName("unknown bits become 'unkn_<flag>'")
        void unknownBit() {
            // ACCESS_ORDER includes 0x80 (varargs) – pretend the methods
            // table didn't define it so we exercise the fallback.  We
            // can't easily mutate the table, so use a flag known to
            // classes-table only: 0x2000 (annotation) on the methods
            // path produces "unkn_8192".
            List<String> got = Util.getAccessMethod(0x2000);
            assertEquals(List.of("unkn_8192"), got);
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("get_params_type / type_size")
    class ParamsType {
        @Test @DisplayName("space-separated descriptor splits on whitespace (Python-faithful)")
        void spacedParams() {
            // androguard pre-formats the descriptor with spaces between
            // params; util.get_params_type uses `.split()` which splits
            // on whitespace runs and drops empties.
            assertEquals(List.of("I", "I"),
                    Util.getParamsType("(I I)V"));
            assertEquals(List.of("Ljava/lang/String;", "I"),
                    Util.getParamsType("(Ljava/lang/String; I)V"));
        }

        @Test @DisplayName("empty parameter list")
        void empty() {
            assertEquals(List.of(), Util.getParamsType("()V"));
            assertEquals(List.of(), Util.getParamsType("()"));
        }

        @Test @DisplayName("type_size returns 2 for J / D, 1 otherwise")
        void typeSize() {
            assertEquals(2, Util.getTypeSize("J"));
            assertEquals(2, Util.getTypeSize("D"));
            assertEquals(1, Util.getTypeSize("I"));
            assertEquals(1, Util.getTypeSize("Ljava/lang/String;"));
            assertEquals(1, Util.getTypeSize("[I"));
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("merge_inner")
    class MergeInner {
        /**
         * Tiny stub satisfying {@link Util.MergeInnerCls}.  Cannot be
         * {@code static} because {@code @Nested} JUnit classes are
         * inner classes – {@code static} members aren't allowed inside
         * them.
         */
        final class Cls implements Util.MergeInnerCls {
            String name;
            final Map<String, Util.MergeInnerCls> subs = new LinkedHashMap<>();
            Cls(String name) { this.name = name; }
            @Override public void addSubclass(String n, Util.MergeInnerCls sub) { subs.put(n, sub); }
            @Override public void setName(String n) { this.name = n; }
            @Override public String toString() { return name; }
        }

        @Test @DisplayName("Foo$Bar; nests under Foo;")
        void nestSimple() {
            Cls foo = new Cls("LFoo;");
            Cls bar = new Cls("LFoo$Bar;");
            Map<String, Util.MergeInnerCls> dict = new LinkedHashMap<>();
            dict.put("LFoo;", foo);
            dict.put("LFoo$Bar;", bar);
            Util.mergeInner(dict);
            assertTrue(dict.containsKey("LFoo;"));
            assertTrue(!dict.containsKey("LFoo$Bar;"));
            assertSame(bar, foo.subs.get("Bar"));
            assertEquals("Bar", bar.name);
        }
    }

    // -----------------------------------------------------------------
    @Nested @DisplayName("constants are unmodifiable")
    class Constants {
        @Test
        void typeDescriptorIsUnmodifiable() {
            try {
                Util.TYPE_DESCRIPTOR.put("X", "y");
                org.junit.jupiter.api.Assertions.fail("expected UnsupportedOperationException");
            } catch (UnsupportedOperationException expected) {
                // ok
            }
        }

        @Test
        void accessOrderHas17Entries() {
            // Python ACCESS_ORDER list has 17 entries; verify so the
            // emit order can't silently shrink.
            assertEquals(17, Util.ACCESS_ORDER.length);
        }
    }
}
