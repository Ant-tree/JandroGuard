package com.jandroguard.decompiler.dad.decompile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.decompiler.dad.Util;
import com.jandroguard.decompiler.dad.dast.JSONWriter;

/**
 * 1:1 port of {@code androguard/decompiler/decompile.py DvClass}.
 *
 * <p>Wraps a class and orchestrates per-method decompilation.  Lazy:
 * a {@link DvMethod} is created the first time
 * {@link #processMethod(int, boolean)} touches an entry in
 * {@link #methods}.</p>
 */
public class DvClass {

    private static final Logger logger = LoggerFactory.getLogger(DvClass.class);

    public final String pckg;
    public final String name;
    public final ClassDefItemLike dvclass;
    public final List<MethodAnalysisLike> methods;
    public final List<EncodedFieldLike> fields;
    /** Per-method decompiler state – lazily populated. */
    public final List<DvMethod> dvmethods;
    public boolean inner;
    public final List<String> access;
    public final String prototype;
    public final List<String> interfaces;
    public final String superclass;
    public final String thisclass;

    public DvClass(ClassDefItemLike dvclass) {
        String fullName = dvclass.getName();
        String pckgPart = "";
        String shortPart = fullName;
        int slash = fullName.lastIndexOf('/');
        if (slash > 0) {
            pckgPart = fullName.substring(0, slash);
            shortPart = fullName.substring(slash + 1);
        }
        // Python: pckg[1:].replace('/', '.')
        this.pckg = pckgPart.startsWith("L") ? pckgPart.substring(1).replace('/', '.') : pckgPart.replace('/', '.');
        // Python: name[:-1] – strip the trailing ';'
        this.name = shortPart.endsWith(";") ? shortPart.substring(0, shortPart.length() - 1) : shortPart;

        this.dvclass = dvclass;
        this.methods = new ArrayList<>(dvclass.getMethods());
        this.dvmethods = new ArrayList<>();
        for (int i = 0; i < methods.size(); i++) dvmethods.add(null);
        this.fields = new ArrayList<>(dvclass.getFields());
        this.inner = false;

        int access = dvclass.getAccessFlags();
        String protoFmt;
        if ((0x200 & access) != 0) {
            protoFmt = "%s %s";
            if ((access & 0x400) != 0) access -= 0x400;
        } else {
            protoFmt = "%s class %s";
        }
        this.access = Util.getAccessClass(access);
        this.prototype = String.format(protoFmt, String.join(" ", this.access), this.name);

        this.interfaces = dvclass.getInterfaces() != null
                ? new ArrayList<>(dvclass.getInterfaces())
                : new ArrayList<>();
        this.superclass = dvclass.getSuperclassName();
        this.thisclass = dvclass.getName();

        logger.debug("Class : {}", this.name);
    }

    /** 1:1 port of {@code process_method(num, doAST)}. */
    public void processMethod(int num, boolean doAST) {
        DvMethod existing = dvmethods.get(num);
        if (existing == null) {
            DvMethod dm = new DvMethod(methods.get(num));
            dvmethods.set(num, dm);
            dm.process(doAST);
        } else {
            existing.process(doAST);
        }
    }

    /** 1:1 port of {@code process(doAST)}. */
    public void process(boolean doAST) {
        for (int i = 0; i < methods.size(); i++) {
            try {
                processMethod(i, doAST);
            } catch (Exception e) {
                // 1:1 with python decompile.py: log + continue.  Use
                // SLF4J's exception-aware overload so the full stack
                // trace is preserved (our logback config emits it on
                // WARN; the test harness can also bump verbosity).
                logger.warn("Error decompiling method {}", methods.get(i), e);
            }
        }
    }

    /** 1:1 port of {@code get_ast()}. */
    public Map<String, Object> getAst() {
        List<Map<String, Object>> fieldsAst = new ArrayList<>();
        for (EncodedFieldLike f : fields) fieldsAst.add(getFieldAst(f));
        List<Object> methodsAst = new ArrayList<>();
        for (DvMethod dm : dvmethods) {
            if (dm != null && dm.getAst() != null) methodsAst.add(dm.getAst());
        }
        boolean isInterface = access.contains("interface");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rawname", thisclass.length() >= 2 ? thisclass.substring(1, thisclass.length() - 1) : thisclass);
        out.put("name", JSONWriter.parse_descriptor(thisclass));
        out.put("super", JSONWriter.parse_descriptor(superclass));
        out.put("flags", access);
        out.put("isInterface", isInterface);
        List<Object> ifaces = new ArrayList<>();
        for (String i : interfaces) ifaces.add(JSONWriter.parse_descriptor(i));
        out.put("interfaces", ifaces);
        out.put("fields", fieldsAst);
        out.put("methods", methodsAst);
        return out;
    }

    /** 1:1 port of the module-level {@code get_field_ast(field)}. */
    public static Map<String, Object> getFieldAst(EncodedFieldLike field) {
        String cls = field.getClassName();
        String triple0 = (cls != null && cls.length() >= 2) ? cls.substring(1, cls.length() - 1) : cls;
        Object[] triple = new Object[]{triple0, field.getName(), field.getDescriptor()};

        Object expr = null;
        Object init = field.getInitValue();
        if (init != null) {
            // Python: val = field.init_value.value; expr = JSONWriter.dummy(str(val));
            // Then specializes for Strings + bytes.
            Object val = unwrapInit(init);
            expr = JSONWriter.parse_descriptor("L?;"); // placeholder; overwritten below
            expr = JSONWriter.parse_descriptor(field.getDescriptor());  // safe default
            if (val != null) {
                if ("Ljava/lang/String;".equals(field.getDescriptor())) {
                    expr = literalString(String.valueOf(val));
                } else if ("B".equals(field.getProto())) {
                    int v = ((Number) val).intValue();
                    int signed = (v << 24) >> 24;
                    expr = literalHexInt(signed);
                } else {
                    expr = dummy(String.valueOf(val));
                }
            } else {
                expr = dummy("None");
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("triple", triple);
        out.put("type", JSONWriter.parse_descriptor(field.getDescriptor()));
        out.put("flags", Util.getAccessField(field.getAccessFlags()));
        out.put("expr", expr);
        return out;
    }

    /**
     * 1:1 port of {@code get_source()}.  Renders the class header,
     * field declarations, and concatenated method sources.
     */
    public String getSource() {
        StringBuilder source = new StringBuilder();
        if (!inner && !pckg.isEmpty()) {
            source.append("package ").append(pckg).append(";\n");
        }
        String superc = superclass;
        StringBuilder proto = new StringBuilder(prototype);
        if (superc != null && !"Ljava/lang/Object;".equals(superc)) {
            superc = superc.substring(1, superc.length() - 1).replace('/', '.');
            proto.append(" extends ").append(superc);
        }
        if (!interfaces.isEmpty()) {
            proto.append(" implements ");
            List<String> iname = new ArrayList<>();
            for (String n : interfaces) {
                iname.add(n.substring(1, n.length() - 1).replace('/', '.'));
            }
            proto.append(String.join(", ", iname));
        }
        source.append(proto).append(" {\n");
        for (EncodedFieldLike field : fields) {
            String fname = field.getName();
            List<String> faccess = Util.getAccessField(field.getAccessFlags());
            String ftype = Util.getType(field.getDescriptor());
            source.append("    ");
            if (!faccess.isEmpty()) {
                source.append(String.join(" ", faccess)).append(' ');
            }
            Object init = field.getInitValue();
            if (init != null) {
                Object value = unwrapInit(init);
                String emitted;
                if ("String".equals(ftype)) {
                    if (value != null) {
                        emitted = "\"" + escapeUnicode(String.valueOf(value)) + "\"";
                    } else {
                        emitted = "\"\"";
                    }
                } else if ("Z".equals(field.getProto())) {
                    // androguard prints booleans Python-style ("True" /
                    // "False") rather than Java-style ("true" / "false");
                    // the goldens use the capitalised form so we mirror it.
                    boolean b = (value instanceof Boolean)
                            ? (Boolean) value
                            : (value instanceof Number && ((Number) value).intValue() != 0);
                    emitted = b ? "True" : "False";
                } else if ("B".equals(field.getProto()) && value instanceof Number) {
                    int v = ((Number) value).intValue();
                    int signed = (v << 24) >> 24;
                    emitted = "0x" + Integer.toHexString(signed & 0xFF);
                } else {
                    emitted = String.valueOf(value);
                }
                source.append(ftype).append(' ').append(fname).append(" = ").append(emitted).append(";\n");
            } else {
                source.append(ftype).append(' ').append(fname).append(";\n");
            }
        }
        for (DvMethod dm : dvmethods) {
            if (dm != null) source.append(dm.getSource());
        }
        source.append("}\n");
        return source.toString();
    }

    @Override public String toString() {
        return "<Class(" + name + ")>";
    }

    // -----------------------------------------------------------------
    //  Tiny static helpers re-implementing python's JSONWriter helpers
    //  that aren't already exposed (literal_hex_int / literal_string /
    //  dummy).  We keep them private so future evolution stays scoped.
    // -----------------------------------------------------------------

    private static Object literalHexInt(int b) {
        return java.util.Arrays.asList("Literal", "0x" + Integer.toHexString(b),
                java.util.Arrays.asList(".int", 0));
    }
    private static Object literalString(String s) {
        return java.util.Arrays.asList("Literal", s,
                java.util.Arrays.asList("java/lang/String", 0));
    }
    private static Object dummy(String s) {
        return java.util.Arrays.asList("Dummy", new Object[]{s});
    }

    private static Object unwrapInit(Object init) {
        // Python upstream does {@code val = field.init_value.value} – we
        // accept either an EncodedValue (the canonical path now that
        // DEX static_values parsing is wired up), a wrapper with a
        // public {@code value} field, or the raw value if the
        // implementer hands one.
        if (init instanceof com.jandroguard.core.dex.EncodedValue) {
            return ((com.jandroguard.core.dex.EncodedValue) init).getValue();
        }
        try {
            return init.getClass().getField("value").get(init);
        } catch (ReflectiveOperationException e) {
            return init;
        }
    }

    /**
     * Python's {@code value.encode('unicode-escape').decode('ascii')} –
     * lowercase backslash-u four-hex-digit form for non-ASCII chars.
     */
    private static String escapeUnicode(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x20 && c < 0x7F) {
                sb.append(c);
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '\t') {
                sb.append("\\t");
            } else {
                sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            }
        }
        return sb.toString();
    }
}
