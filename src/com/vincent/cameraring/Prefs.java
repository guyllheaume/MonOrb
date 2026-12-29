package com.vincent.cameraring;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * Single access point for MonOrb preferences.
 *
 * Reads are deliberately tolerant: a restored/imported value with an
 * unexpected type, NaN/infinity, or a number outside the range the UI
 * can produce must never crash the accessibility ticker or make the
 * Monocle disappear. The normal path still uses SharedPreferences'
 * typed getters; the raw map is consulted only after a type mismatch.
 * Persisted key names are unchanged (including every brief* key).
 */
final class Prefs {
    static final String NAME = "settings";

    private Prefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static float floatValue(SharedPreferences prefs, String key, float def) {
        if (key == null) return Float.isFinite(def) ? def : 0f;
        float min = -100000f, max = 100000f;
        switch (key) {
            case "uiZoom": min = 85f; max = 110f; break;
            case "panelWidthPct": min = 40f; max = 91f; break;
            case "avatarSize": min = 60f; max = 140f; break;
            case "thickness": min = 1.8f; max = 6.5f; break;
            case "monocleAnimMs": min = 400f; max = 3000f; break;
            case "ringAnimMs": min = 800f; max = 6000f; break;
            case "pulsePeriodSec": min = 2.5f; max = 60f; break;
            case "edgeMargin": min = 0f; max = 16f; break;
            case "offsetX": min = -40f; max = 40f; break;
            case "offsetY": min = -25f; max = 45f; break;
            case "radiusExtra": min = -7f; max = 24f; break;
            case "briefSpacing": min = 0f; max = 20f; break;
            case "briefMargin": min = 0f; max = 30f; break;
            case "animSpeed": min = 25f; max = 250f; break;
            case "itemSpacing":
            case "itemSpacingBaseDp": min = 0f; max = 20f; break;
            case "geoCy": min = -100f; max = 10000f; break;
            case "geoR": min = 0f; max = 1000f; break;
            case "weatherLat": case "weatherCityLat1": case "weatherCityLat2":
            case "weatherCityLat3": case "weatherCityLat4":
            case "weatherCityLat5": min = -90f; max = 90f; break;
            case "weatherLon": case "weatherCityLon1": case "weatherCityLon2":
            case "weatherCityLon3": case "weatherCityLon4":
            case "weatherCityLon5": min = -180f; max = 180f; break;
            case "briefAlpha":
            case "briefCorner":
            case "briefPositionPct":
            case "islandAlpha":
            case "islandCorner":
            case "haloPct":
            case "ringReliefPct":
            case "itemSpacingPct":
            case "animBounce": min = 0f; max = 100f; break;
            default: break;
        }
        float fallback = finiteOr(def, 0f);
        float value = fallback;
        if (prefs != null) {
            try {
                value = prefs.getFloat(key, fallback);
            } catch (ClassCastException mismatch) {
                value = asFloat(rawValue(prefs, key), fallback);
            } catch (RuntimeException ignored) {
                value = fallback;
            }
        }
        if (!Float.isFinite(value)) value = fallback;
        if (!Float.isFinite(value)) value = min;
        return Math.max(min, Math.min(max, value));
    }

    static int intValue(SharedPreferences prefs, String key, int def) {
        if (key == null) return def;
        int min = Integer.MIN_VALUE, max = Integer.MAX_VALUE;
        switch (key) {
            case "briefStyle": min = 0; max = 2; break;
            case "ringDrainDirection": min = 0; max = 2; break;
            case "arcStyle": min = 0; max = 1; break;
            case "animFps": min = 0; max = 2; break;
            case "appTheme": min = 0; max = 2; break;
            case "avatarClick": min = 0; max = 3; break;
            case "avatarPos": min = 0; max = 2; break;
            case "qsTileAction": min = 0; max = 2; break;
            case "language": min = 0; max = 2; break;
            case "weatherIntervalMin": min = 1; max = 1440; break;
            case "weatherClickAction": min = 0; max = 1; break;
            case "weatherCityActive": min = 0; max = 4; break;
            case "weatherCode":
            case "weather_code": min = -10; max = 200; break;
            case "uiZoomScrollY": min = 0; max = 10000000; break;
            default:
                if (key.startsWith("briefRow") && key.endsWith("Count")) {
                    min = 1; max = 5;
                } else if (key.startsWith("menuOrder") || key.startsWith("order")) {
                    min = -100; max = 100;
                }
                break;
        }
        int value = def;
        if (prefs != null) {
            try {
                value = prefs.getInt(key, def);
            } catch (ClassCastException mismatch) {
                value = asInt(rawValue(prefs, key), def);
            } catch (RuntimeException ignored) {
                value = def;
            }
        }
        return Math.max(min, Math.min(max, value));
    }

    static long longValue(SharedPreferences prefs, String key, long def) {
        if (key == null) return def;
        long min = Long.MIN_VALUE, max = Long.MAX_VALUE;
        if ("eventBegin".equals(key) || "weatherUpdated".equals(key)) {
            min = 0L;
            max = 4102444800000L; // 2100-01-01, far beyond any real value
        }
        long value = def;
        if (prefs != null) {
            try {
                value = prefs.getLong(key, def);
            } catch (ClassCastException mismatch) {
                value = asLong(rawValue(prefs, key), def);
            } catch (RuntimeException ignored) {
                value = def;
            }
        }
        return Math.max(min, Math.min(max, value));
    }

    static boolean boolValue(SharedPreferences prefs, String key, boolean def) {
        if (prefs == null || key == null) return def;
        try {
            return prefs.getBoolean(key, def);
        } catch (ClassCastException mismatch) {
            return asBoolean(rawValue(prefs, key), def);
        } catch (RuntimeException ignored) {
            return def;
        }
    }

    static String stringValue(SharedPreferences prefs, String key, String def) {
        if (prefs == null || key == null) return def;
        try {
            String value = prefs.getString(key, def);
            return value == null ? def : value;
        } catch (ClassCastException mismatch) {
            Object raw = rawValue(prefs, key);
            if (raw instanceof String) return (String) raw;
            if (raw instanceof Number || raw instanceof Boolean) {
                return String.valueOf(raw);
            }
            return def;
        } catch (RuntimeException ignored) {
            return def;
        }
    }

    static Set<String> stringSetValue(SharedPreferences prefs, String key,
                                      Set<String> def) {
        Set<String> fallback = def == null
                ? new HashSet<>() : new HashSet<>(def);
        if (prefs == null || key == null) return fallback;
        try {
            Set<String> value = prefs.getStringSet(key, fallback);
            return value == null ? fallback : new HashSet<>(value);
        } catch (ClassCastException mismatch) {
            Object raw = rawValue(prefs, key);
            if (raw instanceof Set) {
                Set<String> out = new HashSet<>();
                for (Object item : (Set<?>) raw) {
                    if (item instanceof String) out.add((String) item);
                }
                return out;
            }
            if (raw instanceof String && !((String) raw).isEmpty()) {
                Set<String> out = new HashSet<>();
                out.add((String) raw);
                return out;
            }
            return fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    /** Bounds for imported values: same ranges as the tolerant
     *  reads above, applied before anything is persisted. */
    static float sanitizeFloat(String key, float value) {
        if (!Float.isFinite(value)) return 0f;
        float min = -100000f, max = 100000f;
        switch (key) {
            case "uiZoom": min = 85f; max = 110f; break;
            case "panelWidthPct": min = 40f; max = 91f; break;
            case "avatarSize": min = 60f; max = 140f; break;
            case "thickness": min = 1.8f; max = 6.5f; break;
            case "monocleAnimMs": min = 400f; max = 3000f; break;
            case "ringAnimMs": min = 800f; max = 6000f; break;
            case "pulsePeriodSec": min = 2.5f; max = 60f; break;
            case "edgeMargin": min = 0f; max = 16f; break;
            case "offsetX": min = -40f; max = 40f; break;
            case "offsetY": min = -25f; max = 45f; break;
            case "radiusExtra": min = -7f; max = 24f; break;
            case "briefSpacing": min = 0f; max = 20f; break;
            case "briefMargin": min = 0f; max = 30f; break;
            case "animSpeed": min = 25f; max = 250f; break;
            case "itemSpacingBaseDp": min = 0f; max = 20f; break;
            case "weatherCityLat1": case "weatherCityLat2":
            case "weatherCityLat3": case "weatherCityLat4":
            case "weatherCityLat5": min = -90f; max = 90f; break;
            case "weatherCityLon1": case "weatherCityLon2":
            case "weatherCityLon3": case "weatherCityLon4":
            case "weatherCityLon5": min = -180f; max = 180f; break;
            case "briefAlpha": case "briefCorner": case "briefPositionPct":
            case "islandAlpha": case "islandCorner": case "haloPct":
            case "ringReliefPct": case "itemSpacingPct": case "animBounce":
                min = 0f; max = 100f; break;
            default: break;
        }
        return Math.max(min, Math.min(max, value));
    }

    static int sanitizeInt(String key, int value) {
        int min = Integer.MIN_VALUE, max = Integer.MAX_VALUE;
        switch (key) {
            case "briefStyle": min = 0; max = 2; break;
            case "ringDrainDirection": min = 0; max = 2; break;
            case "arcStyle": min = 0; max = 1; break;
            case "animFps": min = 0; max = 2; break;
            case "appTheme": min = 0; max = 2; break;
            case "avatarClick": min = 0; max = 3; break;
            case "avatarPos": min = 0; max = 2; break;
            case "qsTileAction": min = 0; max = 2; break;
            case "language": min = 0; max = 2; break;
            case "weatherIntervalMin": min = 1; max = 1440; break;
            case "weatherClickAction": min = 0; max = 1; break;
            case "weatherCityActive": min = 0; max = 4; break;
            default:
                if (key.startsWith("briefRowOf")) { min = 0; max = 2; }
                else if (key.startsWith("briefRow") && key.endsWith("Count")) {
                    min = 1; max = 5;
                } else if (key.startsWith("menuOrder") || key.startsWith("order")) {
                    min = -100; max = 100;
                }
                break;
        }
        return Math.max(min, Math.min(max, value));
    }

    /** Fluidity setting (1.9.6): 0 = 30 fps, 1 = 45 fps,
     *  2 = 60 fps. Before, 1 meant 60; migrateAnimFps remaps the
     *  stored value once so nobody's choice changes under them. */
    static void migrateAnimFps(SharedPreferences prefs) {
        if (prefs == null || boolValue(prefs, "animFpsV2", false)) return;
        int old = intValue(prefs, "animFps", 1);
        prefs.edit().putInt("animFps", old <= 0 ? 0 : 2)
                .putBoolean("animFpsV2", true).apply();
    }

    static int animFpsValue(SharedPreferences prefs) {
        migrateAnimFps(prefs);
        int v = intValue(prefs, "animFps", 2);
        return v == 0 ? 30 : v == 1 ? 45 : 60;
    }

    static long animFrameMs(SharedPreferences prefs) {
        int fps = animFpsValue(prefs);
        return fps == 30 ? 33L : fps == 45 ? 22L : 16L;
    }

    private static Object rawValue(SharedPreferences prefs, String key) {
        try {
            return prefs.getAll().get(key);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static float finiteOr(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    private static float asFloat(Object raw, float fallback) {
        if (raw instanceof Number) return ((Number) raw).floatValue();
        if (raw instanceof Boolean) return (Boolean) raw ? 1f : 0f;
        if (raw instanceof String) {
            try {
                return Float.parseFloat(((String) raw).trim().replace(',', '.'));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static int asInt(Object raw, int fallback) {
        if (raw instanceof Number) {
            double value = ((Number) raw).doubleValue();
            if (!Double.isFinite(value)) return fallback;
            if (value > Integer.MAX_VALUE) return Integer.MAX_VALUE;
            if (value < Integer.MIN_VALUE) return Integer.MIN_VALUE;
            return (int) Math.round(value);
        }
        if (raw instanceof Boolean) return (Boolean) raw ? 1 : 0;
        if (raw instanceof String) {
            try {
                return Integer.parseInt(((String) raw).trim());
            } catch (NumberFormatException ignored) {
                float parsed = asFloat(raw, Float.NaN);
                return Float.isFinite(parsed) ? Math.round(parsed) : fallback;
            }
        }
        return fallback;
    }

    private static long asLong(Object raw, long fallback) {
        if (raw instanceof Number) {
            double value = ((Number) raw).doubleValue();
            if (!Double.isFinite(value)) return fallback;
            if (value > Long.MAX_VALUE) return Long.MAX_VALUE;
            if (value < Long.MIN_VALUE) return Long.MIN_VALUE;
            return Math.round(value);
        }
        if (raw instanceof Boolean) return (Boolean) raw ? 1L : 0L;
        if (raw instanceof String) {
            try {
                return Long.parseLong(((String) raw).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static boolean asBoolean(Object raw, boolean fallback) {
        if (raw instanceof Boolean) return (Boolean) raw;
        if (raw instanceof Number) return ((Number) raw).doubleValue() != 0d;
        if (raw instanceof String) {
            String value = ((String) raw).trim();
            if ("true".equalsIgnoreCase(value) || "1".equals(value)) return true;
            if ("false".equalsIgnoreCase(value) || "0".equals(value)) return false;
        }
        return fallback;
    }
}
