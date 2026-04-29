package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Represents a ResTable_config structure.
 * Contains device configuration for resource selection (locale, density, orientation, etc.).
 *
 * See ResourceTypes.h#911
 */
public class ARSCResTableConfig {

    private static final Logger logger = LoggerFactory.getLogger(ARSCResTableConfig.class);

    private static ARSCResTableConfig DEFAULT;

    private int start;
    private int size;
    private int imsi;
    private int locale;
    private int screenType;
    private int input;
    private int screenSize;
    private int version;
    private int screenConfig;
    private int screenSizeDp;
    private int screenConfig2;

    /**
     * Get the default (all-zeros) config.
     */
    public static ARSCResTableConfig defaultConfig() {
        if (DEFAULT == null) {
            DEFAULT = new ARSCResTableConfig();
        }
        return DEFAULT;
    }

    /** Default constructor: all fields zero. */
    private ARSCResTableConfig() {
        this.start = 0;
        this.size = 0;
        this.imsi = 0;
        this.locale = 0;
        this.screenType = 0;
        this.input = 0;
        this.screenSize = 0;
        this.version = 0;
        this.screenConfig = 0;
        this.screenSizeDp = 0;
        this.screenConfig2 = 0;
    }

    /**
     * Parse from buffer.
     */
    public ARSCResTableConfig(ByteBuffer buf) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.start = buf.position();

        this.size = buf.getInt();
        this.imsi = buf.getInt();
        this.locale = buf.getInt();
        this.screenType = buf.getInt();

        this.input = size >= 20 ? buf.getInt() : 0;
        this.screenSize = size >= 24 ? buf.getInt() : 0;
        this.version = size >= 28 ? buf.getInt() : 0;
        this.screenConfig = size >= 32 ? buf.getInt() : 0;
        this.screenSizeDp = size >= 36 ? buf.getInt() : 0;

        // localeScript (4 bytes) + localeVariant (8 bytes) - skip if present
        if (size >= 40) {
            buf.getInt(); // localeScript
        }
        if (size >= 44) {
            buf.getLong(); // localeVariant (8 bytes)
        }

        this.screenConfig2 = size >= 52 ? buf.getInt() : 0;

        // Skip any remaining padding
        int read = buf.position() - this.start;
        int remaining = this.size - read;
        if (remaining > 0) {
            buf.position(buf.position() + remaining);
        }
    }

    // --- Language/Region ---

    public String getLanguageAndRegion() {
        if (locale != 0) {
            String language = unpackLanguageOrRegion(
                    locale & 0xFF, (locale >> 8) & 0xFF, 'a');
            String region = unpackLanguageOrRegion(
                    (locale >> 16) & 0xFF, (locale >> 24) & 0xFF, '0');
            return region.isEmpty() ? language : language + "-r" + region;
        }
        return "\0\0";
    }

    private String unpackLanguageOrRegion(int b0, int b1, char charBase) {
        if ((b0 & 0x80) != 0) {
            // Packed 3-letter code
            int first = b1 & 0x1F;
            int second = ((b1 & 0xE0) >> 5) + ((b0 & 0x03) << 3);
            int third = (b0 & 0x7C) >> 2;
            return "" + (char) (first + charBase) + (char) (second + charBase) + (char) (third + charBase);
        } else {
            StringBuilder sb = new StringBuilder();
            if (b0 != 0) sb.append((char) b0);
            if (b1 != 0) sb.append((char) b1);
            return sb.toString();
        }
    }

    // --- Qualifier string ---

    /**
     * Return resource qualifier string (e.g., "hdpi-v4", "en-rUS-ldpi").
     */
    public String getQualifier() {
        List<String> res = new ArrayList<>();

        int mcc = imsi & 0xFFFF;
        int mnc = (imsi >>> 16) & 0xFFFF;
        if (mcc != 0) res.add("mcc" + mcc);
        if (mnc != 0) res.add("mnc" + mnc);

        if (locale != 0) res.add(getLanguageAndRegion());

        int screenLayout = screenConfig & 0xFF;
        if ((screenLayout & MASK_LAYOUTDIR) != 0) {
            int ld = screenLayout & MASK_LAYOUTDIR;
            if (ld == LAYOUTDIR_LTR) res.add("ldltr");
            else if (ld == LAYOUTDIR_RTL) res.add("ldrtl");
            else res.add("layoutDir_" + ld);
        }

        int swdp = (screenConfig >>> 16) & 0xFFFF;
        if (swdp != 0) res.add("sw" + swdp + "dp");

        int wdp = screenSizeDp & 0xFFFF;
        int hdp = (screenSizeDp >>> 16) & 0xFFFF;
        if (wdp != 0) res.add("w" + wdp + "dp");
        if (hdp != 0) res.add("h" + hdp + "dp");

        if ((screenLayout & MASK_SCREENSIZE) != SCREENSIZE_ANY) {
            int ss = screenLayout & MASK_SCREENSIZE;
            switch (ss) {
                case SCREENSIZE_SMALL:
                    res.add("small");
                    break;
                case SCREENSIZE_NORMAL:
                    res.add("normal");
                    break;
                case SCREENSIZE_LARGE:
                    res.add("large");
                    break;
                case SCREENSIZE_XLARGE:
                    res.add("xlarge");
                    break;
                default:
                    res.add("screenLayoutSize_" + ss);
                    break;
            }
        }

        if ((screenLayout & MASK_SCREENLONG) != 0) {
            int sl = screenLayout & MASK_SCREENLONG;
            if (sl == SCREENLONG_NO) res.add("notlong");
            else if (sl == SCREENLONG_YES) res.add("long");
            else res.add("screenLayoutLong_" + sl);
        }

        int screenLayout2 = screenConfig2 & 0xFF;
        if ((screenLayout2 & MASK_SCREENROUND) != 0) {
            int sr = screenLayout2 & MASK_SCREENROUND;
            if (sr == SCREENROUND_NO) res.add("notround");
            else if (sr == SCREENROUND_YES) res.add("round");
            else res.add("screenRound_" + sr);
        }

        int colorMode = (screenConfig2 >>> 8) & 0xFF;
        if ((colorMode & MASK_WIDE_COLOR_GAMUT) != 0) {
            int wcg = colorMode & MASK_WIDE_COLOR_GAMUT;
            if (wcg == WIDE_COLOR_GAMUT_NO) res.add("nowidecg");
            else if (wcg == WIDE_COLOR_GAMUT_YES) res.add("widecg");
            else res.add("wideColorGamut_" + wcg);
        }
        if ((colorMode & MASK_HDR) != 0) {
            int h = colorMode & MASK_HDR;
            if (h == HDR_NO) res.add("lowdr");
            else if (h == HDR_YES) res.add("highdr");
            else res.add("hdr_" + h);
        }

        int orientation = screenType & 0xFF;
        if (orientation != ORIENTATION_ANY) {
            switch (orientation) {
                case ORIENTATION_PORT:
                    res.add("port");
                    break;
                case ORIENTATION_LAND:
                    res.add("land");
                    break;
                case ORIENTATION_SQUARE:
                    res.add("square");
                    break;
                default:
                    res.add("orientation_" + orientation);
                    break;
            }
        }

        int uiMode = (screenConfig >>> 8) & 0xFF;
        if ((uiMode & MASK_UI_MODE_TYPE) != UI_MODE_TYPE_ANY) {
            int umt = uiMode & MASK_UI_MODE_TYPE;
            switch (umt) {
                case UI_MODE_TYPE_DESK:
                    res.add("desk");
                    break;
                case UI_MODE_TYPE_CAR:
                    res.add("car");
                    break;
                case UI_MODE_TYPE_TELEVISION:
                    res.add("television");
                    break;
                case UI_MODE_TYPE_APPLIANCE:
                    res.add("appliance");
                    break;
                case UI_MODE_TYPE_WATCH:
                    res.add("watch");
                    break;
                case UI_MODE_TYPE_VR_HEADSET:
                    res.add("vrheadset");
                    break;
                default:
                    res.add("uiModeType_" + umt);
                    break;
            }
        }
        if ((uiMode & MASK_UI_MODE_NIGHT) != 0) {
            int umn = uiMode & MASK_UI_MODE_NIGHT;
            if (umn == UI_MODE_NIGHT_NO) res.add("notnight");
            else if (umn == UI_MODE_NIGHT_YES) res.add("night");
            else res.add("uiModeNight_" + umn);
        }

        int density = (screenType >>> 16) & 0xFFFF;
        if (density != DENSITY_DEFAULT) {
            switch (density) {
                case DENSITY_LOW:
                    res.add("ldpi");
                    break;
                case DENSITY_MEDIUM:
                    res.add("mdpi");
                    break;
                case DENSITY_TV:
                    res.add("tvdpi");
                    break;
                case DENSITY_HIGH:
                    res.add("hdpi");
                    break;
                case DENSITY_XHIGH:
                    res.add("xhdpi");
                    break;
                case DENSITY_XXHIGH:
                    res.add("xxhdpi");
                    break;
                case DENSITY_XXXHIGH:
                    res.add("xxxhdpi");
                    break;
                case DENSITY_NONE:
                    res.add("nodpi");
                    break;
                case DENSITY_ANY:
                    res.add("anydpi");
                    break;
                default:
                    res.add(density + "dpi");
                    break;
            }
        }

        int touchscreen = (screenType >>> 8) & 0xFF;
        if (touchscreen != TOUCHSCREEN_ANY) {
            switch (touchscreen) {
                case TOUCHSCREEN_NOTOUCH:
                    res.add("notouch");
                    break;
                case TOUCHSCREEN_FINGER:
                    res.add("finger");
                    break;
                case TOUCHSCREEN_STYLUS:
                    res.add("stylus");
                    break;
                default:
                    res.add("touchscreen_" + touchscreen);
                    break;
            }
        }

        int keyboard = input & 0xFF;
        int navigation = (input >>> 8) & 0xFF;
        int inputFlags = (input >>> 16) & 0xFF;

        if ((inputFlags & MASK_KEYSHIDDEN) != 0) {
            int kh = inputFlags & MASK_KEYSHIDDEN;
            switch (kh) {
                case KEYSHIDDEN_NO:
                    res.add("keysexposed");
                    break;
                case KEYSHIDDEN_YES:
                    res.add("keyshidden");
                    break;
                case KEYSHIDDEN_SOFT:
                    res.add("keyssoft");
                    break;
            }
        }
        if (keyboard != KEYBOARD_ANY) {
            switch (keyboard) {
                case KEYBOARD_NOKEYS:
                    res.add("nokeys");
                    break;
                case KEYBOARD_QWERTY:
                    res.add("qwerty");
                    break;
                case KEYBOARD_12KEY:
                    res.add("12key");
                    break;
                default:
                    res.add("keyboard_" + keyboard);
                    break;
            }
        }
        if ((inputFlags & MASK_NAVHIDDEN) != 0) {
            int nh = inputFlags & MASK_NAVHIDDEN;
            if (nh == NAVHIDDEN_NO) res.add("navexposed");
            else if (nh == NAVHIDDEN_YES) res.add("navhidden");
            else res.add("inputFlagsNavHidden_" + nh);
        }
        if (navigation != NAVIGATION_ANY) {
            switch (navigation) {
                case NAVIGATION_NONAV:
                    res.add("nonav");
                    break;
                case NAVIGATION_DPAD:
                    res.add("dpad");
                    break;
                case NAVIGATION_TRACKBALL:
                    res.add("trackball");
                    break;
                case NAVIGATION_WHEEL:
                    res.add("wheel");
                    break;
                default:
                    res.add("navigation_" + navigation);
                    break;
            }
        }

        if (screenSize != 0) {
            int sw = screenSize & 0xFFFF;
            int sh = (screenSize >>> 16) & 0xFFFF;
            res.add(sw + "x" + sh);
        }

        if (version != 0) {
            int sdk = version & 0xFFFF;
            int minor = (version >>> 16) & 0xFFFF;
            res.add("v" + sdk);
            if (minor != 0) res.add("." + minor);
        }

        return String.join("-", res);
    }

    public boolean isDefault() {
        return imsi == 0 && locale == 0 && screenType == 0 && input == 0
                && screenSize == 0 && version == 0 && screenConfig == 0
                && screenSizeDp == 0 && screenConfig2 == 0;
    }

    // --- Getters ---

    public int getImsi() { return imsi; }
    public int getLocale() { return locale; }
    public int getScreenType() { return screenType; }
    public int getInput() { return input; }
    public int getScreenSize() { return screenSize; }
    public int getVersion() { return version; }
    public int getScreenConfig() { return screenConfig; }
    public int getScreenSizeDp() { return screenSizeDp; }
    public int getScreenConfig2() { return screenConfig2; }
    public int getDensity() { return (screenType >>> 16) & 0xFFFF; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ARSCResTableConfig)) return false;
        ARSCResTableConfig c = (ARSCResTableConfig) o;
        return imsi == c.imsi && locale == c.locale && screenType == c.screenType
                && input == c.input && screenSize == c.screenSize && version == c.version
                && screenConfig == c.screenConfig && screenSizeDp == c.screenSizeDp
                && screenConfig2 == c.screenConfig2;
    }

    @Override
    public int hashCode() {
        return Objects.hash(imsi, locale, screenType, input, screenSize,
                version, screenConfig, screenSizeDp, screenConfig2);
    }

    @Override
    public String toString() {
        return String.format("<ARSCResTableConfig '%s'>", getQualifier());
    }
}
