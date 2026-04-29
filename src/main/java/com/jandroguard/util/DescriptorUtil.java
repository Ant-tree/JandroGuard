package com.jandroguard.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Helpers for translating between Java's no-space DEX descriptor (e.g.
 * {@code (ILandroid/view/MenuItem;)Z}) and androguard's space-separated
 * variant ({@code (I Landroid/view/MenuItem;)Z}).
 *
 * <p>androguard prints, exports and hashes call graphs using the spaced
 * form, so any place we emit a descriptor that needs to match upstream
 * (GML labels, parity hashes, …) routes through here.</p>
 */
public final class DescriptorUtil {

    private DescriptorUtil() {}

    /**
     * Convert an unspaced DEX descriptor to androguard's space-separated
     * form.  Returns the input unchanged when the descriptor is null,
     * empty, or already malformed.
     */
    public static String spacedDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) return desc;
        int parenOpen = desc.indexOf('(');
        int parenClose = desc.indexOf(')');
        if (parenOpen < 0 || parenClose < 0 || parenClose <= parenOpen + 1) {
            return desc;
        }
        String params = desc.substring(parenOpen + 1, parenClose);
        String ret = desc.substring(parenClose + 1);
        List<String> parts = new ArrayList<>();
        int i = 0;
        while (i < params.length()) {
            int start = i;
            while (i < params.length() && params.charAt(i) == '[') i++;
            if (i < params.length()) {
                if (params.charAt(i) == 'L') {
                    int semi = params.indexOf(';', i);
                    if (semi >= 0) i = semi + 1;
                    else i = params.length();
                } else {
                    i++;
                }
            }
            parts.add(params.substring(start, i));
        }
        return "(" + String.join(" ", parts) + ")" + ret;
    }
}
