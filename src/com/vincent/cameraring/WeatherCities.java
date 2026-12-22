package com.vincent.cameraring;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

/** Five saved weather cities (1.0.1). Slot keys weatherCityName1..5 /
 *  weatherCityLat1..5 / weatherCityLon1..5, active slot
 *  weatherCityActive (0..4). The active city is always mirrored into
 *  the historic weatherCity/weatherLat/weatherLon keys, so the
 *  fetcher, Board and Monocle keep reading one source of truth.
 *  Migration: the pre-1.0.1 single city becomes slot 1, active. */
final class WeatherCities {
    static final int MAX = 5;
    private WeatherCities() {}

    static String nameKey(int i) { return "weatherCityName" + (i + 1); }
    static String latKey(int i) { return "weatherCityLat" + (i + 1); }
    static String lonKey(int i) { return "weatherCityLon" + (i + 1); }

    static void ensureMigrated(SharedPreferences prefs) {
        if (prefs == null || Prefs.boolValue(prefs, "weatherCitiesV1", false)) return;
        SharedPreferences.Editor e = prefs.edit();
        boolean any = false;
        for (int i = 0; i < MAX; i++) {
            if (!Prefs.stringValue(prefs, nameKey(i), "").isEmpty()) any = true;
        }
        if (!any) {
            String city = Prefs.stringValue(prefs, "weatherCity", "Paris");
            e.putString(nameKey(0), city.isEmpty() ? "Paris" : city)
             .putFloat(latKey(0), Prefs.floatValue(prefs, "weatherLat", 48.8566f))
             .putFloat(lonKey(0), Prefs.floatValue(prefs, "weatherLon", 2.3522f))
             .putInt("weatherCityActive", 0);
        }
        e.putBoolean("weatherCitiesV1", true).apply();
    }

    static String name(SharedPreferences prefs, int i) {
        ensureMigrated(prefs);
        return Prefs.stringValue(prefs, nameKey(i), "");
    }

    static int active(SharedPreferences prefs) {
        ensureMigrated(prefs);
        int a = Prefs.intValue(prefs, "weatherCityActive", 0);
        if (a < 0 || a >= MAX || name(prefs, a).isEmpty()) {
            for (int i = 0; i < MAX; i++) if (!name(prefs, i).isEmpty()) return i;
            return 0;
        }
        return a;
    }

    static int count(SharedPreferences prefs) {
        int n = 0;
        for (int i = 0; i < MAX; i++) if (!name(prefs, i).isEmpty()) n++;
        return n;
    }

    static int firstEmpty(SharedPreferences prefs) {
        for (int i = 0; i < MAX; i++) if (name(prefs, i).isEmpty()) return i;
        return -1;
    }

    /** Activate a slot and mirror it into the historic keys. */
    static void activate(SharedPreferences prefs, int i) {
        if (i < 0 || i >= MAX || name(prefs, i).isEmpty()) return;
        prefs.edit().putInt("weatherCityActive", i)
                .putString("weatherCity", name(prefs, i))
                .putFloat("weatherLat", Prefs.floatValue(prefs, latKey(i), 48.8566f))
                .putFloat("weatherLon", Prefs.floatValue(prefs, lonKey(i), 2.3522f))
                .putLong("weatherUpdated", 0).apply();
    }

    /** Add (or re-activate a duplicate) and make it active.
     *  Returns slot index, or -1 when all five are full. */
    static int add(SharedPreferences prefs, String city, double lat, double lon) {
        ensureMigrated(prefs);
        for (int i = 0; i < MAX; i++) {
            if (city.equalsIgnoreCase(name(prefs, i))) { activate(prefs, i); return i; }
        }
        int slot = firstEmpty(prefs);
        if (slot < 0) return -1;
        prefs.edit().putString(nameKey(slot), city)
                .putFloat(latKey(slot), (float) lat)
                .putFloat(lonKey(slot), (float) lon).apply();
        activate(prefs, slot);
        return slot;
    }

    static void remove(SharedPreferences prefs, int i) {
        if (i < 0 || i >= MAX) return;
        boolean wasActive = active(prefs) == i;
        prefs.edit().remove(nameKey(i)).remove(latKey(i)).remove(lonKey(i)).apply();
        if (wasActive) {
            for (int j = 0; j < MAX; j++) {
                if (!name(prefs, j).isEmpty()) { activate(prefs, j); return; }
            }
        }
    }

    /** Cycle to the next saved city, toast its name, keep every
     *  surface in sync through the mirrored historic keys. */
    static String cycle(Context ctx, SharedPreferences prefs) {
        ensureMigrated(prefs);
        if (count(prefs) == 0) return "";
        int cur = active(prefs);
        for (int step = 1; step <= MAX; step++) {
            int next = (cur + step) % MAX;
            if (!name(prefs, next).isEmpty()) {
                activate(prefs, next);
                String city = name(prefs, next);
                Toast.makeText(ctx, L.t("Météo : ") + city,
                        Toast.LENGTH_SHORT).show();
                return city;
            }
        }
        return "";
    }

    /** Move a filled slot to another position (drag reorder,
     *  1.0.2): slots between shift by one, the active city
     *  follows its slot. Empty target positions are allowed;
     *  the list is then compacted so order stays readable. */
    static void move(SharedPreferences prefs, int from, int to) {
        if (from < 0 || from >= MAX || to < 0 || to >= MAX || from == to) return;
        if (name(prefs, from).isEmpty()) return;
        java.util.List<String[]> cities = new java.util.ArrayList<>();
        int activeIdx = -1;
        for (int i = 0; i < MAX; i++) {
            if (name(prefs, i).isEmpty()) continue;
            if (i == active(prefs)) activeIdx = cities.size();
            cities.add(new String[]{name(prefs, i),
                    String.valueOf(Prefs.floatValue(prefs, latKey(i), 48.8566f)),
                    String.valueOf(Prefs.floatValue(prefs, lonKey(i), 2.3522f))});
        }
        int fromIdx = -1, seen = -1;
        for (int i = 0; i < MAX; i++) {
            if (name(prefs, i).isEmpty()) continue;
            seen++;
            if (i == from) fromIdx = seen;
        }
        if (fromIdx < 0) return;
        int toIdx = Math.max(0, Math.min(cities.size() - 1, to));
        String[] moved = cities.remove(fromIdx);
        cities.add(toIdx, moved);
        if (activeIdx == fromIdx) activeIdx = toIdx;
        else if (fromIdx < activeIdx && toIdx >= activeIdx) activeIdx--;
        else if (fromIdx > activeIdx && toIdx <= activeIdx) activeIdx++;
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < MAX; i++) {
            if (i < cities.size()) {
                e.putString(nameKey(i), cities.get(i)[0])
                 .putFloat(latKey(i), Float.parseFloat(cities.get(i)[1]))
                 .putFloat(lonKey(i), Float.parseFloat(cities.get(i)[2]));
            } else {
                e.remove(nameKey(i)).remove(latKey(i)).remove(lonKey(i));
            }
        }
        e.apply();
        if (activeIdx >= 0) activate(prefs, activeIdx);
    }

    static boolean cycleOnClick(SharedPreferences prefs) {
        return Prefs.intValue(prefs, "weatherClickAction", 0) == 1;
    }
}
