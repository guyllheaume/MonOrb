package com.vincent.cameraring;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Shared Board item model and rendering for the four hosts that used
 * to each re-implement every item by id: Heritage overlay, Orbital
 * overlay, Heritage settings miniature and Orbital settings
 * miniature (audit 2026-12-19, "duplication structurelle").
 *
 * One {@link Item} carries the item's data (icon id, value, name,
 * label, detail and the Heritage sub-lines); {@link #item} builds it
 * from a host-supplied {@link Source} snapshot (the hosts only
 * acquire live values: battery, ringer, torch, DND, prefs). One
 * {@link #drawIcon} draws every icon, parameterised by {@link Style}
 * so each host keeps its exact historical geometry: the animated
 * Heritage weather glyph, the static miniature glyph and the Orbital
 * glyph are three branches of the same method, not three copies
 * drifting apart. {@link #buildHeritageCard} builds the Heritage
 * card for both the overlay and the miniature, parameterised by
 * miniature/real size tables; Orbital keeps its own scene renderer
 * (OrbitalBriefView) but consumes the same Item and icons.
 *
 * Labels: {@link #SHOW_LABELS} is the single rule (1.7.14, names
 * always shown). It replaces the four divergent behaviours the audit
 * found (Heritage overlay conditioned on scale, Orbital forced,
 * Orbital miniature conditioned, Heritage miniature ignoring the
 * flag). Concretely: Orbital planets/orb always show their label,
 * and the Heritage toggle pastille (slot 2) now shows its name in
 * both the overlay and the miniature -- the overlay code intended
 * that but passed {@code slot != 2 && showLabels} into the only
 * branch that read it, so the name never appeared. That pastille
 * name, and Orbital miniature labels at narrow widths, are the two
 * deliberate visual changes of this refactor. Value/icon-only
 * pastilles (time, temperature, event time, battery %, sound,
 * favorites) keep showing their value/icon only, as in both
 * Heritage hosts before; detail-line thresholds (weather condition
 * and city, event countdown at narrow widths) are unchanged, they
 * are details, not names.
 *
 * Persisted preference keys are untouched (brief* keys keep their
 * historical names, per the audit).
 */
final class BoardItems {
    private BoardItems() {}

    /** Names always shown, everywhere (1.7.14). Single source. */
    static final boolean SHOW_LABELS = true;

    /** Canonical item names by id (3 = retired Réglages tile, now
     *  the gear; 7 = unused placeholder kept for id stability). */
    // Raw French source names: translated at display time
    // (Item.name, label()) so a language change never needs a
    // class reload.
    static final String[] NAMES = {"Heure", "Batterie", "Son",
            "Réglages", "Date", "Météo", "Rendez-vous", "", "Favorites", "Torche", "Ne pas déranger"};

    static final int MUTED = Color.rgb(165, 175, 188);

    /** Item data shared by every renderer. {@code value} is the main
     *  reading (time, temperature, %, state word...), {@code label}
     *  the Orbital satellite/orb label, {@code detail} the Orbital
     *  detail/filament line (Heritage battery charge line),
     *  {@code sub}/{@code extra} the Heritage second/third lines,
     *  {@code seconds} the Heritage clock seconds. Fields a renderer
     *  does not show are simply not read by it. */
    static class Item {
        public final int id;
        public String value;
        public String label;
        public String detail;
        public String name = "";
        public String sub = "";
        public String extra = "";
        public String seconds = "";
        public boolean active;
        public int batteryPct;
        public Item(int id, String value, String label, String detail) {
            this.id = id;
            this.value = value;
            this.label = label;
            this.detail = detail;
            if (id >= 0 && id < NAMES.length) name = L.t(NAMES[id]);
        }
    }

    /** Raw live values a host snapshot supplies; all wording and
     *  formatting decisions live in {@link #item}. {@code preview}
     *  preserves the miniature's two historical simplifications
     *  (Orbital event detail without countdown, Orbital date
     *  without the full-date detail line) instead of silently
     *  changing the miniature; charge details are empty in the
     *  miniature because the host passes empty strings. */
    static final class Source {
        long now = System.currentTimeMillis();
        String weatherTemp = "--°";
        int weatherCode = 3;
        boolean weatherDay = true;
        String weatherCity = "Paris";
        String eventTitle = "";
        long eventBegin = 0;
        boolean eventAllDay = false;
        int batteryPct = 0;
        int ringerMode = 2; // AudioManager.RINGER_MODE_NORMAL
        boolean torchOn = false;
        boolean dndOn = false;
        String chargeDetail = "";
        String orbitalChargeDetail = "";
        boolean preview = false;
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s
                : s.substring(0, 1).toUpperCase(L.locale()) + s.substring(1);
    }

    // Formatters cached by pattern (updatePanel runs 1x/s with the
    // Board open); synchronised because SimpleDateFormat is not
    // thread-safe, even though Board rendering is main-thread.
    private static final java.util.Map<String, java.text.SimpleDateFormat> FORMATS = new java.util.HashMap<>();

    private static String format(String pattern, long millis) {
        java.text.SimpleDateFormat fmt;
        synchronized (FORMATS) {
            fmt = FORMATS.get(pattern + "|" + L.locale().getLanguage());
            if (fmt == null) {
                fmt = new java.text.SimpleDateFormat(pattern, L.locale());
                FORMATS.put(pattern + "|" + L.locale().getLanguage(), fmt);
            }
        }
        synchronized (fmt) {
            return fmt.format(new Date(millis));
        }
    }

    static String weatherLabel(int code) {
        if (code == 0 || code == 1) return L.t("Clair");
        if (code == 2) return L.t("Peu nuageux");
        if (code == 3) return L.t("Couvert");
        if (code == 45 || code == 48) return L.t("Brouillard");
        if (code >= 51 && code <= 57) return L.t("Bruine");
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return L.t("Pluie");
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return L.t("Neige");
        if (code >= 95) return L.t("Orage");
        return L.t("Météo");
    }

    private static String ringerState(int mode) {
        // AudioManager: 0 silent, 1 vibrate, 2 normal.
        return mode == 1 ? L.t("Vibreur") : mode == 0 ? L.t("Muet") : L.t("Sonnerie");
    }

    /** Build the item data for one id. {@code orbital} selects the
     *  Orbital value/label wording where it historically differs
     *  from Heritage (event value, battery label while charging);
     *  everything else is identical across hosts. */
    static Item item(int id, Source s, boolean orbital) {
        Item item;
        switch (id) {
            case 0: {
                String date = capitalise(format("EEEE d MMMM", s.now));
                item = new Item(id, format("HH:mm", s.now), L.t("Heure"), date);
                item.seconds = ":" + format("ss", s.now);
                item.sub = date;
                break;
            }
            case 4: {
                String full = capitalise(format("EEEE d MMMM", s.now));
                item = new Item(id, format("EEE d MMM", s.now), L.t("Date"), s.preview ? "" : full);
                item.sub = full;
                break;
            }
            case 5: {
                String label = weatherLabel(s.weatherCode);
                item = new Item(id, s.weatherTemp, L.t("Météo"), label + " · " + s.weatherCity);
                item.sub = label;
                item.extra = s.weatherCity;
                break;
            }
            case 6: {
                String title = s.eventTitle == null ? "" : s.eventTitle;
                boolean empty = title.isEmpty() || s.eventBegin <= s.now;
                String heritageTime = "—";
                String orbitalTime = "—";
                String titleText = L.t("Rien de prévu");
                String countdown = "";
                if (!empty) {
                    titleText = title;
                    orbitalTime = format("HH:mm", s.eventBegin);
                    Calendar cal = Calendar.getInstance();
                    cal.setTimeInMillis(s.eventBegin);
                    Calendar today = Calendar.getInstance();
                    today.setTimeInMillis(s.now);
                    boolean sameDay = cal.get(Calendar.DAY_OF_YEAR)
                            == today.get(Calendar.DAY_OF_YEAR)
                            && cal.get(Calendar.YEAR)
                            == today.get(Calendar.YEAR);
                    today.add(Calendar.DAY_OF_YEAR, 1);
                    boolean tomorrow = cal.get(Calendar.DAY_OF_YEAR)
                            == today.get(Calendar.DAY_OF_YEAR)
                            && cal.get(Calendar.YEAR)
                            == today.get(Calendar.YEAR);
                    heritageTime = s.eventAllDay ? (sameDay ? L.t("Auj.") : tomorrow ? L.t("Demain")
                                    : format("EEE", s.eventBegin)) : sameDay ? orbitalTime
                            : tomorrow ? L.t("Dem. ") + orbitalTime : format("EEE HH:mm", s.eventBegin);
                    long diffMin = Math.max(0, (s.eventBegin - s.now) / 60000);
                    countdown = diffMin < 60 ? L.t("dans ") + diffMin + " min"
                            : diffMin < 1440 ? L.t("dans ") + (diffMin / 60) + L.t(" h ")
                                    + String.format(L.locale(), "%02d", diffMin % 60)
                            : L.t("dans ") + (diffMin / 1440) + L.t(" j");
                }
                String detail = empty ? L.t("Rien de prévu") : orbital && !s.preview
                                ? titleText + " · " + countdown : titleText;
                item = new Item(id, orbital ? orbitalTime : heritageTime, L.t("Rendez-vous"), detail);
                item.sub = titleText;
                item.extra = countdown;
                break;
            }
            case 1: {
                String detail = orbital ? s.orbitalChargeDetail : s.chargeDetail;
                String label = L.t("Batterie");
                if (orbital && detail != null && !detail.isEmpty()
                        && !detail.equals(L.t("En charge"))) {
                    // Satellite label carries the temperature while
                    // charging (priority 1, 1.8.11).
                    label = detail.split(" · ")[0];
                }
                item = new Item(id, s.batteryPct + "%", label, detail == null ? "" : detail);
                item.sub = item.detail;
                item.batteryPct = s.batteryPct;
                break;
            }
            case 2: {
                String state = ringerState(s.ringerMode);
                item = new Item(id, L.t("Son"), state, state);
                item.sub = state;
                break;
            }
            case 8: item = new Item(id, "Apps", L.t("Favoris"), "Favorites");
                item.sub = "Favorites";
                break;
            case 9: {
                String state = s.torchOn ? L.t("Allumée") : L.t("Éteinte");
                item = new Item(id, L.t("Torche"), state, state);
                item.sub = state;
                item.active = s.torchOn;
                break;
            }
            case 10: {
                String state = s.dndOn ? L.t("Activé") : L.t("Désactivé");
                item = new Item(id, "NPD", s.dndOn ? L.t("Activé") : "Focus", state);
                item.sub = state;
                item.active = s.dndOn;
                break;
            }
            default: item = new Item(id, "", "", "");
                break;
        }
        return item;
    }

    /** Heritage toggle label by slot: state alone in a big card,
     *  name + state in a fine tile, name in a pastille. Shared by
     *  the card builder and the overlay's live refresh. */
    static String toggleLabelText(Item item, int slot) {
        return slot == 0 ? item.sub : slot == 1
                ? item.name + " · " + item.sub : item.name;
    }

    /** Filament-info text (Orbital places 8/9): one readable info,
     *  value for time/date/weather/battery, label + state for
     *  toggles, without duplicating identical label/detail. */
    static String filinValue(Item item) {
        if (item.id == 9 || item.id == 10 || item.id == 2) {
            if (item.detail == null || item.detail.isEmpty()
                    || item.detail.equals(item.label)) return item.label;
            return item.label + " · " + item.detail;
        }
        if (item.id == 8) return item.label;
        if (item.id == 1 && item.detail != null && !item.detail.isEmpty()
                && !item.detail.equals(L.t("En charge"))) {
            String first = item.detail.split(" · ")[0];
            return item.value + " · " + first;
        }
        if (item.id == 6) return item.value + " · " + item.detail;
        return item.value == null ? "" : item.value;
    }

    // --- Icons ---------------------------------------------------

    /** Per-host icon geometry, preserved exactly: Heritage overlay
     *  (animated weather, pulsing battery ring, gear silhouette),
     *  settings miniature (flat static glyphs), Orbital scene
     *  (planet glyphs, battery outline instead of ring). */
    enum Style { HERITAGE, PREVIEW, ORBITAL }

    /** Live drawing state supplied by the host at draw time. */
    static final class IconState {
        int accent = Accent.DEFAULT;
        int ringerMode = 2;
        boolean weatherDay = true;
        int weatherCode = 3;
        int batteryPct = 0;
        float batteryPulse = 0f;
        boolean batteryPulseActive = false;
        float density = 1f;
    }

    interface StateSupplier {
        IconState get(Item item);
    }

    interface AfterDraw {
        void after(View view, Item item, IconState state);
    }

    /** Icon as a View (Heritage cards, miniature, gear, slider
     *  suns). {@code u} in drawIcon is half the smaller side.
     *  The host supplier refreshes live state (and item.active)
     *  on every draw; afterDraw lets the overlay schedule the
     *  weather/battery animation frames exactly as before. */
    static View iconView(Context ctx, final Item item, final Style style, final StateSupplier supplier,
                         final AfterDraw afterDraw) {
        return new View(ctx) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                IconState state = supplier.get(item);
                float u = Math.min(getWidth(), getHeight()) / 2f;
                drawIcon(canvas, item, getWidth() / 2f, getHeight() / 2f, u, style, state);
                if (afterDraw != null) afterDraw.after(this, item, state);
            }
        };
    }

    /** Draw one item icon centred at (cx, cy); {@code u} is the
     *  half-size unit each style's historical coordinates are
     *  expressed in (miniature coordinates were /40 of the box,
     *  i.e. /20 of u; Orbital u is its icon radius). */
    // Reused icon geometry (1.9.6): animated Heritage icons draw
    // at the animation cadence; allocating Paint/Path per frame
    // was pure churn. Main thread only, never nested.
    private static final Paint ICON_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path ICON_PATH = new Path();
    private static final Path ICON_PATH2 = new Path();
    private static final RectF ICON_RECT = new RectF();

    static void drawIcon(Canvas canvas, Item item, float cx, float cy, float u, Style style, IconState state) {
        Paint paint = ICON_PAINT;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        int accent = state.accent;
        switch (item.id) {
            case 0: { // clock (Orbital only; other hosts show value)
                if (style != Style.ORBITAL) {
                    drawDot(canvas, paint, cx, cy, u * 0.275f, accent);
                    break;
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(u * 0.16f);
                paint.setColor(accent);
                canvas.drawCircle(cx, cy, u * 0.92f, paint);
                canvas.drawLine(cx, cy, cx, cy - u * 0.58f, paint);
                canvas.drawLine(cx, cy, cx + u * 0.42f, cy + u * 0.18f, paint);
                break;
            }
            case 4: { // date: calendar page with the day number,
                // same glyph in Heritage, miniature and Orbital
                // since Date joined Heritage (1.9.2).
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(u * 0.16f);
                paint.setColor(accent);
                canvas.drawRoundRect(cx - u * 0.85f, cy - u * 0.8f,
                        cx + u * 0.85f, cy + u * 0.9f, u * 0.22f, u * 0.22f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(cx - u * 0.85f, cy - u * 0.8f, cx + u * 0.85f, cy - u * 0.38f, paint);
                paint.setColor(Color.WHITE);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setFakeBoldText(true);
                paint.setTextSize(u * 0.95f);
                canvas.drawText(format("d", System.currentTimeMillis()), cx, cy + u * 0.62f, paint);
                break;
            }
            case 5: // weather
                if (style == Style.HERITAGE) {
                    drawWeatherAnimated(canvas, paint, cx, cy, u * 0.84f, state);
                } else {
                    drawWeatherStatic(canvas, paint, cx, cy, u, style, state);
                }
                break;
            case 6: { // rendez-vous
                if (style == Style.ORBITAL) {
                    paint.setStyle(Paint.Style.FILL);
                    float cell = u * 0.42f;
                    for (int row = 0; row < 3; row++) {
                        for (int col = 0; col < 3; col++) {
                            paint.setColor(row == 0 && col == 1 ? Color.WHITE : accent);
                            float x = cx + (col - 1) * cell * 1.25f;
                            float y = cy + (row - 1) * cell * 1.25f;
                            canvas.drawRoundRect(x - cell / 2, y - cell / 2, x + cell / 2, y + cell / 2,
                                    cell * 0.25f, cell * 0.25f, paint);
                        }
                    }
                } else if (style == Style.HERITAGE) {
                    drawDot(canvas, paint, cx, cy, u, accent);
                } else {
                    drawDot(canvas, paint, cx, cy, u * 0.275f, accent);
                }
                break;
            }
            case 1: // battery
                if (style == Style.ORBITAL) {
                    drawBatteryOutline(canvas, paint, cx, cy, u, state);
                } else {
                    drawBatteryRing(canvas, paint, cx, cy, u, style, state);
                }
                break;
            case 2: { // sound, shared family A glyph
                float half = style == Style.ORBITAL ? u : style == Style.PREVIEW ? u * 0.75f : u * 0.72f;
                SoundIcon.draw(canvas, cx, cy, half, state.ringerMode, paint, accent);
                break;
            }
            case 3: // gear
                if (style == Style.HERITAGE) {
                    drawGearHeritage(canvas, paint, cx, cy, u, accent);
                } else if (style == Style.PREVIEW) {
                    drawGearPreview(canvas, paint, cx, cy, u, accent);
                } else {
                    drawDot(canvas, paint, cx, cy, u * 0.4f, accent);
                }
                break;
            case 8: { // favorites grid, one accent square
                float offset = style == Style.ORBITAL ? -0.85f : style == Style.PREVIEW ? -0.65f : -0.70f;
                float step = style == Style.ORBITAL ? 0.97f : style == Style.PREVIEW ? 0.75f : 0.78f;
                float size = style == Style.ORBITAL ? 0.73f : style == Style.PREVIEW ? 0.55f : 0.62f;
                float rad = style == Style.ORBITAL ? 0.20f : style == Style.PREVIEW ? 0.15f : 0.14f;
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 2; i++) {
                    for (int j = 0; j < 2; j++) {
                        paint.setColor(i == 0 && j == 1 ? accent : Color.WHITE);
                        float x = cx + (offset + j * step) * u;
                        float y = cy + (offset + i * step) * u;
                        canvas.drawRoundRect(x, y, x + size * u, y + size * u, rad * u, rad * u, paint);
                    }
                }
                break;
            }
            case 9: // torch
                drawTorch(canvas, paint, cx, cy, u, style, state, item.active);
                break;
            case 10: { // do not disturb: no-entry
                float r = style == Style.ORBITAL ? 0.82f : style == Style.PREVIEW ? 0.65f : 0.72f;
                float stroke = style == Style.ORBITAL ? 0.24f : style == Style.PREVIEW ? 0.21f : 0.20f;
                float d = style == Style.ORBITAL ? 0.58f : style == Style.PREVIEW ? 0.46f : r * 0.7071f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke * u);
                paint.setColor(item.active ? accent : Color.WHITE);
                canvas.drawCircle(cx, cy, r * u, paint);
                paint.setColor(accent); // accent diagonal
                canvas.drawLine(cx - d * u, cy - d * u, cx + d * u, cy + d * u, paint);
                break;
            }
            case 11: case 12: // brightness suns: hollow / full
                drawSun(canvas, paint, cx, cy, u, style, accent, item.id == 12);
                break;
            default: drawDot(canvas, paint, cx, cy, style == Style.ORBITAL ? u * 0.4f : u * 0.275f, accent);
                break;
        }
    }

    private static void drawDot(Canvas canvas, Paint paint, float cx, float cy, float r, int accent) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, r, paint);
    }

    private static void drawBatteryOutline(Canvas canvas, Paint paint, float cx, float cy, float u, IconState state) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(u * 0.16f);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(cx - u * 0.95f, cy - u * 0.52f,
                cx + u * 0.72f, cy + u * 0.52f, u * 0.22f, u * 0.22f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(state.accent);
        canvas.drawRect(cx + u * 0.78f, cy - u * 0.24f, cx + u * 0.98f, cy + u * 0.24f, paint);
        float fillW = u * 1.45f
                * Math.max(0, Math.min(100, state.batteryPct)) / 100f;
        canvas.drawRoundRect(cx - u * 0.82f, cy - u * 0.38f, cx - u * 0.82f + fillW, cy + u * 0.38f,
                u * 0.14f, u * 0.14f, paint);
    }

    /** Battery ring + % (Heritage overlay and miniature). The
     *  overlay adds the Monocle charging pulse, supplied by the
     *  host in the state; the miniature never pulses. */
    private static void drawBatteryRing(Canvas canvas, Paint paint, float cx, float cy, float u,
                                        Style style, IconState state) {
        float d = state.density;
        float r = style == Style.PREVIEW ? u * 0.75f : u - 2.5f * d;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(style == Style.PREVIEW ? u * 0.16f : Math.min(3f * d, u * 2f * 0.09f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.argb(70, 255, 255, 255));
        ICON_RECT.set(cx - r, cy - r, cx + r, cy + r);
        RectF oval = ICON_RECT;
        canvas.drawArc(oval, -90, 360, false, paint);
        paint.setColor(state.accent);
        float sweep = state.batteryPct * 3.6f;
        canvas.drawArc(oval, -90, sweep, false, paint);
        if (style == Style.HERITAGE && state.batteryPulse > 0.01f) {
            float pulse = state.batteryPulse;
            float baseStroke = paint.getStrokeWidth();
            paint.setStrokeWidth(baseStroke * (1.8f + 0.8f * pulse));
            paint.setColor(Accent.withAlpha(state.accent, Math.round(90 * pulse)));
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStrokeWidth(baseStroke * (1f + 0.4f * pulse));
            paint.setColor(Accent.withAlpha(Color.WHITE, Math.round(185 * pulse)));
            canvas.drawArc(oval, -90, sweep, false, paint);
            paint.setStrokeWidth(baseStroke);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(style == Style.PREVIEW ? u * 0.525f : Math.min(11f * d, u * 2f * 0.34f));
        paint.setFakeBoldText(true);
        canvas.drawText(state.batteryPct + "%", cx, cy + (style == Style.PREVIEW ? u * 0.19f
                        : paint.getTextSize() * 0.36f), paint);
    }

    /** Animated weather glyph for the Heritage card: drifting
     *  cloud, falling rain or snow, slowly turning sun rays, moon
     *  at night. Redrawn by the host while the Board is open. */
    private static void drawWeatherAnimated(Canvas canvas, Paint paint, float cx, float cy, float r,
                                            IconState state) {
        int code = state.weatherCode;
        boolean day = state.weatherDay;
        int accent = state.accent;
        float t = (System.currentTimeMillis() % 60000) / 1000f;
        boolean clear = code == 0 || code == 1;
        boolean partly = code == 2;
        boolean fog = code == 45 || code == 48;
        boolean rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82);
        boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
        boolean storm = code >= 95;
        if (clear || partly) {
            float sx = partly ? cx - r*0.45f : cx, sy = partly ? cy - r*0.45f : cy;
            float sr = partly ? r*0.42f : r*0.55f;
            if (day) {
                paint.setColor(accent);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(r*0.14f);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45 + t * 6);
                    canvas.drawLine(sx + (float)Math.cos(a)*sr*1.25f, sy + (float)Math.sin(a)*sr*1.25f,
                            sx + (float)Math.cos(a)*sr*1.6f, sy + (float)Math.sin(a)*sr*1.6f, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(sx, sy, sr, paint);
            } else {
                paint.setColor(accent);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(sx, sy, sr, paint);
                paint.setColor(Color.rgb(28, 36, 46));
                canvas.drawCircle(sx + sr*0.45f, sy - sr*0.3f, sr*0.85f, paint);
            }
            if (clear) return;
        }
        float drift = (float)Math.sin(t * 0.9f) * r * 0.08f;
        float cloudY = cy + (partly ? r*0.25f : -r*0.1f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Accent.blend(Color.WHITE, accent, 0.30f));
        canvas.drawCircle(cx - r*0.45f + drift, cloudY + r*0.12f, r*0.42f, paint);
        canvas.drawCircle(cx + drift, cloudY - r*0.18f, r*0.55f, paint);
        canvas.drawCircle(cx + r*0.48f + drift, cloudY + r*0.14f, r*0.4f, paint);
        canvas.drawRect(cx - r*0.8f + drift, cloudY + r*0.05f, cx + r*0.85f + drift, cloudY + r*0.42f, paint);
        if (fog) {
            paint.setColor(Accent.blend(Color.WHITE, accent, 0.55f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r*0.12f);
            for (int i = 0; i < 2; i++) {
                float y = cy + r*(0.62f + i*0.3f);
                canvas.drawLine(cx - r*0.6f, y, cx + r*0.6f, y, paint);
            }
        } else if (rain || storm) {
            paint.setColor(accent);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r*0.13f);
            for (int i = -1; i <= 1; i++) {
                float phase = ((t * 1.4f + (i + 1) * 0.33f) % 1f);
                float x = cx + i * r * 0.45f;
                float y = cy + r*0.5f + phase * r*0.45f;
                canvas.drawLine(x, y, x - r*0.08f, y + r*0.28f, paint);
            }
            if (storm) {
                paint.setColor(accent);
                paint.setStyle(Paint.Style.FILL);
                Path bolt = ICON_PATH;
                bolt.reset();
                bolt.moveTo(cx + r*0.12f, cy + r*0.35f);
                bolt.lineTo(cx - r*0.18f, cy + r*0.85f);
                bolt.lineTo(cx + r*0.02f, cy + r*0.85f);
                bolt.lineTo(cx - r*0.12f, cy + r*1.15f);
                bolt.lineTo(cx + r*0.3f, cy + r*0.62f);
                bolt.lineTo(cx + r*0.08f, cy + r*0.62f);
                bolt.close();
                canvas.drawPath(bolt, paint);
            }
        } else if (snow) {
            paint.setColor(Accent.blend(Color.WHITE, accent, 0.45f));
            paint.setStyle(Paint.Style.FILL);
            for (int i = -1; i <= 1; i++) {
                float phase = ((t * 0.7f + (i + 1) * 0.33f) % 1f);
                float x = cx + i * r * 0.45f + (float)Math.sin(t*2 + i) * r*0.06f;
                canvas.drawCircle(x, cy + r*0.55f + phase * r*0.45f, r*0.09f, paint);
            }
        }
    }

    /** Static weather glyph (miniature and Orbital): sun/moon +
     *  cloud, per-style coordinates preserved in the table. */
    private static void drawWeatherStatic(Canvas canvas, Paint paint, float cx,
                                          float cy, float u, Style style,
                                          IconState state) {
        boolean preview = style == Style.PREVIEW;
        float sunX = preview ? -0.4f : -0.35f, sunY = sunX;
        float sunR = preview ? 0.325f : 0.42f;
        float moonR = preview ? 0.35f : 0.48f;
        float biteX = preview ? -0.225f : -0.08f;
        float biteY = preview ? -0.525f : -0.52f;
        float biteR = preview ? 0.3f : 0.4f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(state.accent);
        if (state.weatherDay) {
            canvas.drawCircle(cx + sunX * u, cy + sunY * u, sunR * u, paint);
        } else {
            Path moon = ICON_PATH;
            moon.reset();
            moon.addCircle(cx + sunX * u, cy + sunY * u, moonR * u, Path.Direction.CW);
            Path bite = ICON_PATH2;
            bite.reset();
            bite.addCircle(cx + biteX * u, cy + biteY * u, biteR * u, Path.Direction.CW);
            moon.op(bite, Path.Op.DIFFERENCE);
            canvas.drawPath(moon, paint);
        }
        paint.setColor(Accent.blend(Color.WHITE, state.accent, 0.30f));
        if (preview) {
            Path cloud = ICON_PATH;
            cloud.reset();
            cloud.addCircle(cx - u * 0.2f, cy + u * 0.25f, u * 0.375f, Path.Direction.CW);
            cloud.addCircle(cx + u * 0.25f, cy + u * 0.15f, u * 0.45f, Path.Direction.CW);
            ICON_RECT.set(cx - u * 0.6f, cy + u * 0.15f,
                    cx + u * 0.7f, cy + u * 0.6f);
            cloud.addRoundRect(ICON_RECT, u * 0.225f, u * 0.225f,
                    Path.Direction.CW);
            canvas.drawPath(cloud, paint);
        } else {
            canvas.drawCircle(cx - u * 0.3f, cy + u * 0.35f, u * 0.42f, paint);
            canvas.drawCircle(cx + u * 0.25f, cy + u * 0.22f, u * 0.52f, paint);
            canvas.drawRect(cx - u * 0.68f, cy + u * 0.3f, cx + u * 0.72f, cy + u * 0.72f, paint);
        }
    }

    private static void drawTorch(Canvas canvas, Paint paint, float cx, float cy, float u, Style style,
                                  IconState state, boolean active) {
        // Accent detail: white body, accent head + button; fully
        // accent only when lit (state, not decoration). The Orbital
        // glyph has no button; the Heritage body bottom is rounded.
        float topHalf = style == Style.ORBITAL ? 0.55f : style == Style.PREVIEW ? 0.4f : 0.46f;
        float topY = style == Style.ORBITAL ? 0.95f : style == Style.PREVIEW ? 0.75f : 0.78f;
        float neckHalf = style == Style.ORBITAL ? 0.3f : style == Style.PREVIEW ? 0.25f : 0.26f;
        float neckY = style == Style.ORBITAL ? 0.3f : style == Style.PREVIEW ? 0.25f : 0.28f;
        float bottomY = style == Style.ORBITAL ? 0.98f : style == Style.PREVIEW ? 0.75f : 0.8f;
        float shoulderY = style == Style.HERITAGE ? 0.62f : style == Style.ORBITAL ? 0.8f : bottomY;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? state.accent : Color.WHITE);
        Path body = ICON_PATH;
            body.reset();
        body.moveTo(cx - topHalf * u, cy - topY * u);
        body.lineTo(cx + topHalf * u, cy - topY * u);
        body.lineTo(cx + neckHalf * u, cy - neckY * u);
        body.lineTo(cx + neckHalf * u, cy + shoulderY * u);
        if (style != Style.PREVIEW) {
            body.quadTo(cx + neckHalf * u, cy + bottomY * u, cx, cy + bottomY * u);
            body.quadTo(cx - neckHalf * u, cy + bottomY * u, cx - neckHalf * u, cy + shoulderY * u);
        } else {
            body.lineTo(cx - neckHalf * u, cy + bottomY * u);
        }
        body.lineTo(cx - neckHalf * u, cy - neckY * u);
        body.close();
        canvas.drawPath(body, paint);
        if (!active) {
            paint.setColor(state.accent);
            Path head = ICON_PATH2;
                head.reset();
            head.moveTo(cx - topHalf * u, cy - topY * u);
            head.lineTo(cx + topHalf * u, cy - topY * u);
            head.lineTo(cx + neckHalf * u, cy - neckY * u);
            head.lineTo(cx - neckHalf * u, cy - neckY * u);
            head.close();
            canvas.drawPath(head, paint);
            if (style == Style.PREVIEW) {
                canvas.drawCircle(cx, cy + u * 0.2f, u * 0.09f, paint);
            } else if (style == Style.HERITAGE) {
                canvas.drawCircle(cx, cy + u * 0.18f, u * 0.11f, paint);
            }
        }
    }

    private static void drawSun(Canvas canvas, Paint paint, float cx, float cy, float u, Style style,
                                int accent, boolean filled) {
        float rayFrom = style == Style.ORBITAL ? 1.25f : style == Style.PREVIEW ? 0.5f : 0.62f;
        float rayTo = style == Style.ORBITAL ? 1.85f : style == Style.PREVIEW ? 0.75f : 0.92f;
        float rayStroke = style == Style.ORBITAL ? 0.32f : style == Style.PREVIEW ? 0.15f : 0.16f;
        float discR = style == Style.ORBITAL ? (filled ? 0.85f : 0.8f)
                : style == Style.PREVIEW ? (filled ? 0.375f : 0.325f) : 0.42f;
        paint.setColor(accent);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(rayStroke * u);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            canvas.drawLine(cx + (float) Math.cos(a) * rayFrom * u,
                    cy + (float) Math.sin(a) * rayFrom * u, cx + (float) Math.cos(a) * rayTo * u,
                    cy + (float) Math.sin(a) * rayTo * u, paint);
        }
        if (filled) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, discR * u, paint);
        } else {
            if (style == Style.HERITAGE) paint.setStrokeWidth(u * 0.15f);
            canvas.drawCircle(cx, cy, discR * u, paint);
        }
    }

    /** Flat cogwheel (Heritage gear): one solid silhouette, six
     *  wide stubby trapezoid teeth with deep notches, punched
     *  centre. No thin spokes or outer ring, so it never reads as
     *  a ship's wheel, and the teeth stay legible at pill size. */
    private static void drawGearHeritage(Canvas canvas, Paint paint, float cx, float cy, float u, int accent) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE); // accent lives in the centre
        float tipR = u * 0.96f;   // outer radius, tooth tips
        float rootR = u * 0.66f;  // root radius, notch bottoms
        int teeth = 6;
        float pitch = 360f / teeth;
        float tipHalf = pitch * 0.22f;   // tooth tip spans 44% of pitch
        float rootHalf = pitch * 0.32f;  // tooth base spans 64% of pitch
        Path path = ICON_PATH;
        path.reset();
        path.setFillType(Path.FillType.EVEN_ODD);
        for (int i = 0; i < teeth; i++) {
            float a = i * pitch - 90f;
            arcPoints(path, cx, cy, rootR, a - pitch + rootHalf, a - rootHalf, i == 0);
            linePolar(path, cx, cy, tipR, a - tipHalf);
            arcPoints(path, cx, cy, tipR, a - tipHalf, a + tipHalf, false);
            linePolar(path, cx, cy, rootR, a + rootHalf);
        }
        path.close();
        path.addCircle(cx, cy, u * 0.30f, Path.Direction.CW);
        canvas.drawPath(path, paint);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, u * 0.30f, paint);
        paint.setColor(Color.rgb(28, 36, 46));
        canvas.drawCircle(cx, cy, u * 0.13f, paint);
    }

    private static void linePolar(Path path, float cx, float cy, float r, float deg) {
        double rad = Math.toRadians(deg);
        path.lineTo(cx + (float) (r * Math.cos(rad)), cy + (float) (r * Math.sin(rad)));
    }

    private static void arcPoints(Path path, float cx, float cy, float r, float fromDeg, float toDeg,
                                  boolean moveFirst) {
        int steps = Math.max(2, Math.round((toDeg - fromDeg) / 6f));
        for (int i = 0; i <= steps; i++) {
            float deg = fromDeg + (toDeg - fromDeg) * i / steps;
            double rad = Math.toRadians(deg);
            float x = cx + (float) (r * Math.cos(rad));
            float y = cy + (float) (r * Math.sin(rad));
            if (i == 0 && moveFirst) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
    }

    /** Miniature gear: six rounded teeth, white with accent centre. */
    private static void drawGearPreview(Canvas canvas, Paint paint, float cx, float cy, float u, int accent) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        for (int i = 0; i < 6; i++) {
            canvas.save();
            canvas.rotate(i * 60, cx, cy);
            canvas.drawRoundRect(cx - u * 0.21f, cy - u * 0.8f,
                    cx + u * 0.21f, cy - u * 0.4f, u * 0.1f, u * 0.1f, paint);
            canvas.restore();
        }
        canvas.drawCircle(cx, cy, u * 0.575f, paint);
        paint.setColor(accent);
        canvas.drawCircle(cx, cy, u * 0.25f, paint);
        paint.setColor(Color.rgb(28, 36, 46));
        canvas.drawCircle(cx, cy, u * 0.11f, paint);
    }

    // --- Heritage card (overlay + miniature) ---------------------

    /** Host hooks for the Heritage card: icon views (live state),
     *  press feedback and click action stay with the host; the
     *  miniature passes no-ops/null. */
    interface Host {
        View iconView(Item item);
        void pressFeedback(View card);
        View.OnClickListener clickListener(Item item);
    }

    static final class CardParams {
        boolean miniature;
        /** Real Board scale (overlay) or miniature scale; the
         *  miniature font factor and detail thresholds derive
         *  from it exactly as the two hosts did. */
        float scale = 1f;
        float density = 1f;
        int accent = Accent.DEFAULT;
        Host host;
    }

    /** Built card plus the live text/icon refs the overlay keeps
     *  updating (the miniature ignores them). */
    static final class CardResult {
        LinearLayout card;
        TextView time, seconds, date, dateValue, dateFull;
        TextView weatherTemp, weatherLabel, weatherCity;
        TextView eventTime, eventTitle, eventCountdown;
        TextView batteryDetail, toggleLabel;
        View icon;
    }

    private static final class CardBuilder {
        private final Context ctx;
        private final Item item;
        private final int slot;
        private final CardParams p;
        private final float fs; // miniature font factor
        final CardResult result = new CardResult();

        CardBuilder(Context ctx, Item item, int slot, CardParams p) {
            this.ctx = ctx;
            this.item = item;
            this.slot = slot;
            this.p = p;
            this.fs = Math.max(0.48f, p.scale * 0.72f);
        }

        private int px(float dp) {
            return Math.round(dp * p.density);
        }

        private FitTextView text(String value, float spReal, float spPreview, boolean bold, int color) {
            FitTextView t = new FitTextView(ctx);
            t.setText(value);
            t.setTextColor(color);
            if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setSingleLine(true);
            t.setEllipsize(null);
            t.setMaxTextSp(p.miniature ? spPreview * fs : spReal * p.scale);
            return t;
        }

        private View icon(float dpReal, float dpPreview) {
            View icon = p.host.iconView(item);
            int size = p.miniature ? px(Math.round(dpPreview * fs)) : Math.round(dpReal * p.scale * p.density);
            icon.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            result.icon = icon;
            return icon;
        }

        private LinearLayout column(int padLeftDp) {
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(px(padLeftDp), 0, 0, 0);
            col.setLayoutParams(new LinearLayout.LayoutParams( 0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            return col;
        }

        private static LinearLayout.LayoutParams matchWidth() {
            return new LinearLayout.LayoutParams( LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
        }

        private static LinearLayout.LayoutParams weight() {
            return new LinearLayout.LayoutParams( 0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        }

        /** Detail line under a narrow-width threshold: the overlay
         *  keeps the view GONE (live refs), the miniature omits
         *  it; thresholds and wording are unchanged. */
        private void addDetail(LinearLayout parent, TextView view, boolean belowThreshold) {
            if (belowThreshold) {
                if (p.miniature) return;
                view.setVisibility(View.GONE);
            }
            parent.addView(view);
        }

        CardResult build() {
            LinearLayout card = new LinearLayout(ctx);
            result.card = card;
            card.setBackground(cardBackground(item.active, p.accent, p.density, p.miniature));
            card.setGravity(Gravity.CENTER_VERTICAL);
            int pad = p.miniature ? px(Math.round(8 * Math.max(0.5f, p.scale)))
                    : Math.round((slot == 0 ? 11 : slot == 1 ? 12 : 4)
                            * p.scale * p.density);
            card.setPadding(pad, 0, pad, 0);
            p.host.pressFeedback(card);
            View.OnClickListener click = p.host.clickListener(item);
            if (click != null) card.setOnClickListener(click);
            switch (item.id) {
                case 0: buildTime(card); break;
                case 4: buildDate(card); break;
                case 5: buildWeather(card); break;
                case 6: buildEvent(card); break;
                case 1: buildBattery(card); break;
                case 2: buildSound(card); break;
                case 8: buildFavorites(card); break;
                case 9: case 10: buildToggle(card); break;
                default: break; // retired id 3: empty card, as before
            }
            return result;
        }

        private void buildTime(LinearLayout card) {
            if (slot == 0) {
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.BOTTOM);
                result.time = text(item.value, 24, 21, true, Color.WHITE);
                result.seconds = text(item.seconds, 13, 12, true, p.accent);
                result.seconds.setPadding(px(2), 0, 0, px(3));
                row.addView(result.time);
                row.addView(result.seconds);
                card.addView(row);
                result.date = text(item.sub, 12, 11, false, MUTED);
                result.date.setLayoutParams(matchWidth());
                card.addView(result.date);
            } else if (slot == 1) {
                card.setOrientation(LinearLayout.HORIZONTAL);
                result.time = text(item.value, 18, 16, true, Color.WHITE);
                result.seconds = text(item.seconds, 12, 11, true, p.accent);
                result.seconds.setPadding(px(2), 0, px(p.miniature ? 10 : 12), 0);
                card.addView(result.time);
                card.addView(result.seconds);
                result.date = text(item.sub, 13, 12, false, MUTED);
                result.date.setLayoutParams(weight());
                card.addView(result.date);
            } else {
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER);
                result.time = text(item.value, 15, 14, true, Color.WHITE);
                card.addView(result.time);
            }
        }

        /** Date in Heritage (1.9.2), readable at every size:
         *  grande = icône + date courte + date complète dessous ;
         *  fine = icône + date complète ; pastille = date courte
         *  seule, comme l'heure et la température. FitTextView
         *  rétrécit au lieu de tronquer. */
        private void buildDate(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            if (slot == 0) {
                card.addView(icon(40, 34));
                LinearLayout col = column(p.miniature ? 8 : 10);
                result.dateValue = text(item.value, 20, 18, true, Color.WHITE);
                result.dateValue.setLayoutParams(matchWidth());
                col.addView(result.dateValue);
                result.dateFull = text(item.sub, 12, 11, false, MUTED);
                result.dateFull.setLayoutParams(matchWidth());
                col.addView(result.dateFull);
                card.addView(col);
            } else if (slot == 1) {
                card.addView(icon(28, 25));
                result.dateFull = text(item.sub, 14, 13, true, Color.WHITE);
                result.dateFull.setPadding(px(p.miniature ? 8 : 10), 0, 0, 0);
                result.dateFull.setLayoutParams(weight());
                card.addView(result.dateFull);
            } else {
                card.setGravity(Gravity.CENTER);
                result.dateValue = text(item.value, 14, 13, true, Color.WHITE);
                card.addView(result.dateValue);
            }
        }

        private void buildWeather(LinearLayout card) {
            if (slot == 0) {
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(icon(p.scale < 0.7f ? 26 : 32, 28));
                result.weatherTemp = text(item.value, 22, 20, true, Color.WHITE);
                result.weatherTemp.setPadding(px(p.miniature ? 5 : 6), 0, 0, 0);
                row.addView(result.weatherTemp);
                card.addView(row);
                // Narrow panel: drop city first, then condition, so
                // the temperature always stays whole and readable.
                result.weatherLabel = text(item.sub, 13, 12, true, Color.WHITE);
                result.weatherLabel.setLayoutParams(matchWidth());
                addDetail(card, result.weatherLabel, p.scale < 0.6f);
                result.weatherCity = text(item.extra, 11, 10.5f, false, MUTED);
                result.weatherCity.setLayoutParams(matchWidth());
                addDetail(card, result.weatherCity, p.scale < 0.75f);
            } else if (slot == 1) {
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.addView(icon(p.scale < 0.7f ? 22 : 28, 24));
                result.weatherTemp = text(item.value, 17, 15, true, Color.WHITE);
                result.weatherTemp.setPadding(px(p.miniature ? 5 : 6), 0, px(p.miniature ? 9 : 10), 0);
                card.addView(result.weatherTemp);
                result.weatherLabel = text(item.sub, 14, 13, true, Color.WHITE);
                addDetail(card, result.weatherLabel, p.scale < 0.6f);
                result.weatherCity = text(item.extra, 12, 11, false, MUTED);
                result.weatherCity.setPadding(px(8), 0, 0, 0);
                result.weatherCity.setLayoutParams(weight());
                addDetail(card, result.weatherCity, p.scale < 0.75f);
            } else {
                // Pastille: temperature value only.
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER);
                result.weatherTemp = text(item.value, 15, 14, true, Color.WHITE);
                card.addView(result.weatherTemp);
            }
        }

        private void buildEvent(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            if (slot != 2) card.addView(icon(9, 14));
            if (slot == 0) {
                LinearLayout col = column(p.miniature ? 6 : 10);
                result.eventTime = text(item.value, 20, 18, true, Color.WHITE);
                col.addView(result.eventTime);
                result.eventTitle = text(item.sub, 13, 12, true, Color.WHITE);
                result.eventTitle.setLayoutParams(matchWidth());
                col.addView(result.eventTitle);
                result.eventCountdown = text(item.extra, 12, 11, false, p.accent);
                addDetail(col, result.eventCountdown, p.scale < 0.6f
                                || (p.miniature && item.extra.isEmpty()));
                card.addView(col);
            } else if (slot == 1) {
                result.eventTime = text(item.value, 16, 14, true, Color.WHITE);
                result.eventTime.setPadding(px(p.miniature ? 6 : 10), 0, px(p.miniature ? 9 : 10), 0);
                card.addView(result.eventTime);
                result.eventTitle = text(item.sub, 14, 13, true, Color.WHITE);
                result.eventTitle.setLayoutParams(weight());
                card.addView(result.eventTitle);
                result.eventCountdown = text(item.extra, 12, 11, false, p.accent);
                result.eventCountdown.setPadding(px(8), 0, 0, 0);
                addDetail(card, result.eventCountdown, p.scale < 0.55f
                                || (p.miniature && item.extra.isEmpty()));
            } else {
                card.setGravity(Gravity.CENTER);
                result.eventTime = text(item.value, 14, 13, true, Color.WHITE);
                card.addView(result.eventTime);
                if (!p.miniature) {
                    // Hidden live refs, as the overlay always kept.
                    result.eventTitle = text("", 1, 1, false, Color.WHITE);
                    result.eventTitle.setVisibility(View.GONE);
                    card.addView(result.eventTitle);
                    result.eventCountdown = text("", 1, 1, false, p.accent);
                    result.eventCountdown.setVisibility(View.GONE);
                    card.addView(result.eventCountdown);
                }
            }
        }

        private void buildBattery(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            if (slot == 0 || slot == 1) {
                card.addView(icon(slot == 0 ? 44 : 32, slot == 0 ? 34 : 25));
                LinearLayout col = column(p.miniature ? 8 : 10);
                col.addView(text(L.t("Batterie"), slot == 0 ? 15 : 14, slot == 0 ? 14 : 13, true, Color.WHITE));
                if (!p.miniature) {
                    // Charging infos; hidden when not charging, so
                    // the resting card is unchanged. The miniature
                    // never showed this line.
                    result.batteryDetail = text(item.detail, slot == 0 ? 12 : 11, 11, false, p.accent);
                    result.batteryDetail.setVisibility( item.detail.isEmpty() ? View.GONE : View.VISIBLE);
                    col.addView(result.batteryDetail);
                }
                card.addView(col);
            } else {
                card.setGravity(Gravity.CENTER);
                card.addView(icon(34, 24));
            }
        }

        private void buildSound(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            if (slot == 2) {
                card.setGravity(Gravity.CENTER);
                card.addView(icon(28, 24));
                return;
            }
            card.addView(icon(slot == 0 ? 40 : 28, slot == 0 ? 34 : 25));
            TextView label = text(slot == 0 ? item.label : L.t("Son · ") + item.label,
                    slot == 0 ? 15 : 14, slot == 0 ? 14 : 13, true, Color.WHITE);
            label.setPadding(px(p.miniature ? 8 : 10), 0, 0, 0);
            card.addView(label);
        }

        private void buildFavorites(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.addView(icon(slot == 0 ? 34 : 26, slot == 0 ? 34 : slot == 1 ? 25 : 24));
            if (slot != 2) {
                TextView label = text("Favorites", slot == 0 ? 15 : 13, slot == 0 ? 14 : 13, true, Color.WHITE);
                label.setPadding(px(8), 0, 0, 0);
                card.addView(label);
            } else {
                card.setGravity(Gravity.CENTER);
            }
        }

        private void buildToggle(LinearLayout card) {
            card.setOrientation(LinearLayout.HORIZONTAL);
            if (slot == 0) {
                card.addView(icon(40, 34));
                LinearLayout col = column(p.miniature ? 8 : 10);
                TextView title = text(item.name, 15, 14, true, Color.WHITE);
                title.setLayoutParams(matchWidth());
                col.addView(title);
                result.toggleLabel = text(item.sub, 12, 11, false, item.active ? p.accent : MUTED);
                result.toggleLabel.setLayoutParams(matchWidth());
                col.addView(result.toggleLabel);
                card.addView(col);
            } else if (slot == 1) {
                card.addView(icon(28, 25));
                result.toggleLabel = text(toggleLabelText(item, slot), 14, 13, true, Color.WHITE);
                result.toggleLabel.setPadding(px(p.miniature ? 8 : 10), 0, 0, 0);
                if (!p.miniature) {
                    result.toggleLabel.setLayoutParams(weight());
                }
                card.addView(result.toggleLabel);
            } else {
                card.setGravity(Gravity.CENTER);
                card.addView(icon(28, 24));
                if (SHOW_LABELS) {
                    // Name always shown (see class doc): this is
                    // the pastille label the overlay intended but
                    // never displayed, now in both Heritage hosts.
                    result.toggleLabel = text(item.name, 13, 12, true, Color.WHITE);
                    result.toggleLabel.setPadding(px(4), 0, 0, 0);
                    if (!p.miniature) {
                        result.toggleLabel.setLayoutParams(weight());
                    }
                    card.addView(result.toggleLabel);
                }
            }
        }
    }

    /** Heritage card background, active toggle state included;
     *  shared by the builder and the overlay's live refresh. */
    static GradientDrawable cardBackground(boolean active, int accent, float density, boolean miniature) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? Accent.activeCardBg(accent) : Color.rgb(28, 36, 46));
        bg.setCornerRadius(miniature ? Math.round(12 * density) : 22 * density);
        if (active) bg.setStroke(Math.max(1, Math.round(density)), accent);
        return bg;
    }

    static CardResult buildHeritageCard(Context ctx, Item item, int slot, CardParams params) {
        return new CardBuilder(ctx, item, slot, params).build();
    }
}
