package com.noname81.lmt;

/**
 * How the "Show and scale app images" and "Show and scale user images" settings are stored. Both
 * hold one int, so a size and a color mode share it:
 *
 * <ul>
 *   <li>{@code 0}: off.
 *   <li>{@code 1}: {@link #DEFAULT_DP} dp, original colors (the upstream default).
 *   <li>{@code 2}: {@link #DEFAULT_DP} dp, tinted with the icon color.
 *   <li>{@code 3} and up: that many px, tinted. Upstream's custom size.
 *   <li>Negative: that many px, original colors ({@code -132} is 132 px).
 * </ul>
 *
 * Existing settings and backups keep working because only the negative range is new.
 */
final class ImageScale {
    /** The size, in dp, that values 1 and 2 scale to. */
    static final int DEFAULT_DP = 35;

    static final int MIN_PX = 3;
    static final int MAX_PX = 256;

    /** What switching the setting on picks when nothing was chosen before: value 1. */
    static final int FIRST_ON = 1;

    private ImageScale() {}

    static boolean isOn(int value) {
        return value != 0;
    }

    /** Whether the images keep their own colors instead of taking the pie's icon color. */
    static boolean isOriginalColors(int value) {
        return value == 1 || value < 0;
    }

    /** The size in px, always within {@link #MIN_PX} to {@link #MAX_PX}. */
    static int px(int value, float density) {
        int px;
        if (value < 0) {
            px = -value;
        } else if (value >= MIN_PX) {
            px = value;
        } else {
            px = defaultPx(density);
        }
        return clamp(px);
    }

    /** {@link #DEFAULT_DP} dp in px, the size values 1 and 2 give. */
    static int defaultPx(float density) {
        return clamp(Math.round(DEFAULT_DP * density));
    }

    static int encode(boolean originalColors, int px) {
        int size = clamp(px);
        return originalColors ? -size : size;
    }

    /** "Original colors, 96 px", or "Disabled". */
    static String summary(int value, float density) {
        if (!isOn(value)) {
            return "Disabled";
        }
        return (isOriginalColors(value) ? "Original colors" : "Tinted with the icon color")
                + ", "
                + px(value, density)
                + " px";
    }

    private static int clamp(int px) {
        return Math.max(MIN_PX, Math.min(MAX_PX, px));
    }
}
