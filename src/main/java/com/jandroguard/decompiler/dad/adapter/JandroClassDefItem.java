package com.jandroguard.decompiler.dad.adapter;

import java.util.ArrayList;
import java.util.List;

import com.jandroguard.core.analysis.Analysis;
import com.jandroguard.core.analysis.MethodAnalysis;
import com.jandroguard.core.dex.ClassDefItem;
import com.jandroguard.core.dex.EncodedField;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.decompiler.dad.decompile.ClassDefItemLike;
import com.jandroguard.decompiler.dad.decompile.EncodedFieldLike;
import com.jandroguard.decompiler.dad.decompile.MethodAnalysisLike;

/**
 * Adapts a JandroGuard {@link ClassDefItem} to the dad/
 * {@link ClassDefItemLike} contract.  Methods are resolved through
 * the {@link Analysis} object so we hand back proper
 * {@link JandroMethodAnalysis} wrappers (each carrying its own basic
 * blocks + exceptions).
 */
public class JandroClassDefItem implements ClassDefItemLike {

    public final ClassDefItem raw;
    private final Analysis analysis;

    public JandroClassDefItem(ClassDefItem raw, Analysis analysis) {
        this.raw = raw;
        this.analysis = analysis;
    }

    @Override public String getName()             { return raw.getName(); }
    @Override public int getAccessFlags()         { return raw.getAccessFlags(); }
    @Override public String getSuperclassName()   { return raw.getSuperclassName(); }
    @Override public List<String> getInterfaces() { return raw.getInterfaces(); }

    @Override public List<MethodAnalysisLike> getMethods() {
        List<MethodAnalysisLike> out = new ArrayList<>();
        for (EncodedMethod em : raw.getMethods()) {
            MethodAnalysis ma = lookupMethodAnalysis(em);
            if (ma != null) out.add(new JandroMethodAnalysis(ma));
        }
        return out;
    }

    @Override public List<EncodedFieldLike> getFields() {
        List<EncodedFieldLike> out = new ArrayList<>();
        for (EncodedField ef : raw.getFields()) {
            out.add(new JandroEncodedField(ef));
        }
        return out;
    }

    /**
     * Walk the {@link Analysis}'s class entries to locate the
     * {@link MethodAnalysis} that wraps this {@link EncodedMethod}.
     * Mirrors python's {@code self.vma.get_method(method)} dispatch.
     */
    private MethodAnalysis lookupMethodAnalysis(EncodedMethod em) {
        if (analysis == null) return null;
        for (com.jandroguard.core.analysis.ClassAnalysis ca : analysis.getInternalClasses()) {
            MethodAnalysis ma = ca.getMethodAnalysis(em);
            if (ma != null) return ma;
        }
        return null;
    }
}
