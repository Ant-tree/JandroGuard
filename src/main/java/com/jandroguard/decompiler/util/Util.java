package com.jandroguard.decompiler.util;

import java.util.List;

/**
 * Facade for decompiler utility methods.
 * Delegates to DecompilerUtil for implementation.
 */
public final class Util {
    private Util() {}

    public static String getType(String typeDesc) {
        return DecompilerUtil.getType(typeDesc);
    }

    public static List<String> getParamsType(String descriptor) {
        return DecompilerUtil.getParamsType(descriptor);
    }

    public static int getTypeSize(String typeDesc) {
        return DecompilerUtil.getTypeSize(typeDesc);
    }

    public static String getAccessClass(int flags) {
        return DecompilerUtil.getAccessClass(flags);
    }

    public static String getAccessMethod(int flags) {
        return DecompilerUtil.getAccessMethod(flags);
    }

    public static String getAccessField(int flags) {
        return DecompilerUtil.getAccessField(flags);
    }
}
