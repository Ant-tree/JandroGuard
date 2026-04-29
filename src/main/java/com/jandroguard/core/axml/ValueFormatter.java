package com.jandroguard.core.axml;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.IntFunction;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Formats resource values based on their type and data.
 * Ported from format_value() in androguard/core/axml/__init__.py.
 */
public final class ValueFormatter {

    private ValueFormatter() {}

    /**
     * Format a typed value to a human-readable string.
     *
     * @param type         the Res_value data type
     * @param data         the Res_value data
     * @param lookupString function to resolve string pool indices; may be null
     * @return formatted string representation
     */
    public static String formatValue(int type, int data, IntFunction<String> lookupString) {
        // Package prefix for android framework references
        String fmtPackage = (data >> 24) == 1 ? "android:" : "";

        if (type == TYPE_STRING) {
            if (lookupString != null) {
                return lookupString.apply(data);
            }
            return "<string>";
        }

        if (type == TYPE_ATTRIBUTE) {
            return String.format("?%s%08X", fmtPackage, data);
        }

        if (type == TYPE_REFERENCE) {
            return String.format("@%s%08X", fmtPackage, data);
        }

        if (type == TYPE_FLOAT) {
            float f = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(data).flip().getFloat();
            return String.format("%f", f);
        }

        if (type == TYPE_INT_HEX) {
            return String.format("0x%08X", data);
        }

        if (type == TYPE_INT_BOOLEAN) {
            return data == 0 ? "false" : "true";
        }

        if (type == TYPE_DIMENSION) {
            int unitIdx = data & COMPLEX_UNIT_MASK;
            String unit = unitIdx < DIMENSION_UNITS.length ? DIMENSION_UNITS[unitIdx] : "?";
            return String.format("%f%s", complexToFloat(data), unit);
        }

        if (type == TYPE_FRACTION) {
            int unitIdx = data & COMPLEX_UNIT_MASK;
            String unit = unitIdx < FRACTION_UNITS.length ? FRACTION_UNITS[unitIdx] : "?";
            return String.format("%f%s", complexToFloat(data) * 100, unit);
        }

        if (type >= TYPE_FIRST_COLOR_INT && type <= TYPE_LAST_COLOR_INT) {
            return String.format("#%08X", data);
        }

        if (type >= TYPE_FIRST_INT && type <= TYPE_LAST_INT) {
            int signed = data > 0x7FFFFFFF ? (int) ((0x7FFFFFFFL & data) - 0x80000000L) : data;
            return String.valueOf(signed);
        }

        return String.format("<0x%X, type 0x%02X>", data, type);
    }

    /**
     * Format a value without string lookup.
     */
    public static String formatValue(int type, int data) {
        return formatValue(type, data, null);
    }
}
