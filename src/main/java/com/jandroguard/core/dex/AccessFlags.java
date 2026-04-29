package com.jandroguard.core.dex;

import java.util.*;

/**
 * DEX Access Flags.
 * https://source.android.com/devices/tech/dalvik/dex-format#access-flags
 */
public final class AccessFlags {
    public static final int ACC_PUBLIC       = 0x0001;
    public static final int ACC_PRIVATE      = 0x0002;
    public static final int ACC_PROTECTED    = 0x0004;
    public static final int ACC_STATIC       = 0x0008;
    public static final int ACC_FINAL        = 0x0010;
    public static final int ACC_SYNCHRONIZED = 0x0020;
    public static final int ACC_BRIDGE       = 0x0040;
    public static final int ACC_VARARGS      = 0x0080;
    public static final int ACC_NATIVE       = 0x0100;
    public static final int ACC_INTERFACE    = 0x0200;
    public static final int ACC_ABSTRACT     = 0x0400;
    public static final int ACC_STRICTFP     = 0x0800;
    public static final int ACC_SYNTHETIC    = 0x1000;
    public static final int ACC_ENUM         = 0x4000;
    public static final int ACC_CONSTRUCTOR  = 0x10000;
    public static final int ACC_DECLARED_SYNCHRONIZED = 0x20000;

    private static final Map<Integer, String> FLAG_NAMES;

    static {
        LinkedHashMap<Integer, String> map = new LinkedHashMap<>();
        map.put(ACC_PUBLIC, "public");
        map.put(ACC_PRIVATE, "private");
        map.put(ACC_PROTECTED, "protected");
        map.put(ACC_STATIC, "static");
        map.put(ACC_FINAL, "final");
        map.put(ACC_SYNCHRONIZED, "synchronized");
        map.put(ACC_BRIDGE, "bridge");
        map.put(ACC_VARARGS, "varargs");
        map.put(ACC_NATIVE, "native");
        map.put(ACC_INTERFACE, "interface");
        map.put(ACC_ABSTRACT, "abstract");
        map.put(ACC_STRICTFP, "strictfp");
        map.put(ACC_SYNTHETIC, "synthetic");
        map.put(ACC_ENUM, "enum");
        map.put(ACC_CONSTRUCTOR, "constructor");
        map.put(ACC_DECLARED_SYNCHRONIZED, "synchronized");
        FLAG_NAMES = Collections.unmodifiableMap(map);
    }

    private AccessFlags() {}

    /**
     * Get the name for a single access flag value.
     */
    public static String getName(int flag) {
        return FLAG_NAMES.get(flag);
    }

    /**
     * Decompose a combined flags value into a list of flag names.
     */
    public static List<String> getNames(int flags) {
        List<String> names = new ArrayList<>();
        for (Map.Entry<Integer, String> entry : FLAG_NAMES.entrySet()) {
            if ((flags & entry.getKey()) != 0) {
                names.add(entry.getValue());
            }
        }
        return names;
    }

    /**
     * Format access flags into a space-separated string.
     */
    public static String formatFlags(int flags) {
        return String.join(" ", getNames(flags));
    }
}
