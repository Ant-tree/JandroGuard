package com.jandroguard.core.dex;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Bytecode utility functions.
 * Converted from androguard/core/bytecode.py.
 *
 * Note: Visualization/pretty-print functions (PrettyShow, method2dot, method2format,
 * method2json, etc.) are omitted from the library JAR. They can be added as an
 * optional module if needed.
 */
public final class BytecodeUtil {

    private BytecodeUtil() {}

    /**
     * Convert an object to a byte array, equivalent to Python's object_to_bytes.
     */
    public static byte[] objectToBytes(Object obj) {
        if (obj == null) {
            return new byte[0];
        }
        if (obj instanceof String) {
            String s = (String) obj;
            return s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
        if (obj instanceof Boolean) {
            return new byte[0];
        }
        if (obj instanceof Integer) {
            Integer i = (Integer) obj;
            ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(i);
            return buf.array();
        }
        if (obj instanceof Long) {
            Long l = (Long) obj;
            ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(l.intValue());
            return buf.array();
        }
        if (obj instanceof byte[]) {
            byte[] bytes = (byte[]) obj;
            return bytes;
        }
        if (obj instanceof RawSerializable) {
            RawSerializable raw = (RawSerializable) obj;
            return raw.getRaw();
        }
        throw new IllegalArgumentException("Cannot convert " + obj.getClass().getName() + " to bytes");
    }

    /**
     * Transform a Java class name into the typed variant found in DEX files.
     * Example: "java.lang.Object" -> "Ljava/lang/Object;"
     */
    public static String formatClassToJava(String className) {
        return "L" + className.replace('.', '/') + ";";
    }

    /**
     * Transform a typed class name into a form usable as a Java identifier.
     * Example: "Lfoo/bar/foo/Barfoo$InnerClass;" -> "Lfoo_bar_foo_Barfoo_InnerClass"
     */
    public static String formatClassToIdentifier(String className) {
        String result = className;
        if (result.endsWith(";")) {
            result = result.substring(0, result.length() - 1);
        }
        result = result.replace('/', '_');
        result = result.replace('$', '_');
        return result;
    }

    /**
     * Return package and class name from a typed variant name.
     * Example: "Ljava/lang/Object;" -> ["java.lang", "Object"]
     *          "LSomeClass;"        -> ["", "SomeClass"]
     *
     * @return String array of [packageName, className]
     */
    public static String[] getPackageClassName(String name) {
        if (name == null || name.isEmpty() || name.charAt(name.length() - 1) != ';') {
            throw new IllegalArgumentException(
                    "The name '" + name + "' does not look like a typed name!");
        }

        // Strip leading array markers
        int start = 0;
        while (start < name.length() && name.charAt(start) == '[') {
            start++;
        }
        name = name.substring(start);

        if (name.charAt(0) != 'L') {
            throw new IllegalArgumentException(
                    "The name '" + name + "' does not look like a typed name!");
        }

        // Remove L prefix and ; suffix
        name = name.substring(1, name.length() - 1);

        int lastSlash = name.lastIndexOf('/');
        if (lastSlash < 0) {
            return new String[]{"", name};
        }

        String packageName = name.substring(0, lastSlash).replace('/', '.');
        String clsName = name.substring(lastSlash + 1);
        return new String[]{packageName, clsName};
    }

    /**
     * Transform a method name into a valid identifier form.
     * Example: "<clinit>" -> "clinit"
     */
    public static String formatNameToIdentifier(String name) {
        return name.replace("<", "").replace(">", "").replace("$", "_");
    }

    /**
     * Format a descriptor into a form usable as an identifier.
     * Example: "(Ljava/lang/Long; Z)V" -> "Ljava_lang_LongZV"
     */
    public static String formatDescriptorToIdentifier(String descriptor) {
        return descriptor
                .replace("/", "_")
                .replace(";", "")
                .replace("[", "")
                .replace("(", "")
                .replace(")", "")
                .replace(" ", "")
                .replace("$", "");
    }

    /**
     * Interface for objects that can serialize to raw bytes.
     */
    public interface RawSerializable {
        byte[] getRaw();
    }
}
