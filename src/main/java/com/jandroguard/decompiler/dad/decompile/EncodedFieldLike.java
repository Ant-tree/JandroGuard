package com.jandroguard.decompiler.dad.decompile;

/**
 * Adapter for JandroGuard's {@code core.dex.EncodedField}.  Used by
 * {@link DvClass} to render the class's field declarations (default
 * Java source emission) and AST entries (JSON-AST mode).
 */
public interface EncodedFieldLike {

    /** {@code field.get_class_name()} – class descriptor. */
    String getClassName();

    /** {@code field.get_name()} – field name. */
    String getName();

    /** {@code field.get_descriptor()} – field type descriptor. */
    String getDescriptor();

    /** {@code field.get_access_flags()} – access bitmap. */
    int getAccessFlags();

    /** {@code field.proto} – type-shorthand letter ({@code I}, {@code Z}, …). */
    String getProto();

    /**
     * {@code field.get_init_value()} / {@code field.init_value} – the
     * compile-time initializer for static final fields, or {@code null}
     * when the field is uninitialised at the class-def level.
     */
    Object getInitValue();
}
