package com.jandroguard.decompiler.dad.adapter;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.core.analysis.DEXBasicBlock;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.dex.DalvikCode;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.decompiler.dad.basicblocks.BlockSource;
import com.jandroguard.decompiler.dad.decompile.MethodAnalysisLike;

/**
 * Adapts a JandroGuard {@link MethodAnalysis} to the dad/
 * {@link MethodAnalysisLike} duck-typed contract.  Handles the
 * descriptor-spacing convention difference: JandroGuard's
 * {@code MethodIdItem.getDescriptor()} returns the unspaced form
 * {@code "(II)V"}, whereas androguard's {@code DvMethod} consumers
 * expect the spaced form {@code "(I I)V"} – we re-format on the way
 * out.
 */
public class JandroMethodAnalysis implements MethodAnalysisLike {

    public final MethodAnalysis raw;
    private final AdapterCache cache;
    private final String spacedDescriptor;

    public JandroMethodAnalysis(MethodAnalysis raw) {
        this.raw = raw;
        this.cache = new AdapterCache();
        this.spacedDescriptor = spaceParams(raw.getDescriptor());
    }

    @Override public String getClassName() { return raw.getClassName(); }
    @Override public String getName()      { return raw.getName(); }
    @Override public String getDescriptor() { return spacedDescriptor; }

    @Override public int getAccessFlags() {
        EncodedMethod m = raw.getMethod();
        return m == null ? 0 : m.getAccessFlags();
    }

    @Override public String[] getTriple() {
        return new String[]{ raw.getClassName(), raw.getName(), spacedDescriptor };
    }

    @Override public int getRegistersSize() {
        DalvikCode code = raw.getMethod() == null ? null : raw.getMethod().getCode();
        return code == null ? 0 : code.getRegistersSize();
    }

    @Override public int getInsSize() {
        DalvikCode code = raw.getMethod() == null ? null : raw.getMethod().getCode();
        return code == null ? 0 : code.getInsSize();
    }

    @Override public boolean hasCode() {
        return raw.getMethod() != null && raw.getMethod().getCode() != null;
    }

    @Override public BlockSource firstBasicBlock() {
        if (raw.getBasicBlocks() == null) return null;
        if (raw.getBasicBlocks().size() == 0) return null;
        DEXBasicBlock first = raw.getBasicBlocks().get(0);
        return cache.block(first);
    }

    @Override public Iterable<BlockSource.ExceptionAnalysis> getExceptions() {
        List<BlockSource.ExceptionAnalysis> out = new ArrayList<>();
        if (raw.getExceptions() != null) {
            for (com.jandroguard.core.analysis.ExceptionAnalysis ea : raw.getExceptions().getAll()) {
                out.add(cache.exn(ea));
            }
        }
        return out;
    }

    /** Cache-aware accessor used by callers that need the same
     *  {@link AdapterCache} (e.g. wrapping a sibling exception list). */
    public AdapterCache cache() { return cache; }

    // -----------------------------------------------------------------
    //  Descriptor spacing helper
    // -----------------------------------------------------------------

    /**
     * Convert {@code "(II)V"} → {@code "(I I)V"} – walks the param
     * portion and inserts a single space between adjacent type
     * descriptors, exactly the way androguard's
     * {@code parameters_off_value} produces them.
     */
    static String spaceParams(String descriptor) {
        if (descriptor == null) return null;
        int open = descriptor.indexOf('(');
        int close = descriptor.indexOf(')');
        if (open < 0 || close < 0) return descriptor;
        String body = descriptor.substring(open + 1, close);
        String tail = descriptor.substring(close + 1);
        List<String> types = new ArrayList<>();
        int i = 0;
        while (i < body.length()) {
            int start = i;
            while (i < body.length() && body.charAt(i) == '[') i++;
            if (i >= body.length()) break;
            char c = body.charAt(i);
            if (c == 'L') {
                int semi = body.indexOf(';', i);
                if (semi < 0) { i = body.length(); break; }
                i = semi + 1;
            } else if (c == ' ') {
                // Already spaced – skip the space and reset start so
                // we don't accumulate empty tokens.
                i++;
                continue;
            } else {
                i++;
            }
            types.add(body.substring(start, i));
        }
        StringBuilder out = new StringBuilder("(");
        for (int j = 0; j < types.size(); j++) {
            if (j > 0) out.append(' ');
            out.append(types.get(j));
        }
        out.append(')').append(tail);
        return out.toString();
    }
}
