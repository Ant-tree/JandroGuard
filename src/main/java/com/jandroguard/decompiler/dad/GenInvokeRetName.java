package com.jandroguard.decompiler.dad;

import com.jandroguard.decompiler.dad.instruction.IRForm;
import com.jandroguard.decompiler.dad.instruction.Variable;

/**
 * 1:1 port of {@code androguard/decompiler/graph.py GenInvokeRetName}.
 *
 * <p>Tiny name-generator hook the {@code invoke*} opcode handlers
 * consult to allocate a fresh {@code Variable("tmpN")} for each
 * non-void invoke's return value, while letting the {@code direct}
 * handler override the binding when its receiver itself becomes the
 * "result" (e.g. {@code <init>} on an existing register).</p>
 *
 * <p>Lives next to {@link OpcodeIns} for now even though Python keeps
 * it in {@code graph.py} – the port lands graph.py later (B6).  We
 * pre-place this class so the B4 invoke handlers can reference it
 * verbatim without forward dependencies.</p>
 */
public class GenInvokeRetName {

    public int num;
    public IRForm ret;

    public GenInvokeRetName() {
        this.num = 0;
        this.ret = null;
    }

    /**
     * 1:1 port of {@code def new(self)}.  Increments the counter,
     * creates a fresh {@code Variable("tmp<num>")}, stores + returns it.
     */
    public IRForm new_() {
        this.num += 1;
        this.ret = new Variable("tmp" + this.num);
        return this.ret;
    }

    /** 1:1 port of {@code def set_to(self, ret)}. */
    public void setTo(IRForm ret) {
        this.ret = ret;
    }

    /** 1:1 port of {@code def last(self)}. */
    public IRForm last() {
        return this.ret;
    }
}
