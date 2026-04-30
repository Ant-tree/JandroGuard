package com.jandroguard.decompiler.dad;

import java.util.List;
import java.util.Map;

import com.jandroguard.decompiler.dad.decompile.ClassDefItemLike;
import com.jandroguard.decompiler.dad.decompile.DvClass;
import com.jandroguard.decompiler.dad.decompile.DvMethod;
import com.jandroguard.decompiler.dad.decompile.MethodAnalysisLike;

/**
 * 1:1 port of {@code androguard/decompiler/decompiler.py
 * DecompilerDAD}.
 *
 * <p>The public facade JandroGuard's
 * {@link com.jandroguard.JandroGuard#decompileClass} and
 * {@link com.jandroguard.JandroGuard#decompileMethod} call into.
 * Takes the {@link MethodAnalysisLike} / {@link ClassDefItemLike}
 * adapter inputs and routes them through the dad/ pipeline.</p>
 *
 * <p>{@code display_source} / {@code display_all} (pygments-coloured
 * stdout dumps) are intentionally not ported – they pull in Python's
 * UI dependency stack that the project explicitly excludes.</p>
 */
public class Decompiler {

    public Decompiler() {}

    /**
     * 1:1 port of {@code DecompilerDAD.get_source_method(m)}.  Builds
     * a {@link DvMethod}, runs the full pipeline, and returns the
     * concatenated Java source text.
     */
    public String getSourceMethod(MethodAnalysisLike m) {
        DvMethod z = new DvMethod(m);
        z.process(false);
        return z.getSource();
    }

    /** 1:1 port of {@code get_ast_method(m)}. */
    public Map<String, Object> getAstMethod(MethodAnalysisLike m) {
        DvMethod z = new DvMethod(m);
        z.process(true);
        return z.getAst();
    }

    /** 1:1 port of {@code get_source_class(_class)}. */
    public String getSourceClass(ClassDefItemLike _class) {
        DvClass c = new DvClass(_class);
        c.process(false);
        return c.getSource();
    }

    /** 1:1 port of {@code get_ast_class(_class)}. */
    public Map<String, Object> getAstClass(ClassDefItemLike _class) {
        DvClass c = new DvClass(_class);
        c.process(true);
        return c.getAst();
    }

    /**
     * 1:1 port of {@code get_source_class_ext(_class)}.  The "ext"
     * variant returns the per-section typed list (intended for IDE
     * tooling) rather than a flat string.  Each entry is the
     * {@code (sectionName, payload)} tuple Python writes into
     * {@code Writer.buffer2} – we expose the same shape.
     */
    public List<Object[]> getSourceClassExt(ClassDefItemLike _class) {
        DvClass c = new DvClass(_class);
        c.process(false);
        // DvClass currently doesn't expose getSourceExt(); collect
        // each method's {@code Writer.strExt()} output by walking
        // the per-method DvMethod state directly.
        List<Object[]> out = new java.util.ArrayList<>();
        for (com.jandroguard.decompiler.dad.decompile.DvMethod dm : c.dvmethods) {
            if (dm == null) continue;
            out.addAll(dm.getSourceExt());
        }
        return out;
    }
}
