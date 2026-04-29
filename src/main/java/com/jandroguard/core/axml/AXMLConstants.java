package com.jandroguard.core.axml;

/**
 * Constants for Android binary XML (AXML) and Android resource table (ARSC) parsing.
 *
 * Combines constants from:
 * - androguard/core/axml/types.py (resource value types)
 * - androguard/core/axml/__init__.py (chunk types, string pool flags, attribute indices, etc.)
 *
 * References:
 * - http://androidxref.com/9.0.0_r3/xref/frameworks/base/libs/androidfw/include/androidfw/ResourceTypes.h
 * - http://aospxref.com/android-13.0.0_r3/xref/frameworks/native/include/android/configuration.h
 */
public final class AXMLConstants {

    private AXMLConstants() {}

    // ========================================================================
    // Resource value types (from types.py / Res_value)
    // ========================================================================

    /** The 'data' is either 0 or 1, specifying this resource is either undefined or empty */
    public static final int TYPE_NULL = 0x00;
    /** The 'data' holds a ResTable_ref, a reference to another resource table entry */
    public static final int TYPE_REFERENCE = 0x01;
    /** The 'data' holds an attribute resource identifier */
    public static final int TYPE_ATTRIBUTE = 0x02;
    /** The 'data' holds an index into the containing resource table's global value string pool */
    public static final int TYPE_STRING = 0x03;
    /** The 'data' holds a single-precision floating point number */
    public static final int TYPE_FLOAT = 0x04;
    /** The 'data' holds a complex number encoding a dimension value, such as "100in" */
    public static final int TYPE_DIMENSION = 0x05;
    /** The 'data' holds a complex number encoding a fraction of a container */
    public static final int TYPE_FRACTION = 0x06;
    /** The 'data' holds a dynamic ResTable_ref */
    public static final int TYPE_DYNAMIC_REFERENCE = 0x07;
    /** The 'data' holds a dynamic attribute resource identifier */
    public static final int TYPE_DYNAMIC_ATTRIBUTE = 0x08;
    /** The 'data' is a raw integer value of the form n..n */
    public static final int TYPE_INT_DEC = 0x10;
    /** The 'data' is a raw integer value of the form 0xn..n */
    public static final int TYPE_INT_HEX = 0x11;
    /** The 'data' is either 0 or 1, for input "false" or "true" respectively */
    public static final int TYPE_INT_BOOLEAN = 0x12;
    /** The 'data' is a raw integer value of the form #aarrggbb */
    public static final int TYPE_INT_COLOR_ARGB8 = 0x1C;
    /** The 'data' is a raw integer value of the form #rrggbb */
    public static final int TYPE_INT_COLOR_RGB8 = 0x1D;
    /** The 'data' is a raw integer value of the form #argb */
    public static final int TYPE_INT_COLOR_ARGB4 = 0x1E;
    /** The 'data' is a raw integer value of the form #rgb */
    public static final int TYPE_INT_COLOR_RGB4 = 0x1F;

    public static final int TYPE_FIRST_INT = TYPE_INT_DEC;
    public static final int TYPE_LAST_INT = TYPE_INT_COLOR_RGB4;
    public static final int TYPE_FIRST_COLOR_INT = TYPE_INT_COLOR_ARGB8;
    public static final int TYPE_LAST_COLOR_INT = TYPE_INT_COLOR_RGB4;

    // ========================================================================
    // Chunk type constants (RES_*)
    // ========================================================================

    public static final int RES_NULL_TYPE = 0x0000;
    public static final int RES_STRING_POOL_TYPE = 0x0001;
    public static final int RES_TABLE_TYPE = 0x0002;
    public static final int RES_XML_TYPE = 0x0003;

    // Chunk types in RES_XML_TYPE
    public static final int RES_XML_FIRST_CHUNK_TYPE = 0x0100;
    public static final int RES_XML_START_NAMESPACE_TYPE = 0x0100;
    public static final int RES_XML_END_NAMESPACE_TYPE = 0x0101;
    public static final int RES_XML_START_ELEMENT_TYPE = 0x0102;
    public static final int RES_XML_END_ELEMENT_TYPE = 0x0103;
    public static final int RES_XML_CDATA_TYPE = 0x0104;
    public static final int RES_XML_LAST_CHUNK_TYPE = 0x017F;

    // Resource Map
    public static final int RES_XML_RESOURCE_MAP_TYPE = 0x0180;

    // Chunk types in RES_TABLE_TYPE
    public static final int RES_TABLE_PACKAGE_TYPE = 0x0200;
    public static final int RES_TABLE_TYPE_TYPE = 0x0201;
    public static final int RES_TABLE_TYPE_SPEC_TYPE = 0x0202;
    public static final int RES_TABLE_LIBRARY_TYPE = 0x0203;
    public static final int RES_TABLE_OVERLAYABLE_TYPE = 0x0204;
    public static final int RES_TABLE_OVERLAYABLE_POLICY_TYPE = 0x0205;
    public static final int RES_TABLE_STAGED_ALIAS_TYPE = 0x0206;

    // ========================================================================
    // String Pool flags
    // ========================================================================

    public static final int SORTED_FLAG = 1 << 0;
    public static final int UTF8_FLAG = 1 << 8;

    // ========================================================================
    // Attribute indices (within the flat attribute array)
    // ========================================================================

    public static final int ATTRIBUTE_IX_NAMESPACE_URI = 0;
    public static final int ATTRIBUTE_IX_NAME = 1;
    public static final int ATTRIBUTE_IX_VALUE_STRING = 2;
    public static final int ATTRIBUTE_IX_VALUE_TYPE = 3;
    public static final int ATTRIBUTE_IX_VALUE_DATA = 4;
    public static final int ATTRIBUTE_LENGTH = 5;

    // ========================================================================
    // Parser event types
    // ========================================================================

    public static final int START_DOCUMENT = 0;
    public static final int END_DOCUMENT = 1;
    public static final int START_TAG = 2;
    public static final int END_TAG = 3;
    public static final int TEXT = 4;

    // ========================================================================
    // Complex data: unit/radix
    // ========================================================================

    public static final int COMPLEX_UNIT_MASK = 0x0F;

    public static final float[] RADIX_MULTS = {
            0.00390625f, 3.051758E-005f, 1.192093E-007f, 4.656613E-010f
    };

    public static final String[] DIMENSION_UNITS = {
            "px", "dip", "sp", "pt", "in", "mm"
    };

    public static final String[] FRACTION_UNITS = {
            "%", "%p"
    };

    // ========================================================================
    // TYPE_TABLE: mapping from type int to type name string
    // ========================================================================

    public static final String[] TYPE_TABLE = {
            "TYPE_NULL",             // 0x00
            "TYPE_REFERENCE",        // 0x01
            "TYPE_ATTRIBUTE",        // 0x02
            "TYPE_STRING",           // 0x03
            "TYPE_FLOAT",            // 0x04
            "TYPE_DIMENSION",        // 0x05
            "TYPE_FRACTION",         // 0x06
            "TYPE_DYNAMIC_REFERENCE",// 0x07
            "TYPE_DYNAMIC_ATTRIBUTE" // 0x08
    };

    /**
     * Get the type name for a given data type.
     */
    public static String getTypeName(int dataType) {
        if (dataType >= 0 && dataType < TYPE_TABLE.length) {
            return TYPE_TABLE[dataType];
        }
        if (dataType == TYPE_INT_DEC) return "TYPE_INT_DEC";
        if (dataType == TYPE_INT_HEX) return "TYPE_INT_HEX";
        if (dataType == TYPE_INT_BOOLEAN) return "TYPE_INT_BOOLEAN";
        if (dataType == TYPE_INT_COLOR_ARGB8) return "TYPE_INT_COLOR_ARGB8";
        if (dataType == TYPE_INT_COLOR_RGB8) return "TYPE_INT_COLOR_RGB8";
        if (dataType == TYPE_INT_COLOR_ARGB4) return "TYPE_INT_COLOR_ARGB4";
        if (dataType == TYPE_INT_COLOR_RGB4) return "TYPE_INT_COLOR_RGB4";
        return String.format("0x%02x", dataType);
    }

    // ========================================================================
    // Configuration constants (from android/configuration.h)
    // ========================================================================

    // --- Orientation ---
    public static final int ORIENTATION_ANY = 0x0000;
    public static final int ORIENTATION_PORT = 0x0001;
    public static final int ORIENTATION_LAND = 0x0002;
    public static final int ORIENTATION_SQUARE = 0x0003;

    // --- Touchscreen ---
    public static final int TOUCHSCREEN_ANY = 0x0000;
    public static final int TOUCHSCREEN_NOTOUCH = 0x0001;
    public static final int TOUCHSCREEN_STYLUS = 0x0002;
    public static final int TOUCHSCREEN_FINGER = 0x0003;

    // --- Density ---
    public static final int DENSITY_DEFAULT = 0;
    public static final int DENSITY_LOW = 120;
    public static final int DENSITY_MEDIUM = 160;
    public static final int DENSITY_TV = 213;
    public static final int DENSITY_HIGH = 240;
    public static final int DENSITY_XHIGH = 320;
    public static final int DENSITY_XXHIGH = 480;
    public static final int DENSITY_XXXHIGH = 640;
    public static final int DENSITY_ANY = 0xFFFE;
    public static final int DENSITY_NONE = 0xFFFF;

    // --- Keyboard ---
    public static final int KEYBOARD_ANY = 0x0000;
    public static final int KEYBOARD_NOKEYS = 0x0001;
    public static final int KEYBOARD_QWERTY = 0x0002;
    public static final int KEYBOARD_12KEY = 0x0003;

    // --- Navigation ---
    public static final int NAVIGATION_ANY = 0x0000;
    public static final int NAVIGATION_NONAV = 0x0001;
    public static final int NAVIGATION_DPAD = 0x0002;
    public static final int NAVIGATION_TRACKBALL = 0x0003;
    public static final int NAVIGATION_WHEEL = 0x0004;

    // --- Keys hidden ---
    public static final int MASK_KEYSHIDDEN = 0x0003;
    public static final int KEYSHIDDEN_ANY = 0x0000;
    public static final int KEYSHIDDEN_NO = 0x0001;
    public static final int KEYSHIDDEN_YES = 0x0002;
    public static final int KEYSHIDDEN_SOFT = 0x0003;

    // --- Nav hidden ---
    public static final int MASK_NAVHIDDEN = 0x000C;
    public static final int SHIFT_NAVHIDDEN = 2;
    public static final int NAVHIDDEN_ANY = 0x0000;
    public static final int NAVHIDDEN_NO = 0x0001 << SHIFT_NAVHIDDEN;
    public static final int NAVHIDDEN_YES = 0x0002 << SHIFT_NAVHIDDEN;

    // --- Screen size ---
    public static final int MASK_SCREENSIZE = 0x0F;
    public static final int SCREENSIZE_ANY = 0x00;
    public static final int SCREENSIZE_SMALL = 0x01;
    public static final int SCREENSIZE_NORMAL = 0x02;
    public static final int SCREENSIZE_LARGE = 0x03;
    public static final int SCREENSIZE_XLARGE = 0x04;

    // --- Screen long ---
    public static final int MASK_SCREENLONG = 0x30;
    public static final int SHIFT_SCREENLONG = 4;
    public static final int SCREENLONG_ANY = 0x00;
    public static final int SCREENLONG_NO = 0x01 << SHIFT_SCREENLONG;
    public static final int SCREENLONG_YES = 0x02 << SHIFT_SCREENLONG;

    // --- Layout direction ---
    public static final int MASK_LAYOUTDIR = 0xC0;
    public static final int SHIFT_LAYOUTDIR = 6;
    public static final int LAYOUTDIR_ANY = 0x00;
    public static final int LAYOUTDIR_LTR = 0x01 << SHIFT_LAYOUTDIR;
    public static final int LAYOUTDIR_RTL = 0x02 << SHIFT_LAYOUTDIR;

    // --- Screen round ---
    public static final int MASK_SCREENROUND = 0x03;
    public static final int SCREENROUND_ANY = 0x00;
    public static final int SCREENROUND_NO = 0x01;
    public static final int SCREENROUND_YES = 0x02;

    // --- Wide color gamut ---
    public static final int MASK_WIDE_COLOR_GAMUT = 0x03;
    public static final int WIDE_COLOR_GAMUT_ANY = 0x00;
    public static final int WIDE_COLOR_GAMUT_NO = 0x01;
    public static final int WIDE_COLOR_GAMUT_YES = 0x02;

    // --- HDR ---
    public static final int MASK_HDR = 0x0C;
    public static final int SHIFT_HDR = 2;
    public static final int HDR_ANY = 0x00;
    public static final int HDR_NO = 0x01 << SHIFT_HDR;
    public static final int HDR_YES = 0x02 << SHIFT_HDR;

    // --- UI mode type ---
    public static final int MASK_UI_MODE_TYPE = 0x0F;
    public static final int UI_MODE_TYPE_ANY = 0x00;
    public static final int UI_MODE_TYPE_NORMAL = 0x01;
    public static final int UI_MODE_TYPE_DESK = 0x02;
    public static final int UI_MODE_TYPE_CAR = 0x03;
    public static final int UI_MODE_TYPE_TELEVISION = 0x04;
    public static final int UI_MODE_TYPE_APPLIANCE = 0x05;
    public static final int UI_MODE_TYPE_WATCH = 0x06;
    public static final int UI_MODE_TYPE_VR_HEADSET = 0x07;

    // --- UI mode night ---
    public static final int MASK_UI_MODE_NIGHT = 0x30;
    public static final int SHIFT_UI_MODE_NIGHT = 4;
    public static final int UI_MODE_NIGHT_ANY = 0x00;
    public static final int UI_MODE_NIGHT_NO = 0x01 << SHIFT_UI_MODE_NIGHT;
    public static final int UI_MODE_NIGHT_YES = 0x02 << SHIFT_UI_MODE_NIGHT;

    // --- Sparse/Offset flags for RES_TABLE_TYPE ---
    public static final int FLAG_SPARSE = 0x01;
    public static final int FLAG_OFFSET16 = 0x02;
    public static final int NO_ENTRY_16 = 0xFFFF;
    public static final long NO_ENTRY_32 = 0xFFFFFFFFL;

    // ========================================================================
    // complexToFloat conversion
    // ========================================================================

    /**
     * Decode a complex/dimension value to a float.
     * Ported from Android's ResourceTypes.cpp complexToFloat.
     */
    public static float complexToFloat(int complex) {
        return (complex & 0xFFFFFF00) * RADIX_MULTS[(complex >> 4) & 3];
    }
}
