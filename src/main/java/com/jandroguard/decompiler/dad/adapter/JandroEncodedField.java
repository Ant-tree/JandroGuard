package com.jandroguard.decompiler.dad.adapter;

import com.jandroguard.core.dex.EncodedField;
import com.jandroguard.decompiler.dad.decompile.EncodedFieldLike;

/**
 * Adapts a JandroGuard {@link EncodedField} to the dad/
 * {@link EncodedFieldLike} contract.
 */
public class JandroEncodedField implements EncodedFieldLike {

    public final EncodedField raw;

    public JandroEncodedField(EncodedField raw) {
        this.raw = raw;
    }

    @Override public String getClassName()  { return raw.getClassName(); }
    @Override public String getName()       { return raw.getName(); }
    @Override public String getDescriptor() { return raw.getDescriptor(); }
    @Override public int getAccessFlags()   { return raw.getAccessFlags(); }
    @Override public Object getInitValue()  { return raw.getInitValue(); }

    /**
     * Python's {@code field.proto} returns the single-character
     * primitive descriptor when the field is a primitive ({@code I},
     * {@code Z}, {@code B}, …) or the full descriptor for objects /
     * arrays.  Match by returning the full descriptor – downstream
     * code only does {@code field.proto == 'B'} comparisons, which
     * naturally only matches for one-char primitives.
     */
    @Override public String getProto() { return raw.getDescriptor(); }
}
