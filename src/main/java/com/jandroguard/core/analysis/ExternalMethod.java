package com.jandroguard.core.analysis;

/**
 * ExternalMethod is a stub class for methods not part of the current Analysis.
 *
 * <p>There are two possibilities:</p>
 * <ol>
 *   <li>The method is defined in another DEX file not loaded into Analysis</li>
 *   <li>The method is an API method defined in the Android system</li>
 * </ol>
 *
 * <p>The only known information is class name, method name, and descriptor.</p>
 */
public class ExternalMethod {

    private final String className;
    private final String name;
    private final String descriptor;

    public ExternalMethod(String className, String name, String descriptor) {
        this.className = className;
        this.name = name;
        this.descriptor = descriptor;
    }

    public String getName() {
        return name;
    }

    public String getClassName() {
        return className;
    }

    public String getDescriptor() {
        return descriptor;
    }

    /**
     * Returns classname + name + descriptor, separated by spaces.
     */
    public String getFullName() {
        return className + " " + name + " " + descriptor;
    }

    /**
     * Returns a name usable for permission API lookup.
     * Format matches the JSON key format: "Lclass;-method-(param1 param2)retType"
     * where parameters are separated by spaces (Python-style descriptor).
     */
    public String getPermissionApiName() {
        return className + "-" + name + "-" + toSpacedDescriptor(descriptor);
    }

    /**
     * Converts a raw DEX descriptor like "(Ljava/lang/String;I)Z"
     * to the spaced format used in permission mappings: "(Ljava/lang/String; I)Z".
     * Each parameter type is separated by a space.
     */
    static String toSpacedDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) return desc;

        int parenOpen = desc.indexOf('(');
        int parenClose = desc.indexOf(')');
        if (parenOpen < 0 || parenClose < 0 || parenClose <= parenOpen + 1) {
            return desc;  // No params or malformed
        }

        String params = desc.substring(parenOpen + 1, parenClose);
        String retType = desc.substring(parenClose + 1);

        // Parse individual parameter types
        java.util.List<String> paramTypes = new java.util.ArrayList<>();
        int i = 0;
        while (i < params.length()) {
            int start = i;
            // Skip array dimensions
            while (i < params.length() && params.charAt(i) == '[') i++;
            if (i < params.length()) {
                if (params.charAt(i) == 'L') {
                    // Object type: read until ';'
                    int semi = params.indexOf(';', i);
                    if (semi >= 0) {
                        i = semi + 1;
                    } else {
                        i = params.length();
                    }
                } else {
                    // Primitive type: single char
                    i++;
                }
            }
            paramTypes.add(params.substring(start, i));
        }

        return "(" + String.join(" ", paramTypes) + ")" + retType;
    }

    /**
     * External methods have unknown access flags.
     */
    public String getAccessFlagsString() {
        return "";
    }

    @Override
    public String toString() {
        return className + "->" + name + descriptor;
    }
}
