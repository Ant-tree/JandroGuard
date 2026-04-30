package com.jandroguard.decompiler.dad.decompile;

import java.util.List;

/**
 * Adapter that bridges JandroGuard's {@code core.dex.ClassDefItem}
 * to the dad/ pipeline.  {@link DvClass} consumes this to walk a
 * class's methods + fields without coupling directly to JandroGuard's
 * core types – B14 supplies the implementation.
 */
public interface ClassDefItemLike {

    /** {@code dvclass.get_name()} – class descriptor (Lcom/foo/Bar;). */
    String getName();

    /** {@code dvclass.get_access_flags()} – class access bitmap. */
    int getAccessFlags();

    /** {@code dvclass.get_superclassname()} – super class descriptor or {@code null}. */
    String getSuperclassName();

    /** {@code dvclass.get_interfaces()} – list of interface descriptors (may be empty). */
    List<String> getInterfaces();

    /** {@code dvclass.get_methods()} – list of {@link MethodAnalysisLike} for the class's methods. */
    List<MethodAnalysisLike> getMethods();

    /** {@code dvclass.get_fields()} – list of {@link EncodedFieldLike} for the class's fields. */
    List<EncodedFieldLike> getFields();
}
