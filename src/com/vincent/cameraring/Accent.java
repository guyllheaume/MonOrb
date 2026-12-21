package com.vincent.cameraring;

import android.content.SharedPreferences;
import android.graphics.Color;

/**
 * Single source for the app's thematic accent colour (bêta 1.4.0).
 * Stored as {@code accentColor}; read fresh wherever it is drawn, so a
 * change in Apparence shows immediately in the Monocle, the Board and
 * the settings. The battery ring and the Wi-Fi/cellular arcs keep the
 * colours Vincent chose in Précision — the accent never overwrites
 * them. The orb avatar's pupil keeps its original cyan.
 */
final class Accent {
    private Accent() {}

    static final int DEFAULT = Color.rgb(45, 212, 191); // turquoise #2DD4BF


    static int color(SharedPreferences prefs) {
        return Prefs.intValue(prefs, "accentColor", DEFAULT);
    }

    /** Date frame always follows the accent (P2, 17 déc. 2026): the
     *  colour selector and the accentDate exception are gone, only
     *  the dateFrame on/off switch remains. Old dateColor/accentDate
     *  prefs are simply no longer read. */
    static int dateColor(SharedPreferences prefs) {
        return color(prefs);
    }

    static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** Darkened variant for accent text/icons on light backgrounds. */
    static int darkened(int color) {
        return blend(color, Color.rgb(8, 18, 24), 0.42f);
    }

    /** Lightened variant for accent text on dark backgrounds. */
    static int lightened(int color) {
        return blend(color, Color.WHITE, 0.35f);
    }

    /** Accent text that stays readable on the settings background. */
    static int textOn(SharedPreferences prefs, boolean lightTheme) {
        int accent = color(prefs);
        return lightTheme ? darkened(accent) : accent;
    }

    /** Soft tinted background (chips) on light / dark settings. */
    static int tintBg(int accent, boolean lightTheme) {
        return lightTheme ? blend(accent, Color.WHITE, 0.84f)
                : blend(accent, Color.rgb(19, 25, 33), 0.78f);
    }

    /** Active Board card background: accent pulled into the card tone. */
    static int activeCardBg(int accent) {
        return blend(Color.rgb(28, 36, 46), accent, 0.30f);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Readable text colour on top of a filled accent surface. */
    static int onAccent(int accent) {
        return luminance(accent) > 0.32f ? Color.rgb(10, 18, 24) : Color.WHITE;
    }

    static float luminance(int color) {
        float r = channel(Color.red(color));
        float g = channel(Color.green(color));
        float b = channel(Color.blue(color));
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static float channel(int v) {
        float s = v / 255f;
        return s <= 0.03928f ? s / 12.92f
                : (float) Math.pow((s + 0.055f) / 1.055f, 2.4);
    }

    static String hex(int color) {
        return String.format(java.util.Locale.FRANCE, "#%02X%02X%02X",
                Color.red(color), Color.green(color), Color.blue(color));
    }

}
