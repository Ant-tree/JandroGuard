package com.jandroguard.decompiler.dad;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1:1 port of {@code androguard/decompiler/util.py}.
 *
 * <p>Member names are preserved (camel-case adjusted only as Java syntax
 * requires).  The constant tables ({@link #TYPE_DESCRIPTOR},
 * {@link #ACCESS_FLAGS_CLASSES}, {@link #ACCESS_FLAGS_FIELDS},
 * {@link #ACCESS_FLAGS_METHODS}, {@link #ACCESS_ORDER},
 * {@link #TYPE_LEN}) and the helper functions ({@link #getAccessClass},
 * {@link #getAccessMethod}, {@link #getAccessField}, {@link #buildPath},
 * {@link #commonDom}, {@link #mergeInner}, {@link #getTypeSize},
 * {@link #getType}, {@link #getParamsType}) match upstream.
 *
 * <p>{@code create_png} is not ported – graph rendering pulls in
 * pentest / UI dependencies that the project explicitly excludes.</p>
 *
 * @see <a href="../../../../../../../../AndroGuard/androguard/decompiler/util.py">
 *      AndroGuard/androguard/decompiler/util.py</a>
 */
public final class Util {

    private static final Logger logger = LoggerFactory.getLogger(Util.class);

    private Util() {}

    // ---- TYPE_DESCRIPTOR ---------------------------------------------------
    /** Java type keyword for each primitive descriptor. */
    public static final Map<String, String> TYPE_DESCRIPTOR;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("V", "void");
        m.put("Z", "boolean");
        m.put("B", "byte");
        m.put("S", "short");
        m.put("C", "char");
        m.put("I", "int");
        m.put("J", "long");
        m.put("F", "float");
        m.put("D", "double");
        TYPE_DESCRIPTOR = Collections.unmodifiableMap(m);
    }

    // ---- ACCESS_FLAGS_CLASSES ----------------------------------------------
    public static final Map<Integer, String> ACCESS_FLAGS_CLASSES;
    static {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(0x1, "public");
        m.put(0x2, "private");
        m.put(0x4, "protected");
        m.put(0x8, "static");
        m.put(0x10, "final");
        m.put(0x200, "interface");
        m.put(0x400, "abstract");
        m.put(0x1000, "synthetic");
        m.put(0x2000, "annotation");
        m.put(0x4000, "enum");
        ACCESS_FLAGS_CLASSES = Collections.unmodifiableMap(m);
    }

    // ---- ACCESS_FLAGS_FIELDS -----------------------------------------------
    public static final Map<Integer, String> ACCESS_FLAGS_FIELDS;
    static {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(0x1, "public");
        m.put(0x2, "private");
        m.put(0x4, "protected");
        m.put(0x8, "static");
        m.put(0x10, "final");
        m.put(0x40, "volatile");
        m.put(0x80, "transient");
        m.put(0x1000, "synthetic");
        m.put(0x4000, "enum");
        ACCESS_FLAGS_FIELDS = Collections.unmodifiableMap(m);
    }

    // ---- ACCESS_FLAGS_METHODS ----------------------------------------------
    public static final Map<Integer, String> ACCESS_FLAGS_METHODS;
    static {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(0x1, "public");
        m.put(0x2, "private");
        m.put(0x4, "protected");
        m.put(0x8, "static");
        m.put(0x10, "final");
        m.put(0x20, "synchronized");
        m.put(0x40, "bridge");
        m.put(0x80, "varargs");
        m.put(0x100, "native");
        m.put(0x400, "abstract");
        m.put(0x800, "strictfp");
        m.put(0x1000, "synthetic");
        m.put(0x10000, "constructor");
        m.put(0x20000, "declared_synchronized");
        ACCESS_FLAGS_METHODS = Collections.unmodifiableMap(m);
    }

    /**
     * The exact emit order androguard's writer uses for access modifiers.
     * Note: protected before private, abstract before static, varargs
     * before bridge before synchronized, interface near the end.  The
     * order is part of the byte-for-byte contract – do not reorder.
     */
    public static final int[] ACCESS_ORDER = {
            0x1,     // public
            0x4,     // protected
            0x2,     // private
            0x400,   // abstract
            0x8,     // static
            0x10,    // final
            0x80,    // varargs
            0x40,    // bridge
            0x20,    // synchronized
            0x100,   // native
            0x800,   // strictfp
            0x200,   // interface
            0x1000,  // synthetic
            0x2000,  // annotation
            0x4000,  // enum
            0x10000, // constructor
            0x20000, // declared_synchronized
    };

    // ---- TYPE_LEN ----------------------------------------------------------
    /** Register slots a Dalvik value of the given descriptor consumes. */
    public static final Map<String, Integer> TYPE_LEN;
    static {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("J", 2);
        m.put("D", 2);
        TYPE_LEN = Collections.unmodifiableMap(m);
    }

    // ---- get_access_class / method / field ---------------------------------

    /**
     * 1:1 port of {@code get_access_class}.  Decompose a class access-flag
     * value into the ordered list of modifier strings androguard emits.
     */
    public static List<String> getAccessClass(int access) {
        return getAccess(access, ACCESS_FLAGS_CLASSES);
    }

    /** 1:1 port of {@code get_access_method}. */
    public static List<String> getAccessMethod(int access) {
        return getAccess(access, ACCESS_FLAGS_METHODS);
    }

    /** 1:1 port of {@code get_access_field}. */
    public static List<String> getAccessField(int access) {
        return getAccess(access, ACCESS_FLAGS_FIELDS);
    }

    /**
     * Walk {@link #ACCESS_ORDER} and emit names for set bits, falling
     * back to {@code unkn_<flag>} for unknown bits – verbatim with the
     * Python {@code 'unkn_%d' % flag}.
     */
    private static List<String> getAccess(int access, Map<Integer, String> table) {
        List<String> out = new ArrayList<>();
        for (int flag : ACCESS_ORDER) {
            if ((flag & access) != 0) {
                String name = table.get(flag);
                if (name == null) {
                    name = String.format(Locale.ROOT, "unkn_%d", flag);
                }
                out.add(name);
            }
        }
        return out;
    }

    // ---- build_path --------------------------------------------------------

    /**
     * Minimal interface satisfied by anything that can yield a node's
     * predecessors – the duck-typed contract Python's {@code build_path}
     * uses ({@code graph.all_preds(node)}).
     */
    public interface PredecessorProvider<N> {
        Iterable<N> allPreds(N node);
    }

    /**
     * Mirror of {@link PredecessorProvider} for the forward-edge case –
     * any caller that needs only {@code graph.sucs(node)} accepts this
     * narrow contract instead of dragging in the whole Graph type.
     */
    public interface SuccessorProvider<N> {
        Iterable<N> sucs(N node);
    }

    /**
     * 1:1 port of {@code build_path(graph, node1, node2, path=None)} –
     * the {@code path=None} default surfaces here as the no-path overload.
     */
    public static <N> List<N> buildPath(PredecessorProvider<N> graph, N node1, N node2) {
        return buildPath(graph, node1, node2, null);
    }

    /**
     * Build the path from {@code node1} to {@code node2}.  The path is
     * composed of all the nodes between {@code node1} and {@code node2},
     * with {@code node1} excluded.  If a loop starts at {@code node1}
     * the loop is included in the path.
     */
    public static <N> List<N> buildPath(PredecessorProvider<N> graph, N node1, N node2, List<N> path) {
        if (path == null) path = new ArrayList<>();
        if (node1 == node2) return path;
        path.add(node2);
        for (N pred : graph.allPreds(node2)) {
            if (path.contains(pred)) continue;
            buildPath(graph, node1, pred, path);
        }
        return path;
    }

    // ---- common_dom --------------------------------------------------------

    /**
     * Minimal interface for nodes that carry a numeric ordering key – the
     * Python algorithm relies on {@code cur.num} / {@code pred.num}
     * comparisons to walk the dominator tree two pointers at a time.
     */
    public interface Numbered {
        int getNum();
    }

    /** 1:1 port of {@code common_dom(idom, cur, pred)}. */
    public static <N extends Numbered> N commonDom(Map<N, N> idom, N cur, N pred) {
        if (cur == null || pred == null) {
            return cur != null ? cur : pred;
        }
        while (cur != pred) {
            while (cur.getNum() < pred.getNum()) {
                pred = idom.get(pred);
            }
            while (cur.getNum() > pred.getNum()) {
                cur = idom.get(cur);
            }
        }
        return cur;
    }

    // ---- merge_inner -------------------------------------------------------

    /**
     * Minimal interface satisfied by class objects that
     * {@link #mergeInner(Map)} mutates – every entry must be able to
     * accept a new sub-class and to be re-named.
     */
    public interface MergeInnerCls {
        void addSubclass(String name, MergeInnerCls subcls);
        void setName(String name);
    }

    /**
     * 1:1 port of {@code merge_inner}.  Re-parents every {@code A$Inner;}
     * entry under its enclosing {@code A;} entry, mutating the dict
     * in place to reflect the nesting.
     */
    public static void mergeInner(Map<String, MergeInnerCls> clsdict) {
        boolean samelist = false;
        Map<String, MergeInnerCls> done = new LinkedHashMap<>();
        while (!samelist) {
            samelist = true;
            List<String> classlist = new ArrayList<>(clsdict.keySet());
            for (String classname : classlist) {
                int idx = classname.lastIndexOf('$');
                if (idx < 0) continue;
                String mainclass = classname.substring(0, idx);
                String innerclass = classname.substring(idx + 1);
                if (innerclass.endsWith(";")) {
                    innerclass = innerclass.substring(0, innerclass.length() - 1);
                }
                mainclass += ";";
                MergeInnerCls inner = clsdict.get(classname);
                if (clsdict.containsKey(mainclass)) {
                    clsdict.get(mainclass).addSubclass(innerclass, inner);
                    inner.setName(innerclass);
                    done.put(classname, inner);
                    clsdict.remove(classname);
                    samelist = false;
                } else if (done.containsKey(mainclass)) {
                    MergeInnerCls cls = done.get(mainclass);
                    cls.addSubclass(innerclass, inner);
                    inner.setName(innerclass);
                    done.put(classname, done.get(mainclass));
                    clsdict.remove(classname);
                    samelist = false;
                }
            }
        }
    }

    // ---- get_type_size -----------------------------------------------------

    /** 1:1 port of {@code get_type_size}. */
    public static int getTypeSize(String param) {
        Integer v = TYPE_LEN.get(param);
        return v != null ? v : 1;
    }

    // ---- get_type ----------------------------------------------------------

    /** 1:1 port of {@code get_type(atype)} (size left to its default of None). */
    public static String getType(String atype) {
        return getType(atype, null);
    }

    /**
     * 1:1 port of {@code get_type(atype, size=None)}.  Faithfully
     * reproduces the {@code java/lang} prefix-shortening with Python's
     * per-character {@code lstrip} – including the well-known quirk
     * where any leading character belonging to the set
     * {@code {j,a,v,/,l,n,g}} is stripped.
     */
    public static String getType(String atype, Integer size) {
        String res = TYPE_DESCRIPTOR.get(atype);
        if (res == null) {
            char first = atype.charAt(0);
            if (first == 'L') {
                String inner;
                if (atype.startsWith("Ljava/lang")) {
                    inner = lstrip(atype.substring(1, atype.length() - 1), "java/lang/");
                } else {
                    inner = atype.substring(1, atype.length() - 1);
                }
                res = inner.replace('/', '.');
            } else if (first == '[') {
                if (size == null) {
                    res = getType(atype.substring(1)) + "[]";
                } else {
                    res = String.format(Locale.ROOT, "%s[%d]",
                            getType(atype.substring(1)), size);
                }
            } else {
                res = atype;
                logger.debug("Unknown descriptor: \"{}\".", atype);
            }
        }
        return res;
    }

    /**
     * Mirror of Python's {@code str.lstrip(chars)} – treat {@code chars}
     * as a set and drop every leading character that is a member.
     */
    private static String lstrip(String s, String chars) {
        int idx = 0;
        while (idx < s.length() && chars.indexOf(s.charAt(idx)) >= 0) {
            idx++;
        }
        return s.substring(idx);
    }

    // ---- get_params_type ---------------------------------------------------

    /**
     * 1:1 port of {@code get_params_type}.  Python expects the
     * descriptor body (the part inside the parentheses) to already be
     * whitespace-separated – upstream pre-processes descriptors that
     * way before this function ever sees them.  We reproduce that
     * exact contract instead of re-parsing single-character types
     * ourselves.
     */
    public static List<String> getParamsType(String descriptor) {
        int paren = descriptor.indexOf(')');
        String body = paren >= 0 ? descriptor.substring(0, paren) : descriptor;
        if (body.startsWith("(")) body = body.substring(1);
        // Python's bare ``.split()`` collapses runs of whitespace and
        // drops empties – Java's regex split keeps them, so filter.
        String[] tokens = body.split("\\s+");
        List<String> out = new ArrayList<>();
        for (String t : tokens) {
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }
}
