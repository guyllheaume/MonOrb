package com.vincent.cameraring;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Export/import of MonOrb settings as a JSON file (1.9.6).
 *
 * Allowlist only: a key that is not a known setting is never
 * exported and never imported. Diagnostic dumps, calendar event
 * data, weather readings are deliberately excluded; the five saved
 * cities and click action are choices and are included (1.0.1) -- the file carries choices, not data.
 * Imported numbers are bounded through {@link Prefs} sanitizers,
 * strings are length- and format-checked, and unknown or
 * sensitive keys in a hand-edited file are ignored (counted, so
 * the confirmation dialog can say so) rather than trusted.
 */
final class SettingsTransfer {
    private SettingsTransfer() {}

    static final String FORMAT = "monorb-settings";
    static final int VERSION = 1;
    static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_ENTRIES = 300;
    private static final int MAX_STRING = 4096;

    private static final Set<String> BOOL_KEYS = set(
            "enabled", "briefEnabled", "showPercent", "showTime",
            "showWifi", "showCellular", "showSound", "showMode",
            "showWeekday", "weekdayRight", "wifiRight",
            "cellularRight", "timeRight", "batteryRight", "soundRight",
            "modeRight", "showDate", "dateRight", "showWeather",
            "weatherRight", "dateFrame", "accentDate", "showIsland",
            "waistOn", "symmetricMonocle", "showRing", "monocleAnim",
            "ringAnim", "batteryGradient", "wifiGradient",
            "cellularGradient", "gradientCurrentStateOnly", "keepFullscreen", "brightnessSlider",
            "briefBrightnessSlider", "closeOutside", "avatarShow",
            "avatarAnim", "qsTileEnabled", "briefRowsV2",
            "avatarClickV16", "animFpsV2", "scrollingMirror");
    private static final Set<String> FLOAT_KEYS = set(
            "uiZoom", "panelWidthPct", "avatarSize", "thickness",
            "monocleAnimMs", "ringAnimMs", "pulsePeriodSec",
            "edgeMargin", "offsetX", "offsetY", "radiusExtra",
            "briefSpacing", "briefMargin", "animSpeed",
            "itemSpacingBaseDp", "briefAlpha", "briefCorner",
            "weatherCityLat1", "weatherCityLat2", "weatherCityLat3",
            "weatherCityLat4", "weatherCityLat5", "weatherCityLon1",
            "weatherCityLon2", "weatherCityLon3", "weatherCityLon4",
            "weatherCityLon5",
            "briefPositionPct", "islandAlpha", "islandCorner",
            "haloPct", "ringReliefPct", "itemSpacingPct",
            "animBounce", "itemSpacing");
    private static final Set<String> INT_KEYS = set(
            "accentColor", "dateColor", "batteryLow", "batteryMid",
            "batteryHigh", "wifiLow", "wifiMid", "wifiHigh",
            "cellularLow", "cellularMid", "cellularHigh", "appTheme",
            "animFps", "avatarClick", "avatarPos", "briefStyle", "qsTileAction",
            "ringDrainDirection", "arcStyle",
            "weatherIntervalMin", "language", "weatherClickAction",
            "weatherCityActive");
    private static final Set<String> STRING_KEYS = set(
            "favoriteApps", "avatarApp", "orbitalSlots",
            "orbitalSlotShow", "scrollingOrder", "scrollingShow",
            "recentColors",
            "weatherCityName1", "weatherCityName2", "weatherCityName3",
            "weatherCityName4", "weatherCityName5");

    private static Set<String> set(String... keys) {
        Set<String> out = new HashSet<>();
        java.util.Collections.addAll(out, keys);
        return out;
    }

    /** Dynamic keys: order0..8, menuOrder<id>, menuShow<id>,
     *  briefRowOf<id>, briefRow<n>Count, blocOpen_<title>. */
    private static int dynamicType(String key) {
        // 0 bool, 1 float, 2 int, 3 string, -1 not exportable
        if (key.startsWith("blocOpen_") && key.length() <= 80) return 0;
        if (key.startsWith("menuShow") && isId(key.substring(8))) return 0;
        if (key.startsWith("briefRowOf") && isId(key.substring(10))) return 2;
        if (key.startsWith("menuOrder") && isId(key.substring(9))) return 2;
        if (key.startsWith("order") && isId(key.substring(5))) return 2;
        if (key.matches("briefRow[123]Count")) return 2;
        return -1;
    }

    private static boolean isId(String s) {
        if (s.isEmpty() || s.length() > 3) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        int id = Integer.parseInt(s);
        return id >= 0 && id <= 10;
    }

    static boolean isExportable(String key) {
        return key != null && (BOOL_KEYS.contains(key)
                || FLOAT_KEYS.contains(key) || INT_KEYS.contains(key)
                || STRING_KEYS.contains(key) || dynamicType(key) >= 0);
    }

    private static int typeOf(String key) {
        if (BOOL_KEYS.contains(key)) return 0;
        if (FLOAT_KEYS.contains(key)) return 1;
        if (INT_KEYS.contains(key)) return 2;
        if (STRING_KEYS.contains(key)) return 3;
        return dynamicType(key);
    }

    /** Serialise the exportable settings currently stored. */
    static String exportJson(SharedPreferences prefs)
            throws JSONException {
        JSONObject settings = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (!isExportable(key)) continue;
            Object value = entry.getValue();
            // Only the expected stored type leaves the app; a
            // corrupted entry of another type is skipped.
            switch (typeOf(key)) {
                case 0:
                    if (value instanceof Boolean) {
                        settings.put(key, value);
                    }
                    break;
                case 1:
                    if (value instanceof Float
                            && Float.isFinite((Float) value)) {
                        settings.put(key,
                                (double) Prefs.sanitizeFloat(key,
                                        (Float) value));
                    }
                    break;
                case 2:
                    if (value instanceof Integer) {
                        settings.put(key,
                                Prefs.sanitizeInt(key, (Integer) value));
                    }
                    break;
                case 3:
                    if (value instanceof String
                            && ((String) value).length() <= MAX_STRING) {
                        settings.put(key, value);
                    }
                    break;
                default:
                    break;
            }
        }
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("settings", settings);
        return root.toString(2);
    }

    static final class Parsed {
        final JSONObject settings;
        final int accepted;
        final int ignored;

        Parsed(JSONObject settings, int accepted, int ignored) {
            this.settings = settings;
            this.accepted = accepted;
            this.ignored = ignored;
        }
    }

    /**
     * Parse and validate a candidate file without touching the
     * live preferences. Throws on anything that is not a MonOrb
     * settings file; individually invalid entries are dropped
     * and counted as ignored.
     */
    static Parsed parse(String text) throws JSONException {
        JSONObject root = new JSONObject(text);
        if (!FORMAT.equals(root.optString("format"))) {
            throw new JSONException(L.t("format inconnu"));
        }
        int version = root.optInt("version", -1);
        if (version < 1 || version > VERSION) {
            throw new JSONException(L.t("version non prise en charge"));
        }
        JSONObject raw = root.optJSONObject("settings");
        if (raw == null || raw.length() > MAX_ENTRIES) {
            throw new JSONException(L.t("réglages absents ou trop nombreux"));
        }
        // Legacy fluidity files (pre-1.9.6, no animFpsV2 marker):
        // 1 meant 60 fps, remap like the in-app migration.
        boolean legacyFps = !raw.optBoolean("animFpsV2", false);
        JSONObject clean = new JSONObject();
        int ignored = 0;
        Iterator<String> keys = raw.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!isExportable(key) || key.length() > 80) {
                ignored++;
                continue;
            }
            Object value = raw.opt(key);
            boolean ok = false;
            switch (typeOf(key)) {
                case 0:
                    if (value instanceof Boolean) {
                        clean.put(key, value);
                        ok = true;
                    }
                    break;
                case 1:
                    if (value instanceof Number) {
                        double d = ((Number) value).doubleValue();
                        if (Double.isFinite(d)) {
                            clean.put(key, (double) Prefs.sanitizeFloat(
                                    key, (float) d));
                            ok = true;
                        }
                    }
                    break;
                case 2:
                    if (value instanceof Number) {
                        long l = ((Number) value).longValue();
                        if (l >= Integer.MIN_VALUE
                                && l <= Integer.MAX_VALUE) {
                            int v = Prefs.sanitizeInt(key, (int) l);
                            if (legacyFps && key.equals("animFps")) {
                                v = v <= 0 ? 0 : 2;
                            }
                            clean.put(key, v);
                            ok = true;
                        }
                    }
                    break;
                case 3:
                    if (value instanceof String) {
                        String valid = validateString(key,
                                (String) value);
                        if (valid != null) {
                            clean.put(key, valid);
                            ok = true;
                        }
                    }
                    break;
                default:
                    break;
            }
            if (!ok) ignored++;
        }
        if (clean.length() == 0) {
            throw new JSONException(L.t("aucun réglage valide"));
        }
        // The imported set is in the current encoding.
        clean.put("animFpsV2", true);
        return new Parsed(clean, clean.length(), ignored);
    }

    private static String validateString(String key, String value) {
        if (value.length() > MAX_STRING) return null;
        switch (key) {
            case "favoriteApps": {
                if (value.isEmpty()) return value;
                String[] parts = value.split(",");
                if (parts.length > 5) return null;
                for (String part : parts) {
                    if (!isPackageName(part.trim())) return null;
                }
                return value;
            }
            case "avatarApp":
                return value.isEmpty() || isPackageName(value)
                        ? value : null;
            case "orbitalSlots": {
                String[] parts = value.split(",");
                if (parts.length != OrbitalBriefView.PLACES) return null;
                Set<Integer> seen = new HashSet<>();
                for (String part : parts) {
                    try {
                        int id = Integer.parseInt(part.trim());
                        boolean known = id == -1;
                        for (int k : RingController.ORBITAL_IDS) {
                            if (k == id) known = true;
                        }
                        if (!known || (id >= 0 && !seen.add(id))) {
                            return null;
                        }
                    } catch (NumberFormatException e) {
                        return null;
                    }
                }
                return value;
            }
            case "orbitalSlotShow": {
                String[] parts = value.split(",");
                if (parts.length != OrbitalBriefView.PLACES) return null;
                for (String part : parts) {
                    String t = part.trim();
                    if (!t.equals("0") && !t.equals("1")) return null;
                }
                return value;
            }
            case "weatherCityName1": case "weatherCityName2":
            case "weatherCityName3": case "weatherCityName4":
            case "weatherCityName5":
                return value.length() <= 80 ? value : null;
            case "recentColors": {
                if (value.isEmpty()) return value;
                String[] parts = value.split(",");
                if (parts.length > 5) return null;
                for (String part : parts) {
                    try { Integer.parseInt(part.trim()); }
                    catch (NumberFormatException e) { return null; }
                }
                return value;
            }
            default:
                return null;
        }
    }

    private static boolean isPackageName(String s) {
        return s.length() >= 3 && s.length() <= 128
                && s.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    }

    /**
     * Replace every exportable setting with the parsed set, in
     * one editor pass. Non-exportable data (diagnostic, event,
     * weather) is left exactly as it was.
     */
    static void apply(SharedPreferences prefs, Parsed parsed)
            throws JSONException {
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (isExportable(key)) editor.remove(key);
        }
        Iterator<String> keys = parsed.settings.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = parsed.settings.get(key);
            switch (typeOf(key)) {
                case 0:
                    editor.putBoolean(key, (Boolean) value);
                    break;
                case 1:
                    editor.putFloat(key,
                            (float) ((Number) value).doubleValue());
                    break;
                case 2:
                    editor.putInt(key, ((Number) value).intValue());
                    break;
                case 3:
                    editor.putString(key, (String) value);
                    break;
                default:
                    break;
            }
        }
        editor.apply();
        // 1.0.1 : resynchronise la ville active importée (ou
        // migre l'ancien format sans villes) vers les clés
        // historiques lues par le Board et le Monocle.
        WeatherCities.ensureMigrated(prefs);
        if (WeatherCities.count(prefs) > 0) {
            WeatherCities.activate(prefs, WeatherCities.active(prefs));
        }
    }
}
