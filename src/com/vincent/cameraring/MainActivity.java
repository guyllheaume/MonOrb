package com.vincent.cameraring;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private RingView preview;
    private TextView statusText;
    private Switch enableSwitch;
    private boolean updatingSwitch = false;
    private android.view.View hubGrid;
    private LinearLayout pinnedArea;
    private android.view.View titleRowView;
    private LinearLayout sectionNav;
    private LinearLayout stickyStack;
    private String stickySignature = "";
    private boolean previewShrunk;
    private final java.util.List<Object[]> stickyBlocs = new java.util.ArrayList<>();
    private TextView sectionNavTitle;
    private ScrollView mainScroll;
    private LinearLayout briefPreview;
    private android.widget.FrameLayout briefPreviewFrame;
    private LinearLayout briefPreviewPanel;
    private android.widget.FrameLayout briefPreviewGear;
    private LinearLayout briefMenuList;
    private OrbAvatarView previewOrbitalAvatar;
    private boolean orbitalStyle() { return Prefs.intValue(prefs, "briefStyle", 0) == 1; }
    private boolean scrollingStyle() { return briefStyle() == 2; }
    private int briefStyle() { return Prefs.intValue(prefs, "briefStyle", 0); }
    private TextView briefPlacesCounter;
    private final java.util.Map<String, android.view.View> sectionViews = new java.util.LinkedHashMap<>();
    private String currentSection = null;

    @Override
    public void onBackPressed() {
        if (currentSection != null) {
            showSection(null);
        } else {
            super.onBackPressed();
        }
    }

    private static final int REQUEST_EXPORT_SETTINGS = 61;
    private static final int REQUEST_IMPORT_SETTINGS = 62;

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_EXPORT_SETTINGS) {
            exportSettingsTo(uri);
        } else if (requestCode == REQUEST_IMPORT_SETTINGS) {
            importSettingsFrom(uri);
        }
    }

    private void exportSettingsTo(Uri uri) {
        new Thread(() -> {
            String error = null;
            try {
                String json = SettingsTransfer.exportJson(prefs);
                try (java.io.OutputStream out =
                             getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new java.io.IOException("flux");
                    out.write(json.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                error = e.getMessage();
            }
            final String failure = error;
            runOnUiThread(() -> Toast.makeText(this,
                    failure == null ? L.t("Réglages exportés")
                            : L.t("Export impossible : ") + failure,
                    Toast.LENGTH_LONG).show());
        }).start();
    }

    private void importSettingsFrom(Uri uri) {
        new Thread(() -> {
            SettingsTransfer.Parsed parsed = null;
            String error = null;
            try {
                StringBuilder text = new StringBuilder();
                try (java.io.InputStream in =
                             getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new java.io.IOException("flux");
                    byte[] buffer = new byte[8192];
                    int total = 0, read;
                    while ((read = in.read(buffer)) > 0) {
                        total += read;
                        if (total > SettingsTransfer.MAX_BYTES) {
                            throw new java.io.IOException(
                                    L.t("fichier trop gros"));
                        }
                        text.append(new String(buffer, 0, read,
                                java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                parsed = SettingsTransfer.parse(text.toString());
            } catch (Exception e) {
                error = e.getMessage();
            }
            final SettingsTransfer.Parsed ready = parsed;
            final String failure = error;
            runOnUiThread(() -> {
                if (ready == null) {
                    Toast.makeText(this,
                            L.t("Import impossible : ")
                                    + (failure == null
                                            ? L.t("fichier illisible")
                                            : failure),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                // Confirmation before anything is replaced.
                new AlertDialog.Builder(this)
                        .setTitle(L.t("Importer ces réglages ?"))
                        .setMessage(ready.accepted
                                + L.t(" réglages valides")
                                + (ready.ignored > 0
                                        ? ", " + ready.ignored
                                                + L.t(" entrées ignorées (inconnues ou invalides)")
                                        : "")
                                + L.t(".\n\nTes réglages MonOrb actuels seront remplacés. Le diagnostic, les rendez-vous et la météo ne sont pas touchés."))
                        .setNegativeButton(L.t("Annuler"), null)
                        .setPositiveButton(L.t("Remplacer"), (dialog, which) -> {
                            float oldZoom = Prefs.floatValue(
                                    prefs, "uiZoom", 92.5f);
                            int oldLanguage = Prefs.intValue(
                                    prefs, "language", 0);
                            try {
                                SettingsTransfer.apply(prefs, ready);
                            } catch (Exception e) {
                                Toast.makeText(this,
                                        L.t("Import impossible : ")
                                                + e.getMessage(),
                                        Toast.LENGTH_LONG).show();
                                return;
                            }
                            L.init(this);
                            refreshQsTile();
                            setQsTileComponentEnabled(Prefs.boolValue(
                                    prefs, "qsTileEnabled", true));
                            Toast.makeText(this, L.t("Réglages importés"),
                                    Toast.LENGTH_SHORT).show();
                            // Zoom is baked into the activity
                            // density at creation: recreate only
                            // when it actually changed.
                            if (Prefs.floatValue(prefs, "uiZoom", 92.5f)
                                    != oldZoom
                                    || Prefs.intValue(prefs, "language", 0)
                                            != oldLanguage) {
                                recreate();
                            } else {
                                rebuildUiPreservingScroll();
                            }
                        })
                        .show();
            });
        }).start();
    }

    private int accent() { return Accent.color(prefs); }
    private int accentText() { return Accent.textOn(prefs, lightTheme()); }

    /** One switch grammar on every page (1.9.1 polish): checked is
     *  unmistakably lit in the accent; unchecked is deliberately
     *  dark and extinguished, never an accent thumb on a grey track.
     *  Disabled switches are darker still. */
    private void styleSwitch(Switch sw) {
        int[][] states = new int[][]{
                new int[]{-android.R.attr.state_enabled},
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int offThumb = lightTheme() ? Color.rgb(92, 104, 118)
                : Color.rgb(57, 69, 83);
        int disabledThumb = lightTheme() ? Color.rgb(148, 160, 172)
                : Color.rgb(38, 48, 60);
        sw.setThumbTintList(new ColorStateList(states, new int[]{
                disabledThumb, accent(), offThumb}));
        int onTrack = Color.argb(150, Color.red(accent()),
                Color.green(accent()), Color.blue(accent()));
        int offTrack = lightTheme() ? Color.rgb(203, 213, 225)
                : Color.rgb(27, 37, 49);
        int disabledTrack = lightTheme() ? Color.rgb(226, 232, 240)
                : Color.rgb(18, 25, 34);
        sw.setTrackTintList(new ColorStateList(states, new int[]{
                disabledTrack, onTrack, offTrack}));
    }

    private void showSection(String section) {
        currentSection = section;
        if (prefs != null) {
            if (section == null) prefs.edit().remove("uiSection").apply();
            else prefs.edit().putString("uiSection", section).apply();
        }
        if (hubGrid != null) hubGrid.setVisibility(section == null
                ? android.view.View.VISIBLE : android.view.View.GONE);
        for (java.util.Map.Entry<String, android.view.View> entry : sectionViews.entrySet()) {
            entry.getValue().setVisibility(entry.getKey().equals(section)
                    ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (preview != null) preview.setVisibility(section == null || "Monocle".equals(section)
                || "Apparence".equals(section)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (briefPreview != null) briefPreview.setVisibility("Board".equals(section)
                || "Apparence".equals(section)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (pinnedArea != null) pinnedArea.setVisibility(android.view.View.VISIBLE);
        boolean home = section == null;
        if (titleRowView != null) titleRowView.setVisibility(home
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (enableSwitch != null) enableSwitch.setVisibility(home
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (statusText != null) statusText.setVisibility(home
                ? android.view.View.VISIBLE : android.view.View.GONE);
        if (sectionNav != null) sectionNav.setVisibility(home
                ? android.view.View.GONE : android.view.View.VISIBLE);
        if (sectionNavTitle != null && section != null) {
            sectionNavTitle.setText(L.t(section).toUpperCase(L.locale()));
        }
        if (pinnedArea != null) {
            int screenHdp = Math.round(getResources().getDisplayMetrics().heightPixels
                    / getResources().getDisplayMetrics().density);
            int sectionTop = dp(34) + dp(Math.round(screenHdp * 0.08f));
            pinnedArea.setPadding(dp(18), home ? dp(38) + dp(Math.round(screenHdp * 0.10f)) : sectionTop, dp(18), dp(2));
        }
    }

    private android.view.View sectionIcon(String kind) {
        return new android.view.View(this) {
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                super.onDraw(canvas);
                float cx = getWidth() / 2f, cy = getHeight() / 2f;
                float u = Math.min(getWidth(), getHeight()) / 64f;
                android.graphics.Paint paint = new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
                paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                int teal = accent();
                int fg = lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE;
                int muted = Color.rgb(148, 163, 184);
                switch (kind) {
                    case "island": {
                        // Monocle (1.7.10): iris-ring + segmented arcs.
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(4f * u);
                        paint.setColor(teal);
                        canvas.drawArc(new android.graphics.RectF(cx - 15*u, cy - 15*u,
                                cx + 15*u, cy + 15*u), -90, 300, false, paint);
                        paint.setColor(muted);
                        canvas.drawArc(new android.graphics.RectF(cx - 15*u, cy - 15*u,
                                cx + 15*u, cy + 15*u), 210, 60, false, paint);
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(Color.rgb(45, 180, 220));
                        canvas.drawCircle(cx, cy, 6.5f * u, paint);
                        paint.setColor(lightTheme() ? Color.WHITE : Color.rgb(13, 18, 24));
                        canvas.drawCircle(cx, cy, 2.8f * u, paint);
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(3.2f * u);
                        paint.setColor(teal);
                        // Arcs calés sur l'horizontale (1.9.2) :
                        // segment central centré sur 180° à gauche
                        // et 0° à droite, voisins à ±37°, symétrie
                        // parfaite haut/bas et gauche/droite.
                        for (int side = -1; side <= 1; side += 2) {
                            float start = side < 0 ? 131f : -49f;
                            for (int i = 0; i < 3; i++) {
                                canvas.drawArc(new android.graphics.RectF(
                                        cx - 23*u, cy - 23*u, cx + 23*u, cy + 23*u),
                                        start + i * 37f, 24f, false, paint);
                            }
                        }
                        break;
                    }
                    case "brief": {
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(3.5f * u);
                        paint.setColor(fg);
                        canvas.drawRoundRect(cx - 24*u, cy - 19*u, cx + 24*u, cy + 19*u,
                                8*u, 8*u, paint);
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(teal);
                        canvas.drawRoundRect(cx - 17*u, cy - 12*u, cx - 2*u, cy + 1*u,
                                4*u, 4*u, paint);
                        paint.setColor(muted);
                        canvas.drawRoundRect(cx + 2*u, cy - 12*u, cx + 17*u, cy + 1*u,
                                4*u, 4*u, paint);
                        canvas.drawRoundRect(cx - 17*u, cy + 6*u, cx + 17*u, cy + 13*u,
                                3.5f*u, 3.5f*u, paint);
                        break;
                    }
                    case "avatar": {
                        // Orb avatar: dark orb, iris-ring, fine orbit.
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(Color.rgb(13, 22, 32));
                        canvas.drawCircle(cx, cy, 17*u, paint);
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(3.2f * u);
                        paint.setColor(Color.rgb(52, 72, 94));
                        canvas.drawArc(new android.graphics.RectF(
                                cx - 8*u, cy - 8*u, cx + 8*u, cy + 8*u),
                                210, 60, false, paint);
                        paint.setColor(accent());
                        canvas.drawArc(new android.graphics.RectF(
                                cx - 8*u, cy - 8*u, cx + 8*u, cy + 8*u),
                                -90, 300, false, paint);
                        paint.setStrokeWidth(1.6f * u);
                        paint.setColor(Accent.withAlpha(accent(), 190));
                        canvas.save();
                        canvas.rotate(-16f, cx, cy);
                        canvas.drawOval(new android.graphics.RectF(
                                cx - 26*u, cy - 9*u, cx + 26*u, cy + 9*u),
                                paint);
                        canvas.restore();
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(Color.rgb(45, 180, 220));
                        canvas.drawCircle(cx, cy, 3.4f*u, paint);
                        paint.setColor(accent());
                        canvas.drawCircle(cx + 23*u, cy - 7*u, 2.6f*u, paint);
                        break;
                    }
                    case "meteo": {
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(teal);
                        canvas.drawCircle(cx - 14*u, cy - 14*u, 9*u, paint);
                        paint.setColor(Color.rgb(203, 213, 225));
                        canvas.drawCircle(cx - 12*u, cy + 6*u, 12*u, paint);
                        canvas.drawCircle(cx + 2*u, cy - 4*u, 15*u, paint);
                        canvas.drawCircle(cx + 15*u, cy + 7*u, 11*u, paint);
                        canvas.drawRect(cx - 20*u, cy + 4*u, cx + 22*u, cy + 16*u, paint);
                        break;
                    }
                    case "fav": {
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        for (int i = 0; i < 2; i++) {
                            for (int j = 0; j < 2; j++) {
                                paint.setColor((i + j) % 2 == 0 ? teal : muted);
                                float x = cx - 20*u + j * 22*u, y = cy - 20*u + i * 22*u;
                                canvas.drawRoundRect(x, y, x + 17*u, y + 17*u, 4*u, 4*u, paint);
                            }
                        }
                        break;
                    }
                    case "cal": {
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(3.5f * u);
                        paint.setColor(fg);
                        canvas.drawRoundRect(cx - 21*u, cy - 19*u, cx + 21*u, cy + 20*u,
                                6*u, 6*u, paint);
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(teal);
                        canvas.drawRect(cx - 21*u, cy - 19*u, cx + 21*u, cy - 7*u, paint);
                        paint.setColor(muted);
                        for (int dx = -11; dx <= 11; dx += 11) {
                            for (int dy = 2; dy <= 12; dy += 10) {
                                canvas.drawCircle(cx + dx*u, cy + dy*u, 2.4f*u, paint);
                            }
                        }
                        break;
                    }
                    case "comp": {
                        paint.setStrokeWidth(3.5f * u);
                        int[] offsets = {-8, 10, -4};
                        for (int i = 0; i < 3; i++) {
                            float y = cy + (i - 1) * 14*u;
                            paint.setStyle(android.graphics.Paint.Style.STROKE);
                            paint.setColor(muted);
                            canvas.drawLine(cx - 24*u, y, cx + 24*u, y, paint);
                            paint.setStyle(android.graphics.Paint.Style.FILL);
                            paint.setColor(teal);
                            canvas.drawCircle(cx + offsets[i]*u, y, 6*u, paint);
                        }
                        break;
                    }
                    case "perm": {
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(3.5f * u);
                        paint.setColor(teal);
                        android.graphics.Path shield = new android.graphics.Path();
                        shield.moveTo(cx, cy - 23*u);
                        shield.lineTo(cx + 19*u, cy - 15*u);
                        shield.lineTo(cx + 19*u, cy + 3*u);
                        shield.lineTo(cx, cy + 23*u);
                        shield.lineTo(cx - 19*u, cy + 3*u);
                        shield.lineTo(cx - 19*u, cy - 15*u);
                        shield.close();
                        canvas.drawPath(shield, paint);
                        paint.setStrokeWidth(4.5f * u);
                        canvas.drawLine(cx - 8*u, cy + 1*u, cx - 2*u, cy + 8*u, paint);
                        canvas.drawLine(cx - 2*u, cy + 8*u, cx + 10*u, cy - 9*u, paint);
                        break;
                    }
                    case "apparence": {
                        // Palette: accent disc with satellite colour dots.
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor(teal);
                        canvas.drawCircle(cx, cy + 4*u, 15*u, paint);
                        paint.setColor(lightTheme() ? Color.WHITE : Color.rgb(19, 25, 33));
                        canvas.drawCircle(cx - 6*u, cy - 1*u, 4.5f*u, paint);
                        canvas.drawCircle(cx + 7*u, cy + 2*u, 4.5f*u, paint);
                        canvas.drawCircle(cx, cy + 11*u, 4.5f*u, paint);
                        int[] dots = {Color.rgb(248,113,113), Color.rgb(251,191,36),
                                Color.rgb(74,222,128), Color.rgb(167,139,250)};
                        for (int i = 0; i < dots.length; i++) {
                            double a = Math.toRadians(-150 + i * 42);
                            paint.setColor(dots[i]);
                            canvas.drawCircle(cx + (float) Math.cos(a) * 23*u,
                                    cy + 2*u + (float) Math.sin(a) * 23*u, 5*u, paint);
                        }
                        break;
                    }
                    default: {
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(4f * u);
                        paint.setColor(teal);
                        android.graphics.Path pulse = new android.graphics.Path();
                        pulse.moveTo(cx - 25*u, cy + 6*u);
                        pulse.lineTo(cx - 12*u, cy + 6*u);
                        pulse.lineTo(cx - 6*u, cy - 14*u);
                        pulse.lineTo(cx + 2*u, cy + 16*u);
                        pulse.lineTo(cx + 8*u, cy + 6*u);
                        pulse.lineTo(cx + 25*u, cy + 6*u);
                        canvas.drawPath(pulse, paint);
                        break;
                    }
                }
            }
        };
    }

    /** Global settings zoom (bêta 1.5.4): scale this activity's
     *  density so every dp/sp in the settings — titles, hub cards,
     *  blocs, rows, sliders, previews — shrinks or grows together,
     *  coherently, with no layout rewrite. Settings only: the real
     *  Monocle and Board live in the accessibility service with the
     *  system density and keep their own size settings. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        SharedPreferences p = Prefs.get(base);
        float zoom = Math.max(85f, Math.min(110f, Prefs.floatValue(p, "uiZoom", 92.5f)));
        android.content.res.Configuration config =
                new android.content.res.Configuration(base.getResources().getConfiguration());
        int baseDpi = config.densityDpi > 0 ? config.densityDpi
                : Math.round(base.getResources().getDisplayMetrics().density * 160f);
        config.densityDpi = Math.max(120, Math.round(baseDpi * zoom / 100f));
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.get(this);
        L.init(this);
        RingView.migrateItemSpacing(prefs); // espacement dp -> % (1.8.8)
        OrbAvatarView.migrateClickAction(this, prefs);
        Prefs.migrateAnimFps(prefs); // 30/60 -> 30/45/60 (1.9.6)
        // Nettoyage des clés orphelines (audit 2026-12-19), après
        // les migrations ci-dessus : itemSpacing a été converti,
        // mais itemSpacingBaseDp reste comme marqueur de migration
        // et aucune clé brief* persistée n'est renommée/supprimée.
        // Les blocOpen_* encore actifs ou lus en repli sont gardés ;
        // mettre cette liste à jour si un titre de bloc change.
        java.util.Set<String> keepBlocState = new java.util.HashSet<>(
                java.util.Arrays.asList(
                        "blocOpen_1 · Éléments du Monocle", "blocOpen_2 · Forme du Monocle",
                        "blocOpen_3 · Comportement", "blocOpen_4 · Calibrage",
                        "blocOpen_1 · Ce qui s’affiche",
                        "blocOpen_2 · À quoi ça ressemble",
                        "blocOpen_3 · Comment ça bouge",
                        "blocOpen_4 · Calibrage — une fois pour toutes",
                        "blocOpen_Éléments du Board", "blocOpen_Forme du Board",
                        "blocOpen_Tuiles", "blocOpen_Forme du panneau",
                        "blocOpen_Comportement", "blocOpen_Orbe", "blocOpen_Avatar",
                        "blocOpen_Favorites", "blocOpen_Calendriers",
                        "blocOpen_Couleurs du Monocle", "blocOpen_Couleurs",
                        "blocOpen_Diagnostic", "blocOpen_Détail des autorisations",
                        "blocOpen_Interface des réglages",
                        "blocOpen_Interface",
                        "blocOpen_Éléments", "blocOpen_Monocle",
                        "blocOpen_Précision — une fois pour toutes",
                        "blocOpen_Capsule"));
        SharedPreferences.Editor cleanup = null;
        for (String key : prefs.getAll().keySet()) {
            boolean orphan = key.startsWith("cardOpen_")
                    || (key.startsWith("blocOpen_")
                            && !keepBlocState.contains(key))
                    || "stickCamera".equals(key)
                    || "dateColor".equals(key)
                    || "accentDate".equals(key)
                    || "menuShow3".equals(key)
                    || "menuOrder3".equals(key)
                    || "itemSpacing".equals(key)
                    || "geoCx".equals(key);
            if (orphan) {
                if (cleanup == null) cleanup = prefs.edit();
                cleanup.remove(key);
            }
        }
        if (cleanup != null) cleanup.apply();
        currentSection = Prefs.stringValue(prefs, "uiSection", null);
        if ("Brief".equals(currentSection)) currentSection = "Board"; // renommage 1.8.7
        if ("Island".equals(currentSection)) currentSection = "Monocle";
        if ("Diagnostic".equals(currentSection)) currentSection = "Autorisations";
        // Favorites/Calendriers vivent dans le Board (1.9.2).
        if ("Favorites".equals(currentSection)
                || "Calendriers".equals(currentSection)) currentSection = "Board";
        buildUi();
        int restoreY = Prefs.intValue(prefs, "uiZoomScrollY", 0);
        if (restoreY > 0 && mainScroll != null) {
            prefs.edit().remove("uiZoomScrollY").apply();
            final ScrollView scroll = mainScroll;
            scroll.getViewTreeObserver().addOnPreDrawListener(
                    new android.view.ViewTreeObserver.OnPreDrawListener() {
                        @Override public boolean onPreDraw() {
                            scroll.getViewTreeObserver()
                                    .removeOnPreDrawListener(this);
                            scroll.scrollTo(0, restoreY);
                            return true;
                        }
                    });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        updatePreview();
        // Retour des réglages système: refléter l'état réel des
        // autorisations sans que l'utilisateur ait à quitter la page.
        if ("Autorisations".equals(currentSection)) {
            rebuildUiPreservingScroll();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0
                && grantResults[0]
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (requestCode == 42) {
            Toast.makeText(this, granted
                    ? L.t("Calendrier autorisé") : L.t("Calendrier non autorisé"),
                    Toast.LENGTH_SHORT).show();
            rebuildUiPreservingScroll();
        } else if (requestCode == 7) {
            updateStatus();
            if ("Autorisations".equals(currentSection)) {
                rebuildUiPreservingScroll();
            }
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String text, float size, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(L.t(text));
        tv.setTextSize(size);
        tv.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        if (bold) tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(10), 0, dp(4));
        return tv;
    }

    private boolean lightTheme() {
        int theme = Prefs.intValue(prefs, "appTheme", 0); // 0 system, 1 light, 2 dark
        if (theme == 1) return true;
        if (theme == 2) return false;
        int night = getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night != android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Flat theme icon, sober size: small sun (light), small crescent
     *  moon (dark), vertical half-dark / half-light circle with an
     *  accent outline (system, variant C), all in the accent. */
    private android.graphics.drawable.Drawable themeIconDrawable(int theme) {
        return new android.graphics.drawable.Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) {
                android.graphics.Rect b = getBounds();
                float cx = b.exactCenterX(), cy = b.exactCenterY();
                float u = Math.min(b.width(), b.height()) / 48f;
                android.graphics.Paint paint = new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
                paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                int accent = accent();
                if (theme == 1) { // light: small flat sun
                    paint.setColor(accent);
                    paint.setStyle(android.graphics.Paint.Style.STROKE);
                    paint.setStrokeWidth(2.6f * u);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        canvas.drawLine(cx + (float) Math.cos(a) * 8.5f * u,
                                cy + (float) Math.sin(a) * 8.5f * u,
                                cx + (float) Math.cos(a) * 12.5f * u,
                                cy + (float) Math.sin(a) * 12.5f * u, paint);
                    }
                    paint.setStyle(android.graphics.Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, 6f * u, paint);
                } else if (theme == 2) { // dark: small flat crescent moon
                    paint.setColor(accent);
                    paint.setStyle(android.graphics.Paint.Style.FILL);
                    android.graphics.Path moon = new android.graphics.Path();
                    moon.addCircle(cx - 1f * u, cy, 10.5f * u,
                            android.graphics.Path.Direction.CW);
                    android.graphics.Path bite = new android.graphics.Path();
                    bite.addCircle(cx + 4.5f * u, cy - 3.5f * u, 8.5f * u,
                            android.graphics.Path.Direction.CW);
                    moon.op(bite, android.graphics.Path.Op.DIFFERENCE);
                    canvas.drawPath(moon, paint);
                } else { // system: vertical half dark / half light (variant C),
                    // accent outline that follows the chosen accent live.
                    float r = 12f * u;
                    int light = Color.rgb(243, 246, 250);
                    int dark = Color.rgb(18, 24, 32);
                    android.graphics.RectF oval = new android.graphics.RectF(
                            cx - r, cy - r, cx + r, cy + r);
                    paint.setStyle(android.graphics.Paint.Style.FILL);
                    paint.setColor(light);
                    canvas.drawCircle(cx, cy, r, paint);
                    paint.setColor(dark);
                    canvas.drawArc(oval, 90, 180, true, paint);
                    paint.setStyle(android.graphics.Paint.Style.STROKE);
                    paint.setStrokeWidth(2.2f * u);
                    paint.setColor(accent);
                    canvas.drawCircle(cx, cy, r, paint);
                }
            }
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
            @Override public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        };
    }

    /** Theme disc (clair / sombre / système), shared by the homepage
     *  header and Apparence › Interface (P5). */
    private Button makeThemeButton() {
        Button themeButton = new Button(this);
        int theme = Prefs.intValue(prefs, "appTheme", 0);
        themeButton.setText("");
        themeButton.setAllCaps(false);
        themeButton.setContentDescription(L.t("Thème clair, sombre ou système"));
        // Flat accent sun/moon/system half-circle in the app's icon language,
        // drawn — no glyph, no tone-on-tone — on a dark disc in both themes.
        themeButton.setForeground(themeIconDrawable(theme));
        GradientDrawable themeBg = new GradientDrawable();
        themeBg.setColor(Color.rgb(13, 20, 28));
        themeBg.setCornerRadius(dp(24));
        themeBg.setStroke(dp(1), accent());
        themeButton.setBackground(themeBg);
        themeButton.setElevation(dp(3));
        themeButton.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        themeButton.setOnClickListener(v -> {
            int next = (Prefs.intValue(prefs, "appTheme", 0) + 1) % 3;
            prefs.edit().putInt("appTheme", next).apply();
            Toast.makeText(this, next == 1 ? L.t("Thème clair") : next == 2 ? L.t("Thème sombre")
                    : L.t("Thème système"), Toast.LENGTH_SHORT).show();
            recreate();
        });
        return themeButton;
    }

    private void buildUi() {
        stickyBlocs.clear(); stickySignature = ""; previewShrunk = false;
        ScrollView scroll = new ScrollView(this);
        mainScroll = scroll;
        scroll.setBackgroundColor(lightTheme() ? Color.rgb(240, 243, 247) : Color.rgb(9, 12, 17));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(28), dp(18), dp(36));
        scroll.addView(root);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.view.View titleSpacer = new android.view.View(this);
        titleSpacer.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(1)));
        titleRow.addView(titleSpacer);
        MonOrbTitleView title = new MonOrbTitleView(this);
        title.setColors(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE,
                accent());
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(title);
        // theme button moved to Apparence settings (1.0.9)
        titleRowView = titleRow;
        root.addView(titleRow);
        preview = new RingView(this);
        preview.preview = true;
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setColor(lightTheme() ? Color.WHITE : Color.BLACK);
        previewBg.setCornerRadius(dp(24));
        previewBg.setStroke(dp(1), lightTheme() ? Color.rgb(205, 214, 224) : Color.rgb(42, 52, 64));
        preview.setBackground(previewBg);
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(190));
        previewParams.topMargin = dp(16);
        previewParams.bottomMargin = dp(6);
        root.addView(preview, previewParams);

        statusText = label("", 14, false);
        statusText.setTextColor(lightTheme() ? Accent.darkened(accent())
                : Accent.lightened(accent()));
        root.addView(statusText);

        enableSwitch = new Switch(this);
        enableSwitch.setText(L.t("MonOrb activé"));
        enableSwitch.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        enableSwitch.setTextSize(18);
        enableSwitch.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        styleSwitch(enableSwitch);
        enableSwitch.setPadding(0, dp(10), 0, dp(6));
        enableSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!updatingSwitch) toggleOverlay();
        });
        root.addView(enableSwitch);

        LinearLayout islandCard = newCard(root, "Monocle");
        // Réorganisation B par parcours (1.8.6, choix Vincent) :
        // 1 ce qui s'affiche, 2 à quoi ça ressemble, 3 comment ça
        // bouge, 4 calibrage. Mêmes prefs, mêmes valeurs, sliders
        // inchangés en nature ; seuls l'ordre et les libellés changent.
        LinearLayout afficheBloc = newBloc(islandCard, "1 · Éléments du Monocle", "island");
        TextView elementsHint = label(
                L.t("La liste reproduit le Monocle de haut en bas : au-dessus de la caméra = côté gauche, en dessous = côté droit. Glisse ⠿ vers le haut ou le bas pour réordonner ou changer de côté, 👁 pour afficher/masquer."),
                13, false);
        elementsHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        afficheBloc.addView(elementsHint);
        addElementRows(afficheBloc);

        LinearLayout aspectBloc = newBloc(islandCard, "2 · Forme du Monocle", "island");
        aspectBloc.addView(label(L.t("Forme"), 16, true));
        addSwitch(aspectBloc, L.t("Fond du Monocle"), "showIsland", true);
        addSwitch(aspectBloc, L.t("Taille de guêpe"), "waistOn", true);
        addSwitch(aspectBloc, L.t("Garder le Monocle symétrique"), "symmetricMonocle", false);
        addSwitch(aspectBloc, L.t("Cadre de date"), "dateFrame", true);
        addSwitch(aspectBloc, L.t("Contour des items (fond désactivé)"), "itemOutline", false);
        addSlider(aspectBloc, L.t("Opacité du fond"), "islandAlpha", 0, 1000, 650, " %");
        addSlider(aspectBloc, L.t("Arrondi du fond"), "islandCorner", 0, 1000, 760, " %");
        LinearLayout aspectGrid = miniRow(aspectBloc);
        addMiniSlider(aspectGrid, L.t("Espacement"), "itemSpacingPct", 0, 1000, 400, " %");
        addMiniSlider(aspectGrid, L.t("Marge extérieure"), "edgeMargin", 0, 160, 85, " dp");
        TextView spacingHint = label(
                L.t("Espacement : 0 % = éléments très serrés, place minimale ; 100 % = beaucoup d’espace, Monocle aéré sur toute la largeur. Symétrie activée : le côté le plus vide répartit ses espacements pour suivre l’autre côté."),
                13, false);
        spacingHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        spacingHint.setPadding(dp(4), dp(6), dp(4), 0);
        aspectBloc.addView(spacingHint);
        aspectBloc.addView(label(L.t("Anneau et arcs"), 16, true));
        addSlider(aspectBloc, L.t("Épaisseur anneau et arcs"), "thickness", 18, 65, 32, " dp");
        addSlider(aspectBloc, L.t("Relief anneau et arcs"), "ringReliefPct", 0, 1000, 400, " %");
        // Sens de vidage (1.2.8) : défaut anti-horaire = anneau
        // historique, aucun changement sans choix de Vincent.
        addChoiceRow(aspectBloc, L.t("Sens de vidage de l’anneau"),
                "ringDrainDirection", 1,
                new String[]{L.t("Horaire"), L.t("Anti-horaire"),
                        L.t("Distribué")});
        // Arcs continus (1.2.13, option A) : défaut segmenté,
        // aucun changement sans choix de Vincent.
        addChoiceRow(aspectBloc, L.t("Affichage des arcs"),
                "arcStyle", 0,
                new String[]{L.t("Segmenté"), L.t("Continu")});
        // Couleurs du Monocle déplacées dans Apparence (1.9.2) :
        // un seul lieu pour toutes les couleurs.

        LinearLayout bougeBloc = newBloc(islandCard, "3 · Comportement", "island");
        addChoiceRow(bougeBloc, L.t("Fluidité des animations"), "animFps", 2,
                new String[]{"30 fps", "45 fps", "60 fps"});
        // Fréquence des ondes (1.8.11, renommée/remontée en 1.9.1) :
        // période totale du cycle points + onde + repos, 2,5 à 60 s,
        // défaut 5,2 s. Elle précède la vitesse de l'onde : on règle
        // d'abord le rythme général, puis le détail de chaque effet.
        addSlider(bougeBloc, L.t("Fréquence des ondes"), "pulsePeriodSec",
                25, 600, 52, " s",
                L.t("Une fréquence plus rapide consommera davantage de batterie."));
        addSwitch(bougeBloc, L.t("Onde de propagation du Monocle"), "monocleAnim", true);
        addSlider(bougeBloc, L.t("Vitesse de l’onde"), "monocleAnimMs", 4000, 30000, 12000, " ms");
        addSwitch(bougeBloc, L.t("Pulsations de l’anneau en charge"), "ringAnim", true);
        addSlider(bougeBloc, L.t("Vitesse des pulsations"), "ringAnimMs", 8000, 60000, 24000, " ms");

        LinearLayout calibBloc = newBloc(islandCard, "4 · Calibrage", "comp");
        TextView hint = label(
                L.t("L’anneau se centre automatiquement sur l’encoche caméra. Ajuste ici si ton modèle décale légèrement l’objectif."),
                13, false);
        hint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        calibBloc.addView(hint);
        LinearLayout calibGrid1 = miniRow(calibBloc);
        addMiniSlider(calibGrid1, L.t("Décalage horizontal"), "offsetX", -400, 400, 0, " dp");
        addMiniSlider(calibGrid1, L.t("Décalage vertical"), "offsetY", -250, 450, 0, " dp");
        // Bêta 1.5.6: Vincent still had headroom at -4,0, floor -7,0.
        // Full width (1.9.1): a lone half-width case broke the grid.
        addSlider(calibBloc, L.t("Marge caméra"), "radiusExtra", -70, 240, 25, " dp");

        LinearLayout briefCard = newCard(root, "Board");
        Switch briefSwitch = addSwitch(briefCard, L.t("Board activé"), "briefEnabled", true);
        briefSwitch.setTextSize(18);
        briefSwitch.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        briefSwitch.setPadding(0, dp(4), 0, dp(2));
        TextView briefEnabledHint = label(
                L.t("Désactivé : toucher le Monocle n’ouvre plus le Board, l’information reste dans le Monocle. Le glisser luminosité et les touchers des éléments continuent de fonctionner."), 12, false);
        briefEnabledHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                : Color.rgb(170, 180, 190));
        briefEnabledHint.setPadding(0, 0, 0, dp(6));
        briefCard.addView(briefEnabledHint);
        LinearLayout tuilesBloc = newBloc(briefCard, "Éléments du Board", "fav");
        addBriefStyleRow(tuilesBloc);
        TextView menuHint = label(orbitalStyle()
                ? L.t("Neuf emplacements fixes : 1 orbe, 2 satellites en haut, 4 en bas, 2 infos sur les filins. Chaque emplacement peut rester vide. Glisse ⠿ pour échanger les emplacements, 👁 pour afficher/masquer en place.")
                : L.t("Glisse ⠿ pour déplacer un élément d’une ligne à l’autre ou l’ordonner dans sa ligne : grandes cartes (3 maximum), tuiles fines (2 maximum), pastilles (5 maximum). La largeur se partage à parts égales sur chaque ligne. 👁 pour afficher/masquer."), 13, false);
        menuHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        tuilesBloc.addView(menuHint);
        briefPlacesCounter = label("", 14, true);
        briefPlacesCounter.setPadding(dp(2), dp(10), 0, dp(2));
        tuilesBloc.addView(briefPlacesCounter);
        addMenuRows(tuilesBloc);
        updateBriefPlacesCounter();

        LinearLayout formeBloc = newBloc(briefCard, "Forme du Board", "brief");
        addSlider(formeBloc, L.t("Largeur du Board"), "panelWidthPct", 400, 910, 910, " %");
        addSlider(formeBloc, L.t("Hauteur du Board"), "briefPositionPct", 0, 1000, 1000, " %",
                L.t("100 % = près du Monocle, 0 % = en bas de l’écran."));
        LinearLayout formeGrid1 = miniRow(formeBloc);
        // briefAlpha stocke l'opacité (100 = panneau plein) ; libellé
        // corrigé en 1.7.23, valeur inchangée pour Vincent.
        addMiniSlider(formeGrid1, L.t("Opacité du Board"), "briefAlpha", 0, 1000, 950, " %");
        addMiniSlider(formeGrid1, L.t("Arrondi du Board"), "briefCorner", 0, 1000, 760, " %");
        LinearLayout formeGrid2 = miniRow(formeBloc);
        addMiniSlider(formeGrid2, L.t("Espacement des tuiles"), "briefSpacing", 0, 200, 30, " dp");
        addMiniSlider(formeGrid2, L.t("Marge du Board"), "briefMargin", 0, 300, 140, " dp");

        LinearLayout briefBehaviorBloc = newBloc(briefCard, "Comportement", "comp");
        addSwitch(briefBehaviorBloc, L.t("Fermer le Board au toucher extérieur"), "closeOutside", true);
        addSwitch(briefBehaviorBloc, L.t("Curseur de luminosité dans le Board"), "briefBrightnessSlider", true);
        TextView animLabel = label(L.t("Animations du Board"), 15, true);
        animLabel.setPadding(dp(4), dp(10), 0, 0);
        briefBehaviorBloc.addView(animLabel);
        LinearLayout animGrid = miniRow(briefBehaviorBloc);
        addMiniSlider(animGrid, L.t("Vitesse des animations"), "animSpeed", 250, 2500, 1000, " %");
        addMiniSlider(animGrid, L.t("Rebond des animations"), "animBounce", 0, 1000, 350, " %");

        LinearLayout avatarBloc = newBloc(briefCard, "Orbe", "avatar");
        addSwitch(avatarBloc, L.t("Afficher l’orbe au-dessus du Board"), "avatarShow", true);
        addSwitch(avatarBloc, L.t("Animer l’orbe (points et lévitation)"), "avatarAnim", true);
        addChoiceRow(avatarBloc, L.t("Position de l’orbe (Heritage)"), "avatarPos", 2,
                new String[]{L.t("Gauche"), L.t("Centre"), L.t("Droite")});
        addSlider(avatarBloc, L.t("Taille de l’orbe"), "avatarSize", 600, 1400, 1000, " %");
        addChoiceList(avatarBloc, L.t("Au clic sur l’orbe"), "avatarClick", 0,
                new String[]{L.t("Appli d’assistant"), L.t("Appli au choix"),
                        L.t("Animation"), L.t("Rien")},
                new String[]{L.t("Invoque l’assistant par défaut du téléphone"),
                        L.t("Lance l’application que tu choisis"),
                        L.t("L’orbe pulse et son iris s’illumine"),
                        L.t("Le clic ne fait rien")},
                this::rebuildUiPreservingScroll);
        if (Prefs.intValue(prefs, "avatarClick", 0) == 1) {
            Button chosenApp = smallButton(L.t("Appli choisie : ") + avatarAppLabel() + "  ›");
            chosenApp.setTextSize(15);
            LinearLayout.LayoutParams chosenParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
            chosenParams.setMargins(dp(4), dp(6), dp(4), dp(2));
            chosenApp.setLayoutParams(chosenParams);
            chosenApp.setOnClickListener(v -> showAvatarAppChooser());
            avatarBloc.addView(chosenApp);
        }

        // Favorites et Calendriers en sous-blocs du Board (1.9.2) :
        // ils ne servent qu'au Board. La Météo, accessible des deux
        // côtés, garde sa tuile homepage. Le contenu est rempli plus
        // bas, l'ordre dans la page est fixé ici.
        LinearLayout favoritesBloc = newBloc(briefCard, "Favorites", "fav");
        LinearLayout calendarsBloc = newBloc(briefCard, "Calendriers", "cal");

        LinearLayout apparenceCard = newCard(root, "Apparence");
        buildApparence(apparenceCard);

        LinearLayout calendarsCard = calendarsBloc;
        TextView calendarsHint = label(L.t("Choisis les calendriers pris en compte pour le prochain rendez-vous du Board."), 13, false);
        calendarsHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        calendarsCard.addView(calendarsHint);
        if (checkSelfPermission("android.permission.READ_CALENDAR")
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            java.util.Set<String> calendarsOff = new java.util.HashSet<>(
                    Prefs.stringSetValue(prefs, "calendarsOff", java.util.Collections.emptySet()));
            try (android.database.Cursor cursor = getContentResolver().query(
                    android.provider.CalendarContract.Calendars.CONTENT_URI,
                    new String[]{android.provider.CalendarContract.Calendars._ID,
                            android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                            android.provider.CalendarContract.Calendars.ACCOUNT_NAME},
                    null, null,
                    android.provider.CalendarContract.Calendars.CALENDAR_DISPLAY_NAME + " ASC")) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        String id = String.valueOf(cursor.getLong(0));
                        String name = cursor.getString(1);
                        String account = cursor.getString(2);
                        Switch sw = new Switch(this);
                        sw.setText((name == null ? L.t("Calendrier") : name)
                                + (account == null || account.equals(name) ? "" : "  ·  " + account));
                        sw.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
                        sw.setTextSize(15);
                        sw.setChecked(!calendarsOff.contains(id));
                        sw.setPadding(0, dp(7), 0, dp(7));
                        styleSwitch(sw);
                        sw.setOnCheckedChangeListener((button, checked) -> {
                            java.util.Set<String> off = new java.util.HashSet<>(
                                    Prefs.stringSetValue(prefs, "calendarsOff",
                                            java.util.Collections.emptySet()));
                            if (checked) off.remove(id); else off.add(id);
                            prefs.edit().putStringSet("calendarsOff", off).apply();
                        });
                        calendarsCard.addView(sw);
                    }
                }
            } catch (Exception ignored) {}
        } else {
            calendarsCard.addView(label(L.t("Autorise d’abord la lecture du calendrier dans Autorisations."), 13, false));
        }

        LinearLayout favoritesCard = favoritesBloc;
        TextView favoritesHint = label(L.t("Choisis jusqu’à 5 applis pour la tuile Favorites du Board. L’ordre de sélection est l’ordre d’affichage."), 13, false);
        favoritesHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        favoritesCard.addView(favoritesHint);
        EditText favoritesSearch = new EditText(this);
        favoritesSearch.setHint(L.t("Filtrer les applications…"));
        favoritesSearch.setTextSize(15);
        favoritesSearch.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        favoritesSearch.setHintTextColor(lightTheme() ? Color.rgb(110, 122, 136) : Color.rgb(140, 150, 163));
        GradientDrawable favoritesSearchBg = new GradientDrawable();
        favoritesSearchBg.setColor(lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
        favoritesSearchBg.setCornerRadius(dp(14));
        favoritesSearch.setBackground(favoritesSearchBg);
        favoritesSearch.setPadding(dp(14), dp(10), dp(14), dp(10));
        favoritesCard.addView(favoritesSearch);
        LinearLayout favoritesList = new LinearLayout(this);
        favoritesList.setOrientation(LinearLayout.VERTICAL);
        favoritesCard.addView(favoritesList);
        Runnable[] buildFavorites = new Runnable[1];
        buildFavorites[0] = () -> {
            favoritesList.removeAllViews();
            java.util.List<String> selected = new java.util.ArrayList<>();
            String csv = Prefs.stringValue(prefs, "favoriteApps", "");
            if (!csv.isEmpty()) selected.addAll(java.util.Arrays.asList(csv.split(",")));
            // En-tête : sélection dans l'ordre, déplaçable à la poignée.
            if (!selected.isEmpty()) {
                TextView header = label(L.t("Ta sélection (") + selected.size() + L.t("/5) — glisse ⠿ pour ordonner"), 13, true);
                favoritesList.addView(header);
                for (String pkg : selected) {
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    GradientDrawable rowBg = new GradientDrawable();
                    rowBg.setColor(lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
                    rowBg.setCornerRadius(dp(12));
                    rowBg.setStroke(dp(1), accent());
                    row.setBackground(rowBg);
                    row.setPadding(dp(10), dp(4), dp(10), dp(4));
                    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
                    rowParams.setMargins(0, dp(3), 0, dp(3));
                    row.setLayoutParams(rowParams);
                    TextView handle = label("⠿", 20, false);
                    handle.setPadding(dp(4), 0, dp(10), 0);
                    handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                        private float downY;
                        @Override public boolean onTouch(android.view.View v, android.view.MotionEvent event) {
                            switch (event.getAction()) {
                                case android.view.MotionEvent.ACTION_DOWN:
                                    downY = event.getRawY();
                                    android.view.ViewParent parent = v.getParent();
                                    while (parent != null) {
                                        parent.requestDisallowInterceptTouchEvent(true);
                                        parent = parent.getParent();
                                    }
                                    return true;
                                case android.view.MotionEvent.ACTION_MOVE:
                                    row.setTranslationY(event.getRawY() - downY);
                                    return true;
                                case android.view.MotionEvent.ACTION_UP:
                                case android.view.MotionEvent.ACTION_CANCEL:
                                    int steps = Math.round((event.getRawY() - downY) / dp(58));
                                    row.setTranslationY(0);
                                    if (steps != 0) {
                                        java.util.List<String> current = new java.util.ArrayList<>();
                                        String currentCsv = Prefs.stringValue(prefs, "favoriteApps", "");
                                        if (!currentCsv.isEmpty()) current.addAll(java.util.Arrays.asList(currentCsv.split(",")));
                                        int index = current.indexOf(pkg);
                                        int target = Math.max(0, Math.min(current.size() - 1, index + steps));
                                        current.remove(index);
                                        current.add(target, pkg);
                                        prefs.edit().putString("favoriteApps", String.join(",", current)).apply();
                                    }
                                    favoritesList.post(() -> buildFavorites[0].run());
                                    return true;
                                default:
                                    return false;
                            }
                        }
                    });
                    row.addView(handle);
                    String appName = pkg;
                    try {
                        appName = String.valueOf(getPackageManager().getApplicationLabel(
                                getPackageManager().getApplicationInfo(pkg, 0)));
                    } catch (Exception ignored) {}
                    TextView name = label(appName, 15, true);
                    name.setLayoutParams(new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(name);
                    Button remove = smallButton("✕");
                    remove.setOnClickListener(v -> {
                        java.util.List<String> current = new java.util.ArrayList<>();
                        String currentCsv = Prefs.stringValue(prefs, "favoriteApps", "");
                        if (!currentCsv.isEmpty()) current.addAll(java.util.Arrays.asList(currentCsv.split(",")));
                        current.remove(pkg);
                        prefs.edit().putString("favoriteApps", String.join(",", current)).apply();
                        favoritesList.post(() -> buildFavorites[0].run());
                    });
                    row.addView(remove);
                    favoritesList.addView(row);
                }
            }
            boolean full = selected.size() >= 5;
            TextView listHeader = label(full
                    ? L.t("Sélection complète — retire une appli pour en changer")
                    : L.t("Toutes les applications"), 13, true);
            favoritesList.addView(listHeader);
            String query = favoritesSearch.getText().toString().trim().toLowerCase(L.locale());
            Intent mainIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.List<android.content.pm.ResolveInfo> apps =
                    getPackageManager().queryIntentActivities(mainIntent, 0);
            apps.sort((a, b) -> String.valueOf(a.loadLabel(getPackageManager()))
                    .compareToIgnoreCase(String.valueOf(b.loadLabel(getPackageManager()))));
            int shown = 0;
            for (android.content.pm.ResolveInfo info : apps) {
                String pkg = info.activityInfo.packageName;
                if (selected.contains(pkg)) continue;
                String name = String.valueOf(info.loadLabel(getPackageManager()));
                if (!query.isEmpty() && !name.toLowerCase(L.locale()).contains(query)) continue;
                Switch sw = new Switch(this);
                sw.setText(name);
                sw.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
                sw.setTextSize(15);
                sw.setChecked(false);
                sw.setEnabled(!full);
                sw.setAlpha(full ? 0.4f : 1f);
                sw.setPadding(0, dp(5), 0, dp(5));
                styleSwitch(sw);
                sw.setOnCheckedChangeListener((button, checked) -> {
                    if (!checked) return;
                    java.util.List<String> current = new java.util.ArrayList<>();
                    String currentCsv = Prefs.stringValue(prefs, "favoriteApps", "");
                    if (!currentCsv.isEmpty()) current.addAll(java.util.Arrays.asList(currentCsv.split(",")));
                    if (current.size() < 5 && !current.contains(pkg)) {
                        current.add(pkg);
                        prefs.edit().putString("favoriteApps", String.join(",", current)).apply();
                    }
                    favoritesList.post(() -> buildFavorites[0].run());
                });
                favoritesList.addView(sw);
                if (++shown >= 80) break;
            }
        };
        buildFavorites[0].run();
        favoritesSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { buildFavorites[0].run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        LinearLayout weatherCard = newCard(root, "Météo");
        // Cinq villes enregistrées (1.0.1, croquis Vincent) :
        // ville active marquée + température, croix discrète pour
        // supprimer, emplacement libre pour ajouter. La ville
        // active est synchronisée partout (WeatherCities).
        WeatherCities.ensureMigrated(prefs);
        TextView cityHint = label(L.t("Jusqu’à 5 villes, sans localisation (Open-Meteo). Touche une ville pour l’activer, glisse ⠿ pour réordonner, × pour la retirer."),
                13, false);
        cityHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                : Color.rgb(170, 180, 190));
        weatherCard.addView(cityHint);
        // Recherche unique en haut (1.0.2) : un champ par slot
        // alourdirait la page, celui-ci reste léger et propre.
        LinearLayout citySearchBox = new LinearLayout(this);
        citySearchBox.setOrientation(LinearLayout.VERTICAL);
        weatherCard.addView(citySearchBox);
        LinearLayout cityList = new LinearLayout(this);
        cityList.setOrientation(LinearLayout.VERTICAL);
        weatherCard.addView(cityList);
        Runnable[] buildCities = new Runnable[1];
        buildCities[0] = () -> {
            cityList.removeAllViews();
            int active = WeatherCities.active(prefs);
            for (int i = 0; i < WeatherCities.MAX; i++) {
                final int slot = i;
                String name = WeatherCities.name(prefs, i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                GradientDrawable rowBg = new GradientDrawable();
                boolean isActive = !name.isEmpty() && i == active;
                rowBg.setColor(isActive
                        ? Accent.tintBg(accent(), lightTheme())
                        : lightTheme() ? Color.rgb(243, 246, 250)
                        : Color.rgb(28, 36, 46));
                rowBg.setCornerRadius(dp(16));
                if (isActive) rowBg.setStroke(dp(2), accent());
                row.setBackground(rowBg);
                row.setPadding(dp(14), dp(6), dp(8), dp(6));
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
                rowParams.setMargins(0, dp(4), 0, dp(4));
                row.setLayoutParams(rowParams);
                TextView nameView = label(name.isEmpty()
                        ? L.t("— emplacement libre —") : name, 16, isActive);
                nameView.setPadding(0, 0, 0, 0);
                nameView.setTextColor(name.isEmpty()
                        ? (lightTheme() ? Color.rgb(120, 132, 146)
                        : Color.rgb(120, 130, 140))
                        : (lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE));
                nameView.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                if (!name.isEmpty()) {
                    TextView handle = label("⠿", 20, false);
                    handle.setPadding(dp(2), 0, dp(10), 0);
                    handle.setContentDescription(L.t("Réordonner ") + name);
                    handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                        private float downY;
                        @Override public boolean onTouch(android.view.View v,
                                android.view.MotionEvent event) {
                            switch (event.getActionMasked()) {
                                case android.view.MotionEvent.ACTION_DOWN:
                                    downY = event.getRawY();
                                    android.view.ViewParent parent = v.getParent();
                                    while (parent != null) {
                                        parent.requestDisallowInterceptTouchEvent(true);
                                        parent = parent.getParent();
                                    }
                                    row.setElevation(dp(6));
                                    return true;
                                case android.view.MotionEvent.ACTION_MOVE:
                                    row.setTranslationY(event.getRawY() - downY);
                                    return true;
                                case android.view.MotionEvent.ACTION_UP: {
                                    int steps = Math.round(
                                            (event.getRawY() - downY) / dp(62));
                                    row.setTranslationY(0);
                                    row.setElevation(0);
                                    if (steps != 0) {
                                        WeatherCities.move(prefs, slot,
                                                slot + steps);
                                        updatePreview();
                                    }
                                    cityList.post(() -> buildCities[0].run());
                                    return true;
                                }
                                case android.view.MotionEvent.ACTION_CANCEL:
                                    // Annulation propre : aucun effet.
                                    row.setTranslationY(0);
                                    row.setElevation(0);
                                    return true;
                                default:
                                    return false;
                            }
                        }
                    });
                    row.addView(handle);
                }
                row.addView(nameView);
                if (isActive) {
                    TextView temp = label(Prefs.stringValue(prefs, "weatherTemp", "--°"),
                            16, true);
                    temp.setPadding(0, 0, dp(6), 0);
                    temp.setTextColor(accentText());
                    row.addView(temp);
                }
                if (!name.isEmpty()) {
                    Button remove = smallButton("×");
                    remove.setTextSize(18);
                    remove.setContentDescription(L.t("Retirer ") + name);
                    remove.setOnClickListener(v -> {
                        WeatherCities.remove(prefs, slot);
                        buildCities[0].run();
                        updatePreview();
                    });
                    row.addView(remove);
                    row.setOnClickListener(v -> {
                        WeatherCities.activate(prefs, slot);
                        buildCities[0].run();
                        updatePreview();
                    });
                }
                cityList.addView(row);
            }
        };
        buildCities[0].run();
        LinearLayout cityRow = new LinearLayout(this);
        cityRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText cityInput = new EditText(this);
        cityInput.setHint(L.t("🔍  Rechercher une ville"));
        cityInput.setSingleLine(true);
        cityInput.setTextSize(16);
        cityInput.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable fieldBg = new GradientDrawable();
        fieldBg.setColor(lightTheme() ? Color.rgb(243, 246, 250) : Color.rgb(20, 27, 36));
        fieldBg.setCornerRadius(dp(16));
        fieldBg.setStroke(dp(1), Accent.blend(accent(), lightTheme() ? Color.WHITE : Color.rgb(19, 25, 33), 0.45f));
        cityInput.setBackground(fieldBg);
        cityInput.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        cityInput.setHintTextColor(lightTheme() ? Color.rgb(90, 100, 112) : Color.rgb(120, 130, 140));
        LinearLayout.LayoutParams cityInputParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
        cityInputParams.setMargins(0, dp(8), dp(8), dp(4));
        cityInput.setLayoutParams(cityInputParams);
        cityRow.addView(cityInput);
        Button citySearch = smallButton(L.t("Chercher"));
        citySearch.setTextSize(15);
        LinearLayout.LayoutParams citySearchParams = new LinearLayout.LayoutParams(dp(104), dp(52));
        citySearchParams.setMargins(0, dp(8), 0, dp(4));
        citySearch.setLayoutParams(citySearchParams);
        cityRow.addView(citySearch);
        citySearchBox.addView(cityRow);
        LinearLayout cityResults = new LinearLayout(this);
        cityResults.setOrientation(LinearLayout.VERTICAL);
        citySearchBox.addView(cityResults);
        citySearch.setOnClickListener(v -> {
            String query = cityInput.getText().toString().trim();
            if (query.isEmpty()) return;
            cityResults.removeAllViews();
            cityResults.addView(label(L.t("Recherche…"), 14, false));
            new Thread(() -> {
                try {
                    String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                            + java.net.URLEncoder.encode(query, "UTF-8")
                            + "&count=5&language=" + (L.en() ? "en" : "fr")
                            + "&format=json";
                    java.net.HttpURLConnection conn =
                            (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    java.io.BufferedReader reader = new java.io.BufferedReader(
                            new java.io.InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    org.json.JSONArray results =
                            new org.json.JSONObject(sb.toString()).optJSONArray("results");
                    runOnUiThread(() -> {
                        cityResults.removeAllViews();
                        if (results == null || results.length() == 0) {
                            cityResults.addView(label(L.t("Aucune ville trouvée."), 14, false));
                            return;
                        }
                        for (int i = 0; i < results.length(); i++) {
                            org.json.JSONObject r = results.optJSONObject(i);
                            if (r == null) continue;
                            String name = r.optString("name");
                            String admin = r.optString("admin1");
                            String country = r.optString("country");
                            double lat = r.optDouble("latitude");
                            double lon = r.optDouble("longitude");
                            Button choice = smallButton(name
                                    + (admin.isEmpty() ? "" : ", " + admin)
                                    + (country.isEmpty() ? "" : " (" + country + ")"));
                            choice.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
                            choice.setOnClickListener(cv -> {
                                int slot = WeatherCities.add(prefs, name, lat, lon);
                                if (slot < 0) {
                                    Toast.makeText(this,
                                            L.t("5 villes déjà enregistrées : retire-en une d’abord."),
                                            Toast.LENGTH_LONG).show();
                                    return;
                                }
                                cityResults.removeAllViews();
                                buildCities[0].run();
                                updatePreview();
                                Toast.makeText(this, L.t("Météo : ") + name,
                                        Toast.LENGTH_SHORT).show();
                            });
                            cityResults.addView(choice);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        cityResults.removeAllViews();
                        cityResults.addView(label(L.t("Recherche impossible (réseau ?)."), 14, false));
                    });
                }
            }).start();
        });
        addChoiceList(weatherCard, L.t("Au clic sur la météo"), "weatherClickAction", 0,
                new String[]{L.t("Ouvrir l’appli météo"),
                        L.t("Faire défiler les villes enregistrées")},
                new String[]{L.t("Comportement actuel, dans le Board comme dans le Monocle"),
                        L.t("Chaque clic passe à la ville suivante, avec son nom affiché ; même comportement Board et Monocle")},
                null);
        // 2 h option removed in 1.4.2: a stored 120 falls back to 1 h.
        if (Prefs.intValue(prefs, "weatherIntervalMin", 60) == 120) {
            prefs.edit().putInt("weatherIntervalMin", 60).apply();
        }
        TextView intervalLabel = label(L.t("Rafraîchissement : ")
                + intervalText(Prefs.intValue(prefs, "weatherIntervalMin", 60)), 15, false);
        weatherCard.addView(intervalLabel);
        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        java.util.List<Button> intervalButtons = new java.util.ArrayList<>();
        Runnable styleIntervals = () -> {
            int current = Prefs.intValue(prefs, "weatherIntervalMin", 60);
            int[] values = {30, 60, 180, 360, 720};
            for (int i = 0; i < intervalButtons.size(); i++) {
                styleChoiceButton(intervalButtons.get(i), values[i] == current);
            }
        };
        for (int minutes : new int[]{30, 60, 180, 360, 720}) {
            Button b = choiceButton(intervalText(minutes));
            b.setOnClickListener(v -> {
                prefs.edit().putInt("weatherIntervalMin", minutes).apply();
                intervalLabel.setText(L.t("Rafraîchissement : ") + intervalText(minutes));
                styleIntervals.run();
            });
            intervalButtons.add(b);
            intervalRow.addView(b);
        }
        styleIntervals.run();
        weatherCard.addView(intervalRow);

        LinearLayout behaviorCard = newCard(root, "Comportement");
        addSwitch(behaviorCard, L.t("Conserver le Monocle en plein écran"), "keepFullscreen", true);
        addSwitch(behaviorCard, L.t("Glisser sur le Monocle : luminosité"), "brightnessSlider", false);
        Switch qsTileSwitch = addSwitch(behaviorCard,
                L.t("Tuile MonOrb dans les réglages rapides"), "qsTileEnabled", true);
        // Le switch générique ne fait qu'écrire la pref : on remplace
        // son listener pour aussi activer/désactiver le composant
        // tuile (désactivé = tuile retirée du panneau des réglages
        // rapides, à rajouter à la main si on la réactive).
        qsTileSwitch.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("qsTileEnabled", checked).apply();
            setQsTileComponentEnabled(checked);
            updatePreview();
        });
        setQsTileComponentEnabled(Prefs.boolValue(prefs, "qsTileEnabled", true));
        addChoiceList(behaviorCard, L.t("Action de la tuile"), "qsTileAction", 0,
                new String[]{L.t("Afficher/masquer le Monocle"),
                        L.t("Ouvrir/fermer le Board"),
                        L.t("Afficher les applis favorites")},
                new String[]{L.t("Comportement actuel : un tap affiche ou masque le Monocle"),
                        L.t("Un tap ouvre le Board, le suivant le referme"),
                        L.t("Un tap ouvre le Board avec les applis favorites")},
                this::refreshQsTile);
        TextView qsTileHint = label(
                L.t("Ajoute la tuile au panneau des réglages rapides via son bouton d’édition (crayon). Son libellé et son état suivent l’action choisie."),
                13, false);
        qsTileHint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                : Color.rgb(170, 180, 190));
        behaviorCard.addView(qsTileHint);

        addChoiceList(behaviorCard, "Langue", "language", 0,
                new String[]{"Système", "Français", "English"},
                new String[]{"Système : suit la langue du téléphone. Français ou English force la langue de MonOrb.",
                        "Interface en français.", "Interface in English."},
                () -> { L.init(this); refreshQsTile(); recreate(); });

        LinearLayout permCard = newCard(root, "Autorisations");
        // Un seul accordéon pour l'ensemble des autorisations
        // détaillées (Vincent, 21 déc.) : la page reste courte,
        // le détail se déploie d'un geste. Le guide réglages
        // restreints vit dedans, au-dessus de l'accessibilité
        // (Vincent, 21 déc. soir) ; sauvegarde et diagnostic
        // gardent leurs propres blocs en dessous.
        LinearLayout permBloc = newBloc(permCard,
                "Détail des autorisations", "perm");
        TextView permIntro = label(
                L.t("Chaque autorisation est indépendante : refuser l’une ne bloque que la fonction concernée, le reste de MonOrb continue de fonctionner. Android ne laisse pas une appli révoquer elle-même un accès : « Révoquer » ouvre les réglages système."),
                13, false);
        permIntro.setTextColor(lightTheme()
                ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        permBloc.addView(permIntro);
        // Guide réglages restreints (1.9.6): Android greys out
        // accessibility for sideloaded apps until the user allows
        // restricted settings for MonOrb specifically.
        LinearLayout restrictedBloc = newBloc(permBloc,
                "Réglages restreints (installation hors Play Store)",
                "restricted");
        TextView restrictedGuide = label(
                L.t("Si le service d’accessibilité MonOrb est grisé ou refusé, Android bloque les applis installées hors Play Store. Pour l’autoriser :\n1. Ouvre les infos de l’application MonOrb (bouton ci-dessous, ou Paramètres > Applis > MonOrb).\n2. Touche le menu ⋮ en haut à droite, puis « Autoriser les réglages restreints » et confirme (code ou empreinte demandés).\n3. Reviens ici et touche « Activer le service d’accessibilité MonOrb », puis active MonOrb dans la liste (Applis installées).\nSi le menu ⋮ n’apparaît pas, l’autorisation est déjà accordée ou ton Android la place ailleurs dans les infos de l’appli. MonOrb ne lit ni tes notifications ni le contenu de l’écran : le service ne sert qu’à afficher le Monocle et le Board."),
                13, false);
        restrictedGuide.setTextColor(lightTheme()
                ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        restrictedBloc.addView(restrictedGuide);
        Button appInfoButton = new Button(this);
        appInfoButton.setText(L.t("Ouvrir les infos de l’application MonOrb"));
        styleButton(appInfoButton, false);
        appInfoButton.setOnClickListener(v -> {
            try {
                startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {}
        });
        restrictedBloc.addView(appInfoButton);
        // Accessibilité (accès spécial, indispensable Monocle/Board)
        addPermissionRow(permBloc, L.t("Service d’accessibilité"),
                L.t("Affiche le Monocle et le Board par-dessus les autres applis. Ne lit ni notifications, ni contenu d’écran, ni saisies. Sans lui, MonOrb ne peut rien afficher."),
                RingAccessibilityService.active,
                () -> {
                    try {
                        startActivity(new Intent(
                                Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception ignored) {}
                });
        // Téléphone (runtime, arc réseau)
        boolean phoneGranted = checkSelfPermission(
                Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED;
        addPermissionRow(permBloc, L.t("Téléphone (signal mobile)"),
                L.t("Lit le niveau de signal mobile pour l’arc réseau. Sans lui, l’arc reste à zéro, tout le reste fonctionne."),
                phoneGranted,
                () -> {
                    if (checkSelfPermission(
                            Manifest.permission.READ_PHONE_STATE)
                            == PackageManager.PERMISSION_GRANTED) {
                        openAppDetails();
                    } else {
                        requestPermissions(new String[]{
                                Manifest.permission.READ_PHONE_STATE}, 7);
                    }
                });
        // Calendrier (runtime, rendez-vous)
        boolean calendarGranted = checkSelfPermission(
                Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
        addPermissionRow(permBloc, L.t("Calendrier (rendez-vous)"),
                L.t("Lit le prochain rendez-vous, en lecture seule, pour le Board. Sans lui, pas de rendez-vous affiché, tout le reste fonctionne. MonOrb ne modifie rien."),
                calendarGranted,
                () -> {
                    if (checkSelfPermission(
                            Manifest.permission.READ_CALENDAR)
                            == PackageManager.PERMISSION_GRANTED) {
                        openAppDetails();
                    } else {
                        requestPermissions(new String[]{
                                Manifest.permission.READ_CALENDAR}, 42);
                    }
                });
        // Ne pas déranger (accès spécial)
        android.app.NotificationManager nm =
                (android.app.NotificationManager)
                        getSystemService(NOTIFICATION_SERVICE);
        boolean dndGranted = nm != null
                && nm.isNotificationPolicyAccessGranted();
        addPermissionRow(permBloc, L.t("Ne pas déranger (mode muet)"),
                L.t("Permet à la tuile Son de passer en mode muet / Ne pas déranger depuis le Board. Sans lui, cette action ouvre les réglages système."),
                dndGranted,
                () -> {
                    try {
                        startActivity(new Intent(
                                Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                    } catch (Exception ignored) {}
                });
        // Luminosité (accès spécial écriture réglages)
        boolean brightnessGranted = Settings.System.canWrite(this);
        addPermissionRow(permBloc, L.t("Luminosité"),
                L.t("Permet de régler la luminosité en glissant sur le Monocle ou l’arc du Board. Sans lui, le glisser ne change rien."),
                brightnessGranted,
                () -> {
                    try {
                        startActivity(new Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {}
                });
        // Accès réseau (normal, informatif)
        boolean networkGranted = checkSelfPermission(
                Manifest.permission.INTERNET)
                == PackageManager.PERMISSION_GRANTED;
        addPermissionRow(permBloc, L.t("Accès réseau (météo, arcs)"),
                L.t("Autorisation normale Android, accordée à l’installation, sans demande à l’écran et non révocable séparément. Sert à la météo (ville choisie à la main, aucune localisation) et à l’état Wi-Fi/réseau."),
                networkGranted,
                this::openAppDetails, true);


        // Sauvegarde des réglages (1.9.6): JSON file through the
        // system picker; import asks before replacing anything.
        LinearLayout backupBloc = newBloc(permCard,
                "Sauvegarde des réglages", "backup");
        TextView backupHint = label(
                L.t("Exporte tes réglages MonOrb dans un fichier, ou restaure-les depuis un fichier exporté. Le fichier ne contient ni diagnostic, ni rendez-vous, ni météo, ni ville."),
                13, false);
        backupHint.setTextColor(lightTheme()
                ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        backupBloc.addView(backupHint);
        Button exportButton = new Button(this);
        exportButton.setText(L.t("Exporter les réglages…"));
        styleButton(exportButton, false);
        exportButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "monorb-reglages.json");
            try {
                startActivityForResult(intent, REQUEST_EXPORT_SETTINGS);
            } catch (Exception e) {
                Toast.makeText(this,
                        L.t("Aucune appli pour enregistrer le fichier"),
                        Toast.LENGTH_LONG).show();
            }
        });
        backupBloc.addView(exportButton);
        Button importButton = new Button(this);
        importButton.setText(L.t("Importer des réglages…"));
        styleButton(importButton, false);
        importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "application/json", "text/plain",
                    "application/octet-stream"});
            try {
                startActivityForResult(intent, REQUEST_IMPORT_SETTINGS);
            } catch (Exception e) {
                Toast.makeText(this,
                        L.t("Aucune appli pour ouvrir le fichier"),
                        Toast.LENGTH_LONG).show();
            }
        });
        backupBloc.addView(importButton);

        LinearLayout diagBloc = newBloc(permCard, "Diagnostic", "diag");
        TextView dumpLabel = label(L.t("Fenêtres et niveaux lus :\n")
                + Prefs.stringValue(prefs, "windowsDump", L.t("aucune donnée pour l’instant"))
                + L.t("\nRendez-vous : ") + Prefs.stringValue(prefs, "eventDiag", L.t("pas encore lu"))
                + L.t("\nFenêtres overlay : ")
                + Prefs.stringValue(prefs, "windowDiag", L.t("pas encore vérifiées")), 11, false);
        dumpLabel.setTextColor(lightTheme() ? Color.rgb(90, 100, 112) : Color.rgb(120, 130, 140));
        diagBloc.addView(dumpLabel);

        // Hub en cartes : chaque section devient une page, le hub reste l'accueil.
        sectionViews.clear();
        sectionViews.put("Monocle", (android.view.View) islandCard.getTag());
        sectionViews.put("Board", (android.view.View) briefCard.getTag());
        sectionViews.put("Apparence", (android.view.View) apparenceCard.getTag());
        sectionViews.put("Météo", (android.view.View) weatherCard.getTag());
        sectionViews.put("Comportement", (android.view.View) behaviorCard.getTag());
        sectionViews.put("Autorisations", (android.view.View) permCard.getTag());
        String[][] tiles = {
                {"island", "Monocle", L.t("éléments · forme · animations")},
                {"brief", "Board", L.t("éléments · orbe · favoris")},
                {"apparence", "Apparence", L.t("accent · couleurs")},
                {"meteo", "Météo", L.t("villes · fréquence")},
                {"comp", "Comportement", L.t("écran · luminosité · tuile")},
                {"perm", "Autorisations", L.t("accès · diagnostic")},
        };
        LinearLayout hub = new LinearLayout(this);
        hub.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + 2, tiles.length); j++) {
                String[] tile = tiles[j];
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(android.view.Gravity.CENTER);
                GradientDrawable tileBg = new GradientDrawable();
                tileBg.setColor(lightTheme() ? Color.WHITE : Color.rgb(28, 36, 46));
                tileBg.setCornerRadius(dp(22));
                tileBg.setStroke(dp(1), lightTheme() ? Color.rgb(210, 218, 226)
                        : Color.rgb(38, 48, 60));
                card.setBackground(tileBg);
                card.setPadding(dp(10), dp(12), dp(10), dp(10));
                card.addView(sectionIcon(tile[0]),
                        new LinearLayout.LayoutParams(dp(42), dp(42)));
                TextView tileName = label(tile[1], 16, true);
                tileName.setGravity(android.view.Gravity.CENTER);
                tileName.setPadding(0, dp(3), 0, 0);
                card.addView(tileName);
                TextView tileSub = label(tile[2], 12, false);
                tileSub.setGravity(android.view.Gravity.CENTER);
                tileSub.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                        : Color.rgb(150, 160, 170));
                tileSub.setPadding(0, 0, 0, 0);
                tileSub.setMaxLines(2);
                card.addView(tileSub);
                card.setOnClickListener(v -> showSection(tile[1]));
                // Variante B (1.0.1) : hauteur identique pour les
                // six cases, quelle que soit la langue.
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(
                        0, dp(118), 1f);
                tileParams.setMargins(dp(5), dp(5), dp(5), dp(5));
                row.addView(card, tileParams);
            }
            if (Math.min(i + 2, tiles.length) - i == 1) {
                android.view.View spacer = new android.view.View(this);
                LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                spacerParams.setMargins(dp(5), dp(5), dp(5), dp(5));
                row.addView(spacer, spacerParams);
            }
            hub.addView(row);
        }
        TextView versionText = label("1.3.5", 12, false);
        versionText.setGravity(android.view.Gravity.CENTER);
        versionText.setTextColor(lightTheme() ? Color.rgb(120, 132, 146)
                : Color.rgb(120, 130, 140));
        versionText.setPadding(0, dp(12), 0, dp(2));
        hub.addView(versionText);
        hubGrid = hub;
        LinearLayout.LayoutParams hubParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        hubParams.topMargin = dp(10);
        root.addView(hub, hubParams);
        showSection(currentSection);

        // Pinned header: title + live preview stay visible while the page
        // scrolls (Monocle preview on hub/Monocle, Board miniature on Board).
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(lightTheme() ? Color.rgb(240, 243, 247) : Color.rgb(9, 12, 17));
        pinnedArea = new LinearLayout(this);
        pinnedArea.setOrientation(LinearLayout.VERTICAL);
        pinnedArea.setPadding(dp(18), dp(38), dp(18), dp(2));
        root.removeView(titleRow);
        pinnedArea.addView(titleRow);
        root.removeView(enableSwitch);
        enableSwitch.setPadding(0, dp(8), 0, 0);
        pinnedArea.addView(enableSwitch);
        root.removeView(statusText);
        statusText.setPadding(0, dp(1), 0, dp(2));
        pinnedArea.addView(statusText);
        root.removeView(preview);
        LinearLayout.LayoutParams pinnedPreviewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(84));
        pinnedPreviewParams.topMargin = dp(6);
        pinnedPreviewParams.bottomMargin = dp(4);
        pinnedArea.addView(preview, pinnedPreviewParams);
        briefPreview = buildBriefPreview();
        briefPreview.setVisibility(android.view.View.GONE);
        pinnedArea.addView(briefPreview);
        // Fixed section navigation: back link + section name stay visible
        // while the settings below scroll (1.7.2).
        sectionNav = new LinearLayout(this);
        sectionNav.setOrientation(LinearLayout.HORIZONTAL);
        sectionNav.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView navBack = label(L.t("‹  Réglages"), 16, true);
        navBack.setTextColor(accentText());
        navBack.setPadding(0, dp(6), dp(16), dp(6));
        navBack.setOnClickListener(v -> showSection(null));
        sectionNav.addView(navBack, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        sectionNavTitle = label("", 15, true);
        sectionNavTitle.setTextColor(accentText());
        sectionNavTitle.setLetterSpacing(0.18f);
        sectionNavTitle.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        sectionNav.addView(sectionNavTitle, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sectionNav.setVisibility(android.view.View.GONE);
        pinnedArea.addView(sectionNav, 0);
        stickyStack = new LinearLayout(this);
        stickyStack.setOrientation(LinearLayout.VERTICAL);
        pinnedArea.addView(stickyStack);
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> updateSticky(scroll));
        outer.addView(pinnedArea);
        root.setPadding(dp(18), dp(6), dp(18), dp(36));
        outer.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(outer);
        showSection(currentSection);
        updateStatus();
        updatePreview();
    }


    // Sticky accordions (1.0.4): blocs scrolled past park their title
    // in a compact stack under the pinned preview, which shrinks as
    // soon as the page scrolls. Tapping a parked title reopens its
    // bloc and scrolls back to it.
    private void updateSticky(ScrollView scroll) {
        try { updateStickyInner(scroll); } catch (Exception ignored) {}
    }
    private void updateStickyInner(ScrollView scroll) {
        if (stickyStack == null || mainScroll == null || scroll != mainScroll) return;
        int y = scroll.getScrollY();
        boolean shrunk = y > dp(40);
        if (shrunk != previewShrunk) {
            previewShrunk = shrunk;
            // Smooth preview transitions (1.0.6, anti-flicker): animate
            // instead of snapping, and only on state change.
            if (preview != null && preview.getVisibility() == View.VISIBLE) {
                final LinearLayout.LayoutParams pp = (LinearLayout.LayoutParams) preview.getLayoutParams();
                final int from = pp.height > 0 ? pp.height : dp(84);
                final int to = shrunk ? dp(52) : dp(84);
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, to);
                va.setDuration(220);
                va.addUpdateListener(a -> { pp.height = (Integer) a.getAnimatedValue(); preview.setLayoutParams(pp); });
                va.start();
            }
            if (briefPreview != null && briefPreview.getVisibility() == View.VISIBLE) {
                briefPreview.setPivotY(0f);
                briefPreview.setPivotX(briefPreview.getWidth() / 2f);
                briefPreview.measure(View.MeasureSpec.makeMeasureSpec(briefPreview.getWidth(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                final int full = briefPreview.getMeasuredHeight();
                final LinearLayout.LayoutParams bp = briefPreview.getLayoutParams() instanceof LinearLayout.LayoutParams
                        ? (LinearLayout.LayoutParams) briefPreview.getLayoutParams()
                        : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                final float fromS = briefPreview.getScaleY();
                final float toS = shrunk ? 0.58f : 1f;
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(fromS, toS);
                va.setDuration(220);
                va.addUpdateListener(a -> {
                    float sc = (Float) a.getAnimatedValue();
                    briefPreview.setScaleX(sc); briefPreview.setScaleY(sc);
                    bp.height = Math.round(full * sc);
                    briefPreview.setLayoutParams(bp);
                });
                va.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator a) {
                        if (!previewShrunk) { bp.height = LinearLayout.LayoutParams.WRAP_CONTENT; briefPreview.setLayoutParams(bp); }
                    }
                });
                va.start();
            }
        }
        // Parked stack: rebuild only when the parked set actually
        // changes, never on every scroll frame (main flicker source).
        java.util.List<Object[]> parked = new java.util.ArrayList<>();
        java.util.List<Integer> tops = new java.util.ArrayList<>();
        StringBuilder sig = new StringBuilder(currentSection == null ? "" : currentSection);
        if (currentSection != null) {
            for (Object[] e : new java.util.ArrayList<>(stickyBlocs)) {
                View bloc = (View) e[0];
                int top = 0; View v = bloc; boolean vis = true;
                while (v != null && v != scroll.getChildAt(0)) {
                    if (v.getVisibility() != View.VISIBLE) { vis = false; break; }
                    top += v.getTop(); v = (View) v.getParent();
                }
                if (!vis || v == null) continue;
                if (top + dp(48) < y) { parked.add(e); tops.add(top); sig.append('|').append(e[1]); }
            }
        }
        if (sig.toString().equals(stickySignature)) return;
        stickySignature = sig.toString();
        stickyStack.removeAllViews();
        for (int i = 0; i < parked.size(); i++) {
            Object[] e = parked.get(i); int top = tops.get(i);
            TextView chip = label(L.t((String) e[1]) + "  ›", 13, true);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(lightTheme() ? Color.WHITE : Color.rgb(19, 25, 33));
            bg.setCornerRadius(dp(11));
            bg.setStroke(dp(1), accent());
            chip.setBackground(bg);
            chip.setPadding(dp(11), dp(6), dp(11), dp(6));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(4);
            final Object[] entry = e; final int target = top;
            chip.setOnClickListener(cv -> {
                boolean[] open = (boolean[]) entry[3];
                if (!open[0]) {
                    open[0] = true;
                    prefs.edit().putBoolean((String) entry[4], true).apply();
                    ((View) entry[2]).setVisibility(View.VISIBLE);
                    ((View) entry[5]).animate().rotation(90f).setDuration(180).start();
                }
                scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, target - dp(8))));
            });
            chip.setAlpha(0f);
            stickyStack.addView(chip, cp);
            chip.animate().alpha(1f).setDuration(180).start();
        }
    }

    // Section page: titraille OUTSIDE the white rectangle — back link and
    // centred section title above, card below holding only the blocs.
    // Returns the card content; the wrapper is stored as its tag.
    private LinearLayout newCard(LinearLayout root, String title) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapperParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        wrapperParams.topMargin = dp(8);
        root.addView(wrapper, wrapperParams);

        TextView back = label(L.t("‹  Réglages"), 16, true);
        back.setTextColor(accentText());
        back.setPadding(0, dp(2), dp(16), dp(2));
        back.setOnClickListener(v -> showSection(null));
        back.setVisibility(android.view.View.GONE);
        wrapper.addView(back, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView header = label(L.t(title).toUpperCase(L.locale()), 20, true);
        header.setGravity(android.view.Gravity.CENTER);
        header.setTextColor(accentText());
        header.setLetterSpacing(0.18f);
        header.setPadding(0, dp(2), 0, dp(10));
        header.setVisibility(android.view.View.GONE);
        wrapper.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lightTheme() ? Color.WHITE : Color.rgb(19, 25, 33));
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), lightTheme() ? Color.rgb(210, 218, 226) : Color.rgb(38, 48, 60));
        card.setBackground(bg);
        card.setPadding(dp(18), dp(14), dp(18), dp(16));
        wrapper.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        card.addView(content);
        content.setTag(wrapper);
        return content;
    }

    // Thematic bloc inside a page: deployable accordion. Collapsed by
    // default so the page opens on a global view of its blocs; the
    // open/closed state is remembered per bloc. Returns the bloc content.
    private LinearLayout newBloc(LinearLayout parent, String title, String iconKind) {
        LinearLayout bloc = new LinearLayout(this);
        bloc.setOrientation(LinearLayout.VERTICAL);
        android.animation.LayoutTransition transition =
                new android.animation.LayoutTransition();
        transition.setDuration(220);
        bloc.setLayoutTransition(transition);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lightTheme() ? Color.rgb(243, 246, 250) : Color.rgb(28, 36, 46));
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), lightTheme() ? Color.rgb(214, 222, 231) : Color.rgb(42, 52, 64));
        bloc.setBackground(bg);
        bloc.setPadding(dp(14), dp(12), dp(14), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = parent.getChildCount() == 0 ? dp(2) : dp(12);
        parent.addView(bloc, params);
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout iconChip = new LinearLayout(this);
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setColor(Accent.tintBg(accent(), lightTheme()));
        chipBg.setCornerRadius(dp(10));
        iconChip.setBackground(chipBg);
        iconChip.setGravity(android.view.Gravity.CENTER);
        iconChip.addView(sectionIcon(iconKind),
                new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        chipParams.rightMargin = dp(10);
        headerRow.addView(iconChip, chipParams);
        TextView header = label(title, 17, true);
        header.setPadding(0, 0, 0, 0);
        header.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(header);
        TextView chevron = label("›", 22, true);
        chevron.setTextColor(accentText());
        chevron.setGravity(android.view.Gravity.CENTER);
        chevron.setPadding(dp(6), 0, dp(2), 0);
        headerRow.addView(chevron);
        bloc.addView(headerRow);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        contentParams.topMargin = dp(6);
        bloc.addView(content, contentParams);
        String stateKey = "blocOpen_" + title;
        // Réorga B (1.8.6) : l'état ouvert/fermé des anciens blocs
        // Monocle est repris par les nouveaux, rien ne se referme
        // sous les doigts de Vincent.
        String legacyKey = title.startsWith("1 ·")
                        ? "blocOpen_1 · Ce qui s’affiche"
                : title.startsWith("2 ·")
                        ? "blocOpen_2 · À quoi ça ressemble"
                : title.startsWith("3 ·")
                        ? "blocOpen_3 · Comment ça bouge"
                : title.startsWith("4 ·")
                        ? "blocOpen_4 · Calibrage — une fois pour toutes"
                : "Éléments du Board".equals(title) ? "blocOpen_Tuiles"
                : "Forme du Board".equals(title)
                        ? "blocOpen_Forme du panneau"
                : "Interface des réglages".equals(title)
                        ? "blocOpen_Interface"
                : "Orbe".equals(title) ? "blocOpen_Avatar" : null;
        boolean[] open = {Prefs.boolValue(prefs, stateKey,
                legacyKey != null ? Prefs.boolValue(prefs, legacyKey, false)
                : "Couleurs".equals(title) ? true
                : "Monocle".equals(title)
                        && Prefs.boolValue(prefs, "blocOpen_Capsule", false))};
        content.setVisibility(open[0] ? android.view.View.VISIBLE
                : android.view.View.GONE);
        chevron.setRotation(open[0] ? 90f : 0f);
        stickyBlocs.add(new Object[]{bloc, title, content, open, stateKey, chevron});
        headerRow.setOnClickListener(v -> {
            open[0] = !open[0];
            prefs.edit().putBoolean(stateKey, open[0]).apply();
            content.setVisibility(open[0] ? android.view.View.VISIBLE
                    : android.view.View.GONE);
            chevron.animate().rotation(open[0] ? 90f : 0f).setDuration(180).start();
        });
        return content;
    }

    // Two-column row for fine settings (borrowed from direction C): breaks
    // the endless column of identical full-width sliders.
    private LinearLayout miniRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        parent.addView(row, params);
        return row;
    }

    private void addMiniSlider(LinearLayout row, String text, String key,
                               int min, int max, int def, String unit) {
        LinearLayout card = buildSlider(text, key, min, max, def, unit, true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(4), 0, dp(4), 0);
        row.addView(card, params);
    }

    // Board miniature for the pinned preview. It mirrors the real
    // Board construction (RingController.buildBriefSlots, internal
    // name kept): visible tiles in their explicit lines (capacities
    // 3-2-5, overflow not shown; an incomplete row stretches its
    // tiles over the full width), plus the brightness slider row —
    // rebuilt on every settings change so everything follows live.
    private LinearLayout buildBriefPreview() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        // Frame around the panel so the avatar and settings gear
        // can straddle its edges, exactly like the real overlay.
        briefPreviewFrame = new android.widget.FrameLayout(this);
        briefPreviewFrame.setClipChildren(false);
        briefPreviewFrame.setClipToPadding(false);
        briefPreviewPanel = new LinearLayout(this);
        briefPreviewPanel.setOrientation(LinearLayout.VERTICAL);
        briefPreviewFrame.addView(briefPreviewPanel,
                new android.widget.FrameLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        briefPreviewGear = buildPreviewGear();
        briefPreviewFrame.addView(briefPreviewGear);
        wrap.addView(briefPreviewFrame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams wrapParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wrapParams.topMargin = dp(6);
        wrapParams.bottomMargin = dp(2);
        wrap.setLayoutParams(wrapParams);
        return wrap;
    }

    private int previewBatteryPct() {
        try {
            android.content.Intent intent = registerReceiver(null,
                    new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) return Math.round(level * 100f / scale);
            }
        } catch (Exception ignored) {}
        return 82;
    }

    /** Settings gear miniature for the preview: same 29dp disc
     *  and 20dp gear as the real Board, at the miniature's 72% scale
     *  (21dp disc, 14dp gear, 32dp box). Not clickable: the preview
     *  must never swallow scroll touches. */
    private android.widget.FrameLayout buildPreviewGear() {
        android.widget.FrameLayout gear = new android.widget.FrameLayout(this);
        gear.setClickable(false);
        gear.setFocusable(false);
        gear.setContentDescription(L.t("Réglages"));
        android.view.View disc = new android.view.View(this);
        GradientDrawable discBg = new GradientDrawable();
        discBg.setShape(GradientDrawable.OVAL);
        discBg.setColor(Color.rgb(22, 32, 45));
        discBg.setStroke(Math.max(1, dp(1)), Color.rgb(70, 88, 108));
        disc.setBackground(discBg);
        android.widget.FrameLayout.LayoutParams discParams =
                new android.widget.FrameLayout.LayoutParams(dp(21), dp(21));
        discParams.gravity = android.view.Gravity.CENTER;
        gear.addView(disc, discParams);
        android.widget.FrameLayout.LayoutParams iconParams =
                new android.widget.FrameLayout.LayoutParams(dp(14), dp(14));
        iconParams.gravity = android.view.Gravity.CENTER;
        gear.addView(previewIcon(3, false), iconParams);
        android.widget.FrameLayout.LayoutParams gearParams =
                new android.widget.FrameLayout.LayoutParams(dp(32), dp(32));
        gearParams.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL; // centre-bas (1.7.13)
        gearParams.bottomMargin = -dp(16);
        gear.setLayoutParams(gearParams);
        return gear;
    }

    private int previewRingerMode() {
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (am != null) return am.getRingerMode();
        } catch (Exception ignored) {}
        return android.media.AudioManager.RINGER_MODE_NORMAL;
    }

    private boolean previewDndOn() {
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager)
                            getSystemService(NOTIFICATION_SERVICE);
            return nm != null && nm.getCurrentInterruptionFilter()
                    != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                    && nm.getCurrentInterruptionFilter()
                    != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (Exception ignored) {}
        return false;
    }

    /** Live snapshot for the shared BoardItems factory, miniature
     *  flavour: torch always off, no charge detail (historical
     *  miniature simplifications, see BoardItems.Source). */
    private BoardItems.Source boardSource() {
        BoardItems.Source source = new BoardItems.Source();
        source.preview = true;
        source.weatherTemp = Prefs.stringValue(prefs, "weatherTemp", "--°");
        source.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        source.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        source.weatherCity = Prefs.stringValue(prefs, "weatherCity", "Paris");
        source.eventTitle = Prefs.stringValue(prefs, "eventTitle", "");
        source.eventBegin = Prefs.longValue(prefs, "eventBegin", 0);
        source.eventAllDay = Prefs.boolValue(prefs, "eventAllDay", false);
        source.batteryPct = previewBatteryPct();
        source.ringerMode = previewRingerMode();
        source.torchOn = false;
        source.dndOn = previewDndOn();
        return source;
    }

    private BoardItems.IconState previewIconState(BoardItems.Item item) {
        BoardItems.IconState state = new BoardItems.IconState();
        state.accent = accent();
        state.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        state.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        state.density = getResources().getDisplayMetrics().density;
        if (item.id == 1) state.batteryPct = previewBatteryPct();
        if (item.id == 2) state.ringerMode = previewRingerMode();
        return state;
    }

    /** Flat miniature icon via the shared BoardItems drawing,
     *  miniature geometry. */
    private android.view.View previewIconView(BoardItems.Item item) {
        return BoardItems.iconView(this, item, BoardItems.Style.PREVIEW,
                this::previewIconState, null);
    }

    private android.view.View previewIcon(int id, boolean active) {
        BoardItems.Item item = new BoardItems.Item(id, "", "", "");
        item.active = active;
        return previewIconView(item);
    }

    private void addPreviewIcon(LinearLayout card, int id, boolean active, int sizeDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        card.addView(previewIcon(id, active), params);
    }

    /** Heritage miniature card via the shared BoardItems builder:
     *  same layout code as the real Board, miniature size tables,
     *  no clicks, no press feedback. The miniature is deliberately
     *  compact (~72%): fonts and icons shrink with it, while the
     *  detail thresholds still use the real Board scale so the
     *  preview stays faithful. */
    private LinearLayout buildPreviewItem(int id, int slot, float scale,
                                          BoardItems.Source source) {
        BoardItems.Item item = BoardItems.item(id, source, false);
        BoardItems.CardParams params = new BoardItems.CardParams();
        params.miniature = true;
        params.scale = scale;
        params.density = getResources().getDisplayMetrics().density;
        params.accent = accent();
        params.host = new BoardItems.Host() {
            @Override public android.view.View iconView(BoardItems.Item it) {
                return previewIconView(it);
            }
            @Override public void pressFeedback(android.view.View card) {}
            @Override public android.view.View.OnClickListener
                    clickListener(BoardItems.Item it) {
                return null;
            }
        };
        return BoardItems.buildHeritageCard(this, item, slot, params).card;
    }


    /** Orbital B miniature: same scene renderer as the real Board,
     *  numbered places, orb avatar seated on the central orb, gear at its south
     *  pole. Height follows the fixed geometry ratio. */
    private void updateOrbitalPreview(java.util.List<Integer> ids,
                                      int margin) {
        if (briefPreview.getChildCount() > 1) briefPreview.removeViewAt(0);
        boolean avatarShown = Prefs.boolValue(prefs, "avatarShow", true);
        briefPreview.setPadding(0, dp(10), 0, dp(10));
        briefPreviewPanel.removeAllViews();
        // Contained miniature, mirroring the real Orbital scale:
        // sized from the short side, so landscape does not blow
        // the scene up to the full width (portrait unchanged).
        int available0 = Math.min(
                getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) - dp(36);
        float widthPct0 = Math.max(40f, Math.min(91f, Prefs.floatValue(prefs, "panelWidthPct", 91f)));
        int panelW0 = Math.round(available0 * widthPct0 / 100f * 0.68f);
        int orbitalH = Math.round(panelW0 * OrbitalBriefView.HEIGHT_RATIO);
        OrbitalBriefView orbital = new OrbitalBriefView(this);
        orbital.setInteractive(false);
        orbital.setShowNumbers(true);
        orbital.setOpacity(Math.max(0f, Math.min(1f,
                Prefs.floatValue(prefs, "briefAlpha", 95f) / 100f)));
        orbital.setAccent(accent());
        orbital.setShowBrightness(Prefs.boolValue(prefs, "briefBrightnessSlider", true));
        orbital.setWeather(Prefs.intValue(prefs, "weatherCode", 3),
                Prefs.boolValue(prefs, "weatherDay", true));
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (am != null) orbital.setRingerMode(am.getRingerMode());
            orbital.setBrightness(Math.max(0f, Math.min(1f,
                    (android.provider.Settings.System.getInt(getContentResolver(),
                            android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) - 1) / 254f)));
        } catch (Exception ignored) {}
        BoardItems.Source source = boardSource();
        java.util.List<BoardItems.Item> items = new java.util.ArrayList<>();
        for (int id : ids) {
            items.add(id >= 0 ? BoardItems.item(id, source, true) : null);
        }
        orbital.setItems(items);
        briefPreviewPanel.addView(orbital, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, orbitalH));
        // Orb geometry inside the panel, for avatar + gear placement.
        int panelW = panelW0;
        float planetR = OrbitalBriefView.orbRadius(panelW - 2 * margin);
        int planetCentreY = margin + Math.round(
                OrbitalBriefView.centreY(0, panelW - 2 * margin));
        if (previewOrbitalAvatar != null
                && previewOrbitalAvatar.getParent() != null) {
            ((android.view.ViewGroup) previewOrbitalAvatar.getParent())
                    .removeView(previewOrbitalAvatar);
        }
        if (avatarShown) {
            // Same proportion as the real Board: about half the
            // central orb diameter, resting on its top curve.
            float sizePct = Math.max(60f, Math.min(140f,
                    Prefs.floatValue(prefs, "avatarSize", 100f)));
            int sceneW = panelW - 2 * margin;
            // Absolute cap, short-side based, like the real Board.
            int avatarCap = Math.round(Math.min(
                    getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels)
                    * 0.91f * 0.20f * sizePct / 100f * 0.68f);
            int avatarW = Math.max(dp(24), Math.min(avatarCap, Math.min(
                    Math.round(sceneW * 0.27f),
                    Math.round(sceneW * 0.20f * sizePct / 100f))));
            int avatarH = OrbAvatarView.windowHeight(avatarW,
                    getResources().getDisplayMetrics().density);
            int avatarWindowW = OrbAvatarView.windowWidth(avatarW,
                    getResources().getDisplayMetrics().density);
            previewOrbitalAvatar = new OrbAvatarView(this);
            previewOrbitalAvatar.setClickable(false);
            android.widget.FrameLayout.LayoutParams avatarParams =
                    new android.widget.FrameLayout.LayoutParams(avatarWindowW, avatarH);
            avatarParams.gravity = android.view.Gravity.TOP
                    | android.view.Gravity.CENTER_HORIZONTAL;
            // Floating above the planet, like the real Board:
            // the window height already carries the float gap.
            avatarParams.topMargin = Math.round(planetCentreY - planetR)
                    - avatarH;
            briefPreviewFrame.addView(previewOrbitalAvatar, avatarParams);
        }
        if (briefPreviewGear != null) {
            android.widget.FrameLayout.LayoutParams gearParams =
                    new android.widget.FrameLayout.LayoutParams(dp(32), dp(32));
            gearParams.gravity = android.view.Gravity.TOP
                    | android.view.Gravity.CENTER_HORIZONTAL;
            gearParams.topMargin = Math.round(planetCentreY + planetR) - dp(16);
            briefPreviewGear.setLayoutParams(gearParams);
            briefPreviewGear.bringToFront();
        }
    }

    /** Défilant miniature (1.2.5): same ScrollingBoardView as
     *  the real Board, non-interactive, main planet + small
     *  planets on the accent orbit, brightness arc included. */
    private void updateScrollingPreview(int margin) {
        if (briefPreview.getChildCount() > 1) briefPreview.removeViewAt(0);
        briefPreview.setPadding(0, dp(10), 0, dp(10));
        if (previewOrbitalAvatar != null
                && previewOrbitalAvatar.getParent() != null) {
            ((android.view.ViewGroup) previewOrbitalAvatar.getParent())
                    .removeView(previewOrbitalAvatar);
            previewOrbitalAvatar = null;
        }
        briefPreviewPanel.removeAllViews();
        ScrollingBoardView scrolling = new ScrollingBoardView(this);
        scrolling.setInteractive(false);
        scrolling.setMirrorSide(Prefs.boolValue(prefs,
                "scrollingMirror", false));
        scrolling.setAccent(accent());
        scrolling.setShowBrightness(Prefs.boolValue(prefs,
                "briefBrightnessSlider", true));
        scrolling.setWeather(Prefs.intValue(prefs, "weatherCode", 3),
                Prefs.boolValue(prefs, "weatherDay", true));
        scrolling.setRingerMode(previewRingerMode());
        try {
            scrolling.setBrightness(Math.max(0f, Math.min(1f,
                    (android.provider.Settings.System.getInt(getContentResolver(),
                            android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) - 1) / 254f)));
        } catch (Exception ignored) {}
        int[] order = RingController.scrollingOrder(prefs);
        boolean[] show = RingController.scrollingShow(prefs);
        BoardItems.Source source = boardSource();
        java.util.List<BoardItems.Item> items = new java.util.ArrayList<>();
        for (int i = 0; i < order.length; i++) {
            if (order[i] >= 0 && show[i]) {
                items.add(BoardItems.item(order[i], source, true));
            }
        }
        scrolling.setItems(items);
        briefPreviewPanel.addView(scrolling, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        if (briefPreviewGear != null) {
            android.widget.FrameLayout.LayoutParams gearParams =
                    new android.widget.FrameLayout.LayoutParams(dp(32), dp(32));
            // Gear at the centre of the system (1.2.6), as on
            // the real Board. Preview panel is centred in the
            // frame, so frame centre ~ ellipse centre height;
            // horizontal offset follows the mirror side.
            gearParams.gravity = android.view.Gravity.CENTER;
            gearParams.leftMargin = Math.round((Prefs.boolValue(prefs,
                    "scrollingMirror", false) ? -0.10f : 0.10f)
                    * briefPreview.getWidth());
            briefPreviewGear.setLayoutParams(gearParams);
            briefPreviewGear.bringToFront();
        }
    }

    private void updateBriefPreview() {
        if (briefPreviewPanel == null || briefPreview == null) return;
        float widthPct = Math.max(40f, Math.min(91f, Prefs.floatValue(prefs, "panelWidthPct", 91f)));
        float scale = Math.max(0.4f, Math.min(1.05f, widthPct / 92f));
        float chrome = (scale >= 0.8f ? 1f : scale / 0.8f) * 0.60f;
        int spacing = dp(Math.round(Prefs.floatValue(prefs, "briefSpacing", 3f) * chrome));
        int margin = dp(Math.round(Prefs.floatValue(prefs, "briefMargin", 14f) * chrome));
        float alpha = Math.max(0f, Math.min(1f, Prefs.floatValue(prefs, "briefAlpha", 95f) / 100f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(Math.round(alpha * 255), 13, 18, 24));
        bg.setCornerRadius(dp(Math.round(24 * Prefs.floatValue(prefs, "briefCorner", 76f) / 100f)));
        bg.setStroke(Math.max(1, dp(1)), Color.rgb(52, 64, 78));
        briefPreviewPanel.setBackground(orbitalStyle() || scrollingStyle() ? null : bg);
        int pad = orbitalStyle() || scrollingStyle() ? dp(4) : margin;
        briefPreviewPanel.setPadding(pad, pad, pad, pad);
        // Panel width follows the Board width setting. Local refs: a
        // queued runnable must not touch the next build's views.
        final LinearLayout wrapRef = briefPreview;
        final android.widget.FrameLayout frameRef = briefPreviewFrame;
        wrapRef.post(() -> {
            int available = wrapRef.getWidth();
            if (available <= 0 || frameRef.getParent() != wrapRef) return;
            if (orbitalStyle()) {
                // Same short-side containment as updateOrbitalPreview,
                // so the scene view width matches its contained
                // height and the avatar/gear placement in landscape.
                available = Math.min(available, Math.min(
                        getResources().getDisplayMetrics().widthPixels,
                        getResources().getDisplayMetrics().heightPixels)
                        - dp(36));
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    Math.round(available * widthPct / 100f * 0.68f),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            frameRef.setLayoutParams(params);
        });
        // Names always shown: BoardItems.SHOW_LABELS, no local flag.
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        if (orbitalStyle()) {
            int[] slots = RingController.orbitalSlots(prefs);
            boolean[] slotShow = RingController.orbitalSlotShow(prefs);
            for (int i = 0; i < slots.length; i++) {
                ids.add(slotShow[i] ? slots[i] : -1);
            }
        }
        // Heritage grouping is read per line below (explicit lines
        // since 1.9.2), same model as the real Board.
        if (orbitalStyle()) {
            updateOrbitalPreview(ids, pad);
            return;
        }
        if (scrollingStyle()) {
            updateScrollingPreview(pad);
            return;
        }
        if (previewOrbitalAvatar != null
                && previewOrbitalAvatar.getParent() != null) {
            ((android.view.ViewGroup) previewOrbitalAvatar.getParent())
                    .removeView(previewOrbitalAvatar);
            previewOrbitalAvatar = null;
        }
        // Orb resting over the preview panel, same position/size rules
        // as the real Board (static here, orbit point parked).
        if (briefPreview.getChildCount() > 1) briefPreview.removeViewAt(0);
        boolean avatarShown = Prefs.boolValue(prefs, "avatarShow", true);
        // Without the orb row, reserve a little headroom above
        // the miniature so it is never clipped by the pinned area.
        briefPreview.setPadding(0, avatarShown ? 0 : dp(12), 0, 0);
        // Gear centred on the bottom edge, like the real Board
        // Heritage; Orbital puts it at the orb south pole.
        if (briefPreviewGear != null) {
            // Centre-bas, comme le Board réel (1.7.14).
            android.widget.FrameLayout.LayoutParams gearParams =
                    new android.widget.FrameLayout.LayoutParams(dp(32), dp(32));
            gearParams.gravity = android.view.Gravity.BOTTOM
                    | android.view.Gravity.CENTER_HORIZONTAL;
            gearParams.bottomMargin = -dp(16);
            briefPreviewGear.setLayoutParams(gearParams);
            briefPreviewGear.bringToFront();
        }
        if (avatarShown) {
            int available = getResources().getDisplayMetrics().widthPixels - dp(36);
            int panelW = Math.round(available * widthPct / 100f * 0.68f);
            float sizePct = Math.max(60f, Math.min(140f,
                    Prefs.floatValue(prefs, "avatarSize", 100f)));
            // Absolute cap across orientations, like the real
            // Board: size from the short-side panel width (the
            // portrait miniature size), not the landscape width.
            // Portrait: reference equals panelW, unchanged.
            int panelWRef = Math.round((Math.min(
                    getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels)
                    - dp(36)) * widthPct / 100f * 0.68f);
            int avatarW = Math.max(dp(36), Math.min(dp(118),
                    Math.round(Math.min(panelW, panelWRef)
                            * 0.34f * sizePct / 100f * 0.72f)));
            int avatarH = OrbAvatarView.windowHeight(avatarW,
                    getResources().getDisplayMetrics().density);
            android.widget.FrameLayout avatarRow = new android.widget.FrameLayout(this);
            avatarRow.setClipChildren(false);
            avatarRow.setClipToPadding(false);
            OrbAvatarView avatar = new OrbAvatarView(this);
            int pos = Prefs.intValue(prefs, "avatarPos", 2);
            float centreFrac = pos == 0 ? 0.19f : pos == 1 ? 0.5f : 0.81f;
            int avatarWindowW = OrbAvatarView.windowWidth(avatarW,
                    getResources().getDisplayMetrics().density);
            android.widget.FrameLayout.LayoutParams avatarParams =
                    new android.widget.FrameLayout.LayoutParams(avatarWindowW, avatarH);
            avatarParams.leftMargin = Math.round(panelW * centreFrac - avatarWindowW / 2f);
            avatarRow.addView(avatar, avatarParams);
            briefPreview.addView(avatarRow, 0, new LinearLayout.LayoutParams(
                    panelW, avatarH));
        }
        // Rebuild everything on each change: order, visibility, labels and
        // shape settings are all reflected, no stale signature.
        briefPreviewPanel.removeAllViews();
        BoardItems.Source source = boardSource();
        float hs = Math.max(0.42f, scale * 0.72f);
        int[] heights = {62, 40, 34};
        for (int row = 0; row < 3; row++) {
            java.util.List<Integer> lineIds =
                    RingController.heritageLineIds(prefs, row, true);
            if (lineIds.isEmpty()) continue;
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            // Option C, like the real Board: present tiles only, each
            // weight 1, incomplete row stretched over the full width.
            for (int id : lineIds) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, dp(Math.round(heights[row] * hs)), 1f);
                lp.setMargins(spacing, spacing, spacing, spacing);
                line.addView(buildPreviewItem(id, row, scale, source), lp);
            }
            briefPreviewPanel.addView(line);
        }
        if (Prefs.boolValue(prefs, "briefBrightnessSlider", true)) {
            LinearLayout sliderRow = new LinearLayout(this);
            sliderRow.setOrientation(LinearLayout.HORIZONTAL);
            sliderRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            sliderRow.setPadding(dp(7), 0, dp(7), 0);
            addPreviewIcon(sliderRow, 11, false, 12);
            SeekBar bar = new SeekBar(this);
            bar.setMax(254);
            bar.setEnabled(false);
            bar.setProgressTintList(ColorStateList.valueOf(accent()));
            bar.setThumbTintList(ColorStateList.valueOf(accent()));
            bar.setProgressBackgroundTintList(
                    ColorStateList.valueOf(Color.rgb(51, 65, 80)));
            try {
                bar.setProgress(Math.max(0, Math.min(254,
                        android.provider.Settings.System.getInt(getContentResolver(),
                                android.provider.Settings.System.SCREEN_BRIGHTNESS, 128))));
            } catch (Exception ignored) {}
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            barParams.setMargins(dp(6), 0, dp(6), 0);
            sliderRow.addView(bar, barParams);
            addPreviewIcon(sliderRow, 12, false, 15);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(Math.round(30 * hs)));
            rowParams.setMargins(spacing, spacing, spacing, spacing);
            briefPreviewPanel.addView(sliderRow, rowParams);
        }
    }

    /** Runs work on the next frame, outside any touch dispatch.
     *  Mutating or replacing the view hierarchy from inside
     *  onTouchEvent (preview rebuild while dragging the accent
     *  spectrum, setContentView on release) detaches the touched
     *  view mid-gesture and force-closed the app on Vincent's S25. */
    private void postToUi(Runnable work) {
        android.view.View decor = getWindow() != null
                ? getWindow().getDecorView() : null;
        if (decor != null) decor.post(work);
        else work.run();
    }

    private boolean rebuildQueued = false;

    /** Rebuilds the settings in place (same section, same scroll) so
     *  every accent-tinted control takes the new colour. Deferred to
     *  the next frame: never replace the content view while a touch
     *  gesture is still being dispatched to the old hierarchy. The
     *  scroll is restored in an OnPreDrawListener, i.e. in the same
     *  frame as the first draw of the new hierarchy — restoring it in
     *  a later post made the page jump to the top for one frame
     *  (the glitch Vincent saw, bêta 1.5.0 hardening). */
    private void rebuildUiPreservingScroll() {
        if (rebuildQueued) return;
        rebuildQueued = true;
        final int y = mainScroll != null ? mainScroll.getScrollY() : 0;
        postToUi(() -> {
            rebuildQueued = false;
            if (isFinishing() || isDestroyed()) return;
            buildUi();
            if (mainScroll != null && y > 0) {
                final ScrollView scroll = mainScroll;
                scroll.getViewTreeObserver().addOnPreDrawListener(
                        new android.view.ViewTreeObserver.OnPreDrawListener() {
                            @Override public boolean onPreDraw() {
                                scroll.getViewTreeObserver()
                                        .removeOnPreDrawListener(this);
                                scroll.scrollTo(0, y);
                                return true;
                            }
                        });
            }
        });
    }

    /** Recolours the pinned previews in place for an accent change:
     *  no miniature rebuild (removeAllViews + tile recreation was the
     *  visible sursaut during a drag). Preview icons already draw
     *  with the live accent, so invalidating them is enough; only
     *  baked colours (seconds, countdown, active card, slider tints)
     *  are swapped from the old accent to the new one. */
    private void recolorPreview(int oldAccent, int newAccent) {
        if (preview != null) {
            preview.accent = newAccent;
            preview.dateColor = Accent.dateColor(prefs);
            preview.invalidate();
        }
        if (briefPreview != null) recolorTree(briefPreview, oldAccent, newAccent);
    }

    private void recolorTree(android.view.View view, int oldAccent, int newAccent) {
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            if (tv.getCurrentTextColor() == oldAccent) tv.setTextColor(newAccent);
        }
        if (view instanceof SeekBar) {
            SeekBar bar = (SeekBar) view;
            bar.setProgressTintList(ColorStateList.valueOf(newAccent));
            bar.setThumbTintList(ColorStateList.valueOf(newAccent));
        }
        android.graphics.drawable.Drawable bg = view.getBackground();
        if (bg instanceof GradientDrawable) {
            GradientDrawable gd = (GradientDrawable) bg;
            try {
                ColorStateList colors = gd.getColor();
                if (colors != null
                        && colors.getDefaultColor() == Accent.activeCardBg(oldAccent)) {
                    gd.setColor(Accent.activeCardBg(newAccent));
                    gd.setStroke(Math.max(1, dp(1)), newAccent);
                }
            } catch (Exception ignored) {}
        }
        view.invalidate();
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                recolorTree(group.getChildAt(i), oldAccent, newAccent);
            }
        }
    }

    /** Applies a new accent everywhere at once, staying on the page.
     *  Called once per tap or once on spectrum release — never during
     *  a drag. */
    private void applyAccent(int color) {
        int old = accent();
        if (color == old) return;
        prefs.edit().putInt("accentColor", color).apply();
        recolorPreview(old, color);
        rebuildUiPreservingScroll();
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private GradientDrawable paveBg(int color, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(9));
        if (selected) bg.setStroke(dp(2),
                lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        else bg.setStroke(dp(1),
                lightTheme() ? Color.rgb(205, 214, 224) : Color.rgb(42, 52, 64));
        return bg;
    }

    // Apparence 1.0.1 (croquis Vincent) : un seul grand spectre,
    // curseur Alpha dessous (pas de New/Old), 5 dernières couleurs,
    // puis les cibles en lignes Low / Med / High-unique. Geste
    // unique : toucher une case la sélectionne, puis spectre, Alpha
    // ou récentes appliquent. Mêmes clés de préférences qu'avant
    // (accentColor, battery/wifi/cellular Low/Mid/High + Gradient),
    // donc les couleurs de Vincent sont préservées telles quelles.
    private String selectedColorKey = "accentColor";

    private int colorDefault(String key) {
        if ("accentColor".equals(key)) return Accent.DEFAULT;
        if (key.endsWith("Low")) return Color.rgb(248, 113, 113);
        if (key.endsWith("Mid")) return Color.rgb(251, 191, 36);
        if (key.startsWith("wifi")) return Color.rgb(125, 211, 252);
        if (key.startsWith("cellular")) return Color.rgb(167, 243, 208);
        return Color.rgb(74, 222, 128);
    }

    private int targetColor(String key) {
        return Prefs.intValue(prefs, key, colorDefault(key));
    }

    private java.util.List<Integer> recentColors() {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        String csv = Prefs.stringValue(prefs, "recentColors", "");
        if (!csv.isEmpty()) {
            for (String part : csv.split(",")) {
                try {
                    int c = Integer.parseInt(part.trim());
                    if (!out.contains(c) && out.size() < 5) out.add(c);
                } catch (NumberFormatException ignored) {}
            }
        }
        if (out.isEmpty()) {
            for (String key : new String[]{"accentColor", "batteryHigh",
                    "wifiHigh", "cellularHigh", "batteryLow"}) {
                int c = targetColor(key);
                if (!out.contains(c) && out.size() < 5) out.add(c);
            }
        }
        return out;
    }

    private void pushRecentColor(int color) {
        java.util.List<Integer> recent = recentColors();
        recent.remove((Integer) color);
        recent.add(0, color);
        while (recent.size() > 5) recent.remove(recent.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (int c : recent) {
            if (sb.length() > 0) sb.append(',');
            sb.append(c);
        }
        prefs.edit().putString("recentColors", sb.toString()).apply();
    }

    /** Applies a colour to the selected target, records it in the
     *  recents, refreshes previews. Accent goes through applyAccent
     *  (full recolour); other targets rebuild in place so cases and
     *  recents reflect the new state. Called on tap/release only. */
    private void applyTargetColor(int color) {
        applyTargetColor(color, true);
    }

    private void applyTargetColor(int color, boolean recordRecent) {
        // 1.0.3 : les récentes ne bougent qu'au relâcher d'un
        // choix spectre/Alpha ; toucher une récente l'applique
        // sans la réordonner, et une couleur inchangée ne pousse rien.
        if (recordRecent && color != targetColor(selectedColorKey)) {
            pushRecentColor(color);
        }
        if ("accentColor".equals(selectedColorKey)) {
            if (color == accent()) { rebuildUiPreservingScroll(); return; }
            applyAccent(color);
        } else {
            prefs.edit().putInt(selectedColorKey, color).apply();
            updatePreview();
            rebuildUiPreservingScroll();
        }
    }

    /** Spectre plein cadre (capture Vincent, 1.0.2) : teinte en X,
     *  blanc en haut, couleur pleine au centre, noir en bas.
     *  Curseur carré visible. Drag = curseur + hex seulement,
     *  application au relâcher, annulation sans effet. */
    private android.view.View colorSpectrum(TextView hexLabel) {
        return new android.view.View(this) {
            private float dragHue = -1f, dragSat = -1f, dragVal = -1f;

            private float[] currentHsv() {
                float[] hsv = new float[3];
                Color.colorToHSV(targetColor(selectedColorKey), hsv);
                if (dragHue >= 0) { hsv[0] = dragHue; hsv[1] = dragSat; hsv[2] = dragVal; }
                return hsv;
            }

            private float[] hsvAt(float fx, float fy) {
                float sat, val;
                if (fy < 0.5f) { sat = fy * 2f; val = 1f; }
                else { sat = 1f; val = 1f - (fy - 0.5f) * 2f; }
                return new float[]{Math.min(359.9f, fx * 360f), sat, val};
            }

            @Override protected void onDraw(android.graphics.Canvas canvas) {
                super.onDraw(canvas);
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                android.graphics.Paint paint = new android.graphics.Paint(
                        android.graphics.Paint.ANTI_ALIAS_FLAG);
                int strips = 96;
                float sw = w / strips;
                for (int i = 0; i < strips; i++) {
                    float hue = i * 360f / strips;
                    int top = Color.HSVToColor(new float[]{hue, 0f, 1f});
                    int mid = Color.HSVToColor(new float[]{hue, 1f, 1f});
                    int bottom = Color.HSVToColor(new float[]{hue, 1f, 0f});
                    paint.setShader(new android.graphics.LinearGradient(
                            0, 0, 0, h,
                            new int[]{top, mid, bottom},
                            new float[]{0f, 0.5f, 1f},
                            android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawRect(i * sw, 0, (i + 1) * sw + 1, h, paint);
                }
                paint.setShader(null);
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(lightTheme() ? Color.rgb(203, 213, 225)
                        : Color.rgb(52, 64, 78));
                canvas.drawRect(dp(0.5f), dp(0.5f), w - dp(0.5f),
                        h - dp(0.5f), paint);
                float[] hsv = currentHsv();
                float cx = (hsv[0] / 360f) * w;
                float cy = hsv[2] >= 0.999f ? (hsv[1] / 2f) * h
                        : (0.5f + (1f - hsv[2]) / 2f) * h;
                float r = dp(7);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.WHITE);
                canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint);
                paint.setStrokeWidth(dp(1));
                paint.setColor(Color.BLACK);
                canvas.drawRect(cx - r - dp(1.5f), cy - r - dp(1.5f),
                        cx + r + dp(1.5f), cy + r + dp(1.5f), paint);
            }

            @Override public boolean onTouchEvent(android.view.MotionEvent event) {
                float w = getWidth(), h = getHeight();
                float fx = clamp(event.getX() / Math.max(1f, w), 0f, 1f);
                float fy = clamp(event.getY() / Math.max(1f, h), 0f, 1f);
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                    case android.view.MotionEvent.ACTION_MOVE: {
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        float[] hsv = hsvAt(fx, fy);
                        dragHue = hsv[0]; dragSat = hsv[1]; dragVal = hsv[2];
                        int color = Color.HSVToColor(
                                Color.alpha(targetColor(selectedColorKey)), hsv);
                        hexLabel.setText(Accent.hex(color));
                        invalidate();
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP: {
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        int alpha = Color.alpha(targetColor(selectedColorKey));
                        float[] hsv = currentHsv();
                        dragHue = -1f;
                        int color = Color.HSVToColor(alpha, hsv);
                        postToUi(() -> applyTargetColor(color));
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        dragHue = -1f;
                        hexLabel.setText(Accent.hex(targetColor(selectedColorKey)));
                        invalidate();
                        return true;
                    }
                    default:
                        return super.onTouchEvent(event);
                }
            }
        };
    }

    private Button colorCase(String key, String description) {
        Button b = new Button(this);
        b.setText("");
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        int color = targetColor(key);
        b.setBackground(paveBg(color, key.equals(selectedColorKey)));
        b.setContentDescription(description + " " + Accent.hex(color));
        b.setOnClickListener(v -> {
            selectedColorKey = key;
            rebuildUiPreservingScroll();
        });
        return b;
    }

    private void buildApparence(LinearLayout outerCard) {
        // 1.0.3 : Couleurs et Interface des réglages sont deux
        // accordéons indépendants, visuellement séparés.
        LinearLayout card = newBloc(outerCard, "Couleurs", "apparence");
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title = label("", 17, true);
        title.setPadding(0, dp(6), 0, 0);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView hexLabel = label(Accent.hex(targetColor(selectedColorKey)), 16, true);
        // Alpha 0 : le libellé reste lisible pour récupérer la couleur.
        hexLabel.setTextColor(Color.alpha(accent()) == 0
                ? (lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE)
                : accentText());
        hexLabel.setPadding(0, dp(6), 0, 0);
        header.addView(hexLabel);
        card.addView(header);
        TextView hint = label(L.t("Touche une case ci-dessous pour la sélectionner, puis choisis dans le spectre, l’Alpha ou tes dernières couleurs."),
                13, false);
        hint.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                : Color.rgb(170, 180, 190));
        hint.setPadding(0, dp(2), 0, dp(10));
        card.addView(hint);

        card.addView(colorSpectrum(hexLabel),
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));

        // Alpha de la couleur sélectionnée (0 à 100 %, 0 = effacée).
        LinearLayout alphaRow = new LinearLayout(this);
        alphaRow.setOrientation(LinearLayout.HORIZONTAL);
        alphaRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        alphaRow.setPadding(0, dp(10), 0, 0);
        TextView alphaLabel = label("Alpha", 15, true);
        alphaLabel.setPadding(0, 0, dp(10), 0);
        alphaRow.addView(alphaLabel);
        SeekBar alphaBar = new SeekBar(this);
        alphaBar.setMax(100);
        int alphaPct = Math.round(Color.alpha(targetColor(selectedColorKey))
                * 100f / 255f);
        alphaBar.setProgress(Math.max(0, Math.min(100, alphaPct)));
        alphaBar.setProgressTintList(ColorStateList.valueOf(accent()));
        alphaBar.setThumbTintList(ColorStateList.valueOf(accent()));
        alphaBar.setProgressBackgroundTintList(
                ColorStateList.valueOf(Color.rgb(51, 65, 80)));
        alphaBar.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView alphaValue = label(alphaPct + " %", 14, true);
        alphaValue.setPadding(dp(10), 0, 0, 0);
        alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress,
                                                    boolean fromUser) {
                alphaValue.setText(progress + " %");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {
                int alpha = Math.round(bar.getProgress() * 255f / 100f);
                int color = Accent.withAlpha(targetColor(selectedColorKey), alpha);
                postToUi(() -> applyTargetColor(color));
            }
        });
        alphaRow.addView(alphaBar);
        alphaRow.addView(alphaValue);
        card.addView(alphaRow);

        // 5 dernières couleurs utilisées.
        TextView recentTitle = label(L.t("Dernières couleurs"), 15, true);
        recentTitle.setPadding(0, dp(12), 0, dp(6));
        card.addView(recentTitle);
        LinearLayout recentRow = new LinearLayout(this);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        java.util.List<Integer> recent = recentColors();
        for (int i = 0; i < 5; i++) {
            Button b = new Button(this);
            b.setText("");
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    0, dp(44), 1f);
            bp.setMargins(dp(3), dp(2), dp(3), dp(2));
            b.setLayoutParams(bp);
            if (i < recent.size()) {
                final int color = recent.get(i);
                b.setBackground(paveBg(color,
                        color == targetColor(selectedColorKey)));
                b.setContentDescription(Accent.hex(color));
                b.setOnClickListener(v -> applyTargetColor(color, false));
            } else {
                GradientDrawable empty = new GradientDrawable();
                empty.setColor(lightTheme() ? Color.rgb(233, 238, 244)
                        : Color.rgb(28, 36, 46));
                empty.setCornerRadius(dp(9));
                b.setBackground(empty);
                b.setEnabled(false);
            }
            recentRow.addView(b);
        }
        card.addView(recentRow);

        // Cibles (1.0.2) : Accent d'abord, puis les libellés
        // Low / Medium / High (ils ne concernent que les lignes
        // suivantes), texte gradient au-dessus de Batterie, ticker
        // gradient en face de l'intitulé, au-dessus des cases.
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        accentRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        accentRow.setPadding(0, dp(14), 0, dp(4));
        TextView accentLabel = label(L.t("Accent"), 15, true);
        accentLabel.setPadding(0, 0, dp(6), 0);
        accentLabel.setLayoutParams(new LinearLayout.LayoutParams(dp(104),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        accentRow.addView(accentLabel);
        Button accentCase = colorCase("accentColor", L.t("Accent"));
        LinearLayout.LayoutParams accentParams = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        accentParams.setMargins(dp(3), dp(2), dp(3), dp(2));
        accentCase.setLayoutParams(accentParams);
        accentRow.addView(accentCase);
        for (int i = 0; i < 2; i++) {
            android.view.View empty = new android.view.View(this);
            empty.setLayoutParams(new LinearLayout.LayoutParams(
                    0, dp(48), 1f));
            accentRow.addView(empty);
        }
        card.addView(accentRow);

        TextView gradientHint = label(
                L.t("Gradient désactivé : la couleur High s’applique à tous les niveaux."),
                12, false);
        gradientHint.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                : Color.rgb(150, 160, 170));
        gradientHint.setPadding(0, dp(10), 0, dp(2));
        card.addView(gradientHint);
        // 1.3.5 (Vincent) : comportement du dégradé, anneau et
        // arcs continus. Décoché = toutes les couleurs réparties ;
        // coché = seule la couleur de l'état actuel partout.
        addSwitch(card, L.t("Dégradé : couleur de l’état actuel uniquement"),
                "gradientCurrentStateOnly", false);
        TextView gradientStateHint = label(
                L.t("Décoché : toutes les couleurs du dégradé sont réparties sur l’anneau et les arcs continus. Coché : seule la couleur correspondant au niveau actuel (charge ou réception) s’affiche partout."),
                12, false);
        gradientStateHint.setTextColor(lightTheme()
                ? Color.rgb(90, 100, 112) : Color.rgb(150, 160, 170));
        gradientStateHint.setPadding(dp(4), dp(2), dp(4), dp(2));
        card.addView(gradientStateHint);

        LinearLayout colHeader = new LinearLayout(this);
        colHeader.setOrientation(LinearLayout.HORIZONTAL);
        colHeader.setPadding(0, dp(10), 0, dp(2));
        TextView spacer = label("", 12, true);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(104),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        colHeader.addView(spacer);
        for (String col : new String[]{"Low", "Medium", "High"}) {
            TextView colLabel = label(col, 12, true);
            colLabel.setGravity(android.view.Gravity.CENTER);
            colLabel.setSingleLine(true);
            colLabel.setPadding(0, 0, 0, 0);
            colLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            colHeader.addView(colLabel);
        }
        card.addView(colHeader);

        String[][] rows = {
                {L.t("Batterie"), "battery"},
                {"Wi-Fi", "wifi"},
                {L.t("Réseau mobile"), "cellular"},
        };
        for (String[] rowDef : rows) {
            // Intitulé + ticker gradient en face, au-dessus des cases.
            LinearLayout headRow = new LinearLayout(this);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            headRow.setPadding(0, dp(10), 0, 0);
            TextView rowLabel = label(rowDef[0], 15, true);
            rowLabel.setSingleLine(true);
            rowLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            headRow.addView(rowLabel);
            TextView gradientLabel = label(L.t("Gradient"), 13, false);
            gradientLabel.setPadding(0, 0, dp(8), 0);
            headRow.addView(gradientLabel);
            Switch gradient = new Switch(this);
            gradient.setText("");
            gradient.setChecked(Prefs.boolValue(prefs,
                    rowDef[1] + "Gradient", true));
            styleSwitch(gradient);
            gradient.setContentDescription(rowDef[0] + " "
                    + L.t("Gradient"));
            gradient.setOnCheckedChangeListener((button, checked) -> {
                prefs.edit().putBoolean(rowDef[1] + "Gradient", checked)
                        .apply();
                updatePreview();
            });
            headRow.addView(gradient);
            card.addView(headRow);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp(104), dp(2), 0, dp(4));
            for (String suffix : new String[]{"Low", "Mid", "High"}) {
                Button b = colorCase(rowDef[1] + suffix,
                        rowDef[0] + " " + suffix);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                        0, dp(48), 1f);
                bp.setMargins(dp(3), dp(2), dp(3), dp(2));
                b.setLayoutParams(bp);
                row.addView(b);
            }
            card.addView(row);
        }

        // Interface bloc : theme + interface zoom.
        LinearLayout interfaceBloc = newBloc(outerCard, "Interface des réglages", "apparence");
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView themeLabel = label(L.t("Thème"), 15, false);
        themeLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        themeRow.addView(themeLabel);
        themeRow.addView(makeThemeButton());
        interfaceBloc.addView(themeRow);
        TextView themeHint = label(L.t("Touche le disque pour passer de clair à sombre, puis système."), 12, false);
        themeHint.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                : Color.rgb(150, 160, 170));
        themeHint.setPadding(0, dp(4), 0, 0);
        interfaceBloc.addView(themeHint);

        LinearLayout zoomCase = buildSlider(L.t("Zoom de l’interface"), "uiZoom",
                850, 1100, 925, " %", false, this::applyUiZoom,
                L.t("Réglages seuls, aperçus compris · Monocle/Board inchangés"));
        LinearLayout.LayoutParams zoomParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        zoomParams.setMargins(dp(4), dp(14), dp(4), 0);
        interfaceBloc.addView(zoomCase, zoomParams);
    }

    /** Recreates the settings at the stored zoom, same section and
     *  scroll. Deferred outside touch dispatch, like accent rebuilds. */
    private void applyUiZoom() {
        final int y = mainScroll != null ? mainScroll.getScrollY() : 0;
        prefs.edit().putInt("uiZoomScrollY", y).apply();
        postToUi(() -> {
            if (!isFinishing() && !isDestroyed()) recreate();
        });
    }


    /** Infos système de l'appli: là où Android laisse révoquer. */
    private void openAppDetails() {
        try {
            startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {}
    }

    /** Une case par autorisation (1.9.7): nom, rôle, état, et
     *  bouton Autoriser si manquante / Révoquer (réglages
     *  système) si accordée. informative=true pour les
     *  autorisations normales non révocables séparément. */
    private void addPermissionRow(LinearLayout parent, String title,
                                  String role, boolean granted,
                                  Runnable action) {
        addPermissionRow(parent, title, role, granted, action, false);
    }

    private void addPermissionRow(LinearLayout parent, String title,
                                  String role, boolean granted,
                                  Runnable action,
                                  boolean informative) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lightTheme() ? Color.rgb(243, 246, 250)
                : Color.rgb(28, 36, 46));
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), lightTheme() ? Color.rgb(214, 222, 231)
                : Color.rgb(42, 52, 64));
        row.setBackground(bg);
        row.setPadding(dp(14), dp(10), dp(14), dp(12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        parent.addView(row, params);
        TextView name = label(title, 16, true);
        name.setPadding(0, 0, 0, 0);
        row.addView(name);
        TextView state = label(granted
                ? L.t("● Autorisée") : L.t("○ Non autorisée"), 13, true);
        state.setTextColor(granted
                ? Color.rgb(46, 160, 90)
                : Color.rgb(217, 164, 32));
        state.setPadding(0, dp(2), 0, 0);
        row.addView(state);
        TextView desc = label(role, 13, false);
        desc.setTextColor(lightTheme()
                ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
        desc.setPadding(0, dp(4), 0, 0);
        row.addView(desc);
        Button button = new Button(this);
        button.setText(informative
                ? L.t("Voir dans les réglages système")
                : granted ? L.t("Révoquer (réglages système)")
                : L.t("Autoriser"));
        styleButton(button, !granted && !informative);
        button.setOnClickListener(v -> action.run());
        row.addView(button);
    }

    private void styleButton(Button button, boolean primary) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? accent() : lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
        bg.setCornerRadius(dp(16));
        if (!primary) bg.setStroke(dp(1), Color.rgb(52, 64, 78));
        button.setBackground(bg);
        button.setTextColor(primary ? Accent.onAccent(accent())
                : lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        button.setAllCaps(false);
        button.setPadding(dp(16), dp(13), dp(16), dp(13));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        button.setLayoutParams(params);
    }

    private Switch addSwitch(LinearLayout root, String text, String key, boolean def) {
        Switch sw = new Switch(this);
        sw.setText(L.t(text));
        sw.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        sw.setTextSize(16);
        sw.setChecked(Prefs.boolValue(prefs, key, def));
        sw.setPadding(0, dp(8), 0, dp(8));
        styleSwitch(sw);
        sw.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            updatePreview();
        });
        root.addView(sw);
        return sw;
    }

    // Segmented choice button: a wide rounded rectangle (not a circle),
    // one line that auto-shrinks instead of wrapping or truncating, and a
    // layout weight following the label length so long labels get room.
    private Button choiceButton(String text) {
        Button b = smallButton(text);
        b.setTextSize(14);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                0, dp(44), Math.max(3f, text.length() + 2f));
        bp.setMargins(dp(3), dp(6), dp(3), dp(2));
        b.setLayoutParams(bp);
        return b;
    }

    private void styleChoiceButton(Button b, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(selected ? accent()
                : lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
        // Squarer than before: 10 dp corners on a 44 dp tall rectangle,
        // no more round pastilles squeezing the label.
        bg.setCornerRadius(dp(10));
        if (!selected) bg.setStroke(dp(1),
                lightTheme() ? Color.rgb(203, 213, 225) : Color.rgb(52, 64, 78));
        b.setBackground(bg);
        b.setTextColor(selected ? Accent.onAccent(accent())
                : lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        b.setTypeface(selected ? android.graphics.Typeface.DEFAULT_BOLD
                : android.graphics.Typeface.DEFAULT);
    }

    // Segmented choice row (position, click action…), same styling as the
    // weather refresh interval selector.
    private void addChoiceRow(LinearLayout root, String text, String key, int def,
                              String[] labels) {
        TextView label = label(text, 15, false);
        label.setPadding(0, dp(10), 0, 0);
        root.addView(label);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        java.util.List<Button> buttons = new java.util.ArrayList<>();
        Runnable style = () -> {
            int current = Prefs.intValue(prefs, key, def);
            for (int i = 0; i < buttons.size(); i++) {
                styleChoiceButton(buttons.get(i), i == current);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int value = i;
            Button b = choiceButton(labels[i]);
            b.setOnClickListener(v -> {
                prefs.edit().putInt(key, value).apply();
                style.run();
                updatePreview();
            });
            buttons.add(b);
            row.addView(b);
        }
        style.run();
        root.addView(row);
    }

    private String avatarAppLabel() {
        String pkg = Prefs.stringValue(prefs, "avatarApp", "");
        if (pkg == null || pkg.isEmpty()) return "aucune";
        try {
            return String.valueOf(getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return "introuvable";
        }
    }

    /** Single-app chooser for the orb click, same searchable
     *  launcher list as the Favorites selector. */
    private void showAvatarAppChooser() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText search = new EditText(this);
        search.setHint(L.t("Filtrer les applications…"));
        search.setSingleLine(true);
        content.addView(search);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        content.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L.t("Appli au clic sur l’orbe"))
                .setView(content)
                .setNegativeButton(L.t("Annuler"), null)
                .create();
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            list.removeAllViews();
            String query = search.getText().toString().trim()
                    .toLowerCase(L.locale());
            Intent mainIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.List<android.content.pm.ResolveInfo> apps =
                    getPackageManager().queryIntentActivities(mainIntent, 0);
            apps.sort((a, b) -> String.valueOf(a.loadLabel(getPackageManager()))
                    .compareToIgnoreCase(String.valueOf(b.loadLabel(getPackageManager()))));
            String current = Prefs.stringValue(prefs, "avatarApp", "");
            int shown = 0;
            for (android.content.pm.ResolveInfo info : apps) {
                String pkg = info.activityInfo.packageName;
                String name = String.valueOf(info.loadLabel(getPackageManager()));
                if (!query.isEmpty()
                        && !name.toLowerCase(L.locale()).contains(query)) continue;
                Button choice = smallButton(
                        (pkg.equals(current) ? "✓  " : "") + name);
                choice.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
                choice.setOnClickListener(v -> {
                    prefs.edit().putString("avatarApp", pkg)
                            .putInt("avatarClick", 1).apply();
                    dialog.dismiss();
                    rebuildUiPreservingScroll();
                });
                list.addView(choice);
                if (++shown >= 80) break;
            }
            if (shown == 0) list.addView(label(L.t("Aucune application trouvée."), 14, false));
        };
        build[0].run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                build[0].run();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        dialog.show();
    }

    // Vertical choice list (proposition A, bêta 1.4.3; restyled 1.5.0):
    // grey rectangles exactly like the Monocle/Board item rows of
    // Vincent's screenshot — same light grey fill, fine border, 12 dp
    // corners — title + description on the left, square control on the
    // right where the eye button sits on item rows, radio in the accent.
    // Selected: tinted background + accent border, dynamic with accent.
    private void addChoiceList(LinearLayout root, String text, String key, int def,
                               String[] titles, String[] descriptions) {
        addChoiceList(root, text, key, def, titles, descriptions, null);
    }

    private void addChoiceList(LinearLayout root, String text, String key, int def,
                               String[] titles, String[] descriptions,
                               Runnable onSelect) {
        TextView label = label(text, 15, false);
        label.setPadding(0, dp(10), 0, dp(2));
        root.addView(label);
        java.util.List<LinearLayout> rows = new java.util.ArrayList<>();
        java.util.List<android.widget.RadioButton> radios = new java.util.ArrayList<>();
        java.util.List<android.widget.FrameLayout> controls = new java.util.ArrayList<>();
        Runnable style = () -> {
            int current = Prefs.intValue(prefs, key, def);
            for (int i = 0; i < rows.size(); i++) {
                boolean selected = i == current;
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(selected ? Accent.tintBg(accent(), lightTheme())
                        : lightTheme() ? Color.rgb(233, 238, 244)
                        : Color.rgb(28, 36, 46));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(selected ? 2 : 1), selected ? accent()
                        : lightTheme() ? Color.rgb(205, 214, 224)
                        : Color.rgb(42, 52, 64));
                rows.get(i).setBackground(bg);
                // Square control, same fill/radius as the eye button.
                GradientDrawable controlBg = new GradientDrawable();
                controlBg.setColor(lightTheme() ? Color.rgb(218, 226, 234)
                        : Color.rgb(36, 46, 58));
                controlBg.setCornerRadius(dp(9));
                controls.get(i).setBackground(controlBg);
                radios.get(i).setButtonTintList(new ColorStateList(
                        new int[][]{
                                new int[]{android.R.attr.state_checked},
                                new int[]{}},
                        new int[]{accent(), lightTheme()
                                ? Color.rgb(92, 104, 118)
                                : Color.rgb(57, 69, 83)}));
                radios.get(i).setChecked(selected);
            }
        };
        for (int i = 0; i < titles.length; i++) {
            final int value = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, dp(3), 0, dp(3));
            row.setLayoutParams(rowParams);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView title = label(titles[i], 15, true);
            title.setPadding(0, 0, 0, 0);
            texts.addView(title);
            TextView description = label(descriptions[i], 13, false);
            description.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                    : Color.rgb(170, 180, 190));
            description.setPadding(0, dp(1), 0, 0);
            texts.addView(description);
            row.addView(texts);
            android.widget.FrameLayout control = new android.widget.FrameLayout(this);
            android.widget.RadioButton radio = new android.widget.RadioButton(this);
            radio.setClickable(false);
            radio.setFocusable(false);
            control.addView(radio, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.CENTER));
            LinearLayout.LayoutParams controlParams =
                    new LinearLayout.LayoutParams(dp(44), dp(40));
            controlParams.setMargins(dp(2), 0, dp(2), 0);
            row.addView(control, controlParams);
            row.setOnClickListener(v -> {
                prefs.edit().putInt(key, value).apply();
                style.run();
                updatePreview();
                if (onSelect != null) onSelect.run();
            });
            rows.add(row);
            radios.add(radio);
            controls.add(control);
            root.addView(row);
        }
        style.run();
    }

    private void addSlider(LinearLayout root, String text, String key,
                           int min, int max, int def, String unit) {
        addSlider(root, text, key, min, max, def, unit, null);
    }

    private void addSlider(LinearLayout root, String text, String key,
                           int min, int max, int def, String unit, String hint) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(4), dp(8), dp(4), 0);
        root.addView(buildSlider(text, key, min, max, def, unit, false, null, hint),
                params);
    }

    /** Recessed value case (1.9.1): a very slightly darker well,
     *  top inner shade and bottom catch-light, so every tappable
     *  manual value reads as an inset field rather than plain text.
     *  Pressed state darkens a touch more. Same treatment for full
     *  and mini sliders, in both themes. */
    private android.graphics.drawable.Drawable valueInsetBackground() {
        java.util.function.Function<Boolean, android.graphics.drawable.LayerDrawable> make =
                pressed -> {
                    GradientDrawable well = new GradientDrawable();
                    well.setColor(pressed
                            ? (lightTheme() ? Color.rgb(222, 229, 237)
                                    : Color.rgb(8, 12, 18))
                            : (lightTheme() ? Color.rgb(235, 240, 245)
                                    : Color.rgb(12, 17, 24)));
                    well.setCornerRadius(dp(9));
                    well.setStroke(dp(1), lightTheme()
                            ? Color.rgb(203, 213, 225)
                            : Color.rgb(38, 48, 60));
                    GradientDrawable shade = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{Color.argb(lightTheme() ? 34 : 72, 0, 0, 0),
                                    Color.TRANSPARENT});
                    shade.setCornerRadius(dp(9));
                    GradientDrawable light = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{Color.TRANSPARENT,
                                    Color.argb(lightTheme() ? 70 : 24,
                                            255, 255, 255)});
                    light.setCornerRadius(dp(9));
                    android.graphics.drawable.LayerDrawable layers =
                            new android.graphics.drawable.LayerDrawable(
                                    new android.graphics.drawable.Drawable[]{
                                            well, shade, light});
                    layers.setLayerInset(1, dp(1), dp(1), dp(1), dp(5));
                    layers.setLayerInset(2, dp(1), dp(5), dp(1), dp(1));
                    return layers;
                };
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, make.apply(true));
        states.addState(new int[]{}, make.apply(false));
        return states;
    }

    // One slider component, one grammar (bêta 1.5.5, mockup validated
    // by Vincent): every slider lives in a case. Full width for main
    // or odd-alone settings (discreet label left, big value right,
    // track below, optional hint inside the case); half width in
    // coherent pairs for fine settings (label above big value).
    // Every slider moves in 0.1 steps, whatever it adjusts, and its
    // value stays tappable for exact typing.
    private LinearLayout buildSlider(String text, String key,
                                     int min, int max, int def, String unit, boolean mini) {
        return buildSlider(text, key, min, max, def, unit, mini, null, null);
    }

    private LinearLayout buildSlider(String text, String key,
                                     int min, int max, int def, String unit, boolean mini,
                                     Runnable onCommit, String hint) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable caseBg = new GradientDrawable();
        caseBg.setColor(lightTheme() ? Color.WHITE : Color.rgb(19, 25, 33));
        caseBg.setCornerRadius(dp(14));
        caseBg.setStroke(dp(1), lightTheme() ? Color.rgb(214, 222, 231)
                : Color.rgb(42, 52, 64));
        box.setBackground(caseBg);
        box.setPadding(dp(12), dp(8), dp(12), dp(6));
        float stored = Prefs.floatValue(prefs, key, def / 10f);
        int initial = Math.round(stored * 10);
        TextView nameLabel = null;
        TextView valueLabel = new TextView(this);
        if (mini) {
            nameLabel = new TextView(this);
            nameLabel.setText(L.t(text));
            nameLabel.setTextSize(12);
            nameLabel.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                    : Color.rgb(170, 180, 190));
            // Never truncated: wraps on two lines and auto-shrinks with
            // the system font scale instead of ellipsising.
            nameLabel.setSingleLine(false);
            nameLabel.setMaxLines(2);
            nameLabel.setEllipsize(null);
            nameLabel.setLineSpacing(0, 0.95f);
            nameLabel.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
            box.addView(nameLabel);
            valueLabel.setTextSize(20);
            valueLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            valueLabel.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
            valueLabel.setPadding(dp(8), dp(2), dp(8), dp(3));
            valueLabel.setMinWidth(dp(86));
            valueLabel.setGravity(android.view.Gravity.CENTER);
        } else {
            nameLabel = new TextView(this);
            nameLabel.setText(L.t(text));
            nameLabel.setTextSize(14);
            nameLabel.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                    : Color.rgb(170, 180, 190));
            nameLabel.setSingleLine(true);
            nameLabel.setEllipsize(null);
            nameLabel.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
            valueLabel.setTextSize(20);
            valueLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            valueLabel.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
            valueLabel.setPadding(dp(10), dp(2), dp(10), dp(3));
            valueLabel.setMinWidth(dp(92));
            valueLabel.setGravity(android.view.Gravity.CENTER);
        }
        Runnable updateLabel = () -> {
            float value = Prefs.floatValue(prefs, key, def / 10f);
            valueLabel.setText(unit.contains("ms") ? String.format(L.locale(), "%.0f%s", value, unit) : String.format(L.locale(), "%.1f%s", value, unit));
        };
        updateLabel.run();
        if (mini) {
            box.addView(valueLabel);
        } else {
            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(android.view.Gravity.CENTER_VERTICAL);
            header.addView(nameLabel, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            header.addView(valueLabel);
            box.addView(header);
        }
        SeekBar bar = new SeekBar(this);
        bar.setProgressTintList(ColorStateList.valueOf(accent()));
        bar.setThumbTintList(ColorStateList.valueOf(accentText()));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(lightTheme() ? Color.rgb(203, 213, 225) : Color.rgb(51, 65, 80)));
        bar.setMin(0);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, initial - min)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int raw = min + progress;
                prefs.edit().putFloat(key, raw / 10f).apply();
                updateLabel.run();
                updatePreview();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (onCommit != null) onCommit.run();
            }
        });
        box.addView(bar);
        if (hint != null) {
            TextView hintLabel = new TextView(this);
            hintLabel.setText(L.t(hint));
            hintLabel.setTextSize(12);
            hintLabel.setTextColor(lightTheme() ? Color.rgb(90, 100, 112)
                    : Color.rgb(150, 160, 170));
            hintLabel.setPadding(0, dp(1), 0, dp(2));
            box.addView(hintLabel);
        }
        // Tap the value to type it exactly, e.g. 3,7.
        android.view.View.OnClickListener editValue = v -> {
            EditText input = new EditText(this);
            input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
            input.setText(String.format(L.locale(), "%.1f", Prefs.floatValue(prefs, key, def / 10f)));
            input.selectAll();
            new AlertDialog.Builder(this)
                    .setTitle(L.t(text))
                    .setMessage(String.format(L.locale(), L.t("Valeur entre %.1f et %.1f%s"),
                            min / 10f, max / 10f, unit))
                    .setView(input)
                    .setPositiveButton("OK", (dialog, which) -> {
                        try {
                            float value = Float.parseFloat(
                                    input.getText().toString().trim().replace(',', '.'));
                            int raw = Math.max(min, Math.min(max, Math.round(value * 10)));
                            prefs.edit().putFloat(key, raw / 10f).apply();
                            bar.setProgress(raw - min);
                            updateLabel.run();
                            updatePreview();
                            if (onCommit != null) onCommit.run();
                        } catch (NumberFormatException ignored) {
                            Toast.makeText(this, L.t("Valeur illisible"), Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton(L.t("Annuler"), null)
                    .show();
        };
        valueLabel.setBackground(valueInsetBackground());
        valueLabel.setClickable(true);
        valueLabel.setFocusable(true);
        valueLabel.setContentDescription(L.t("Modifier la valeur : ") + text);
        valueLabel.setOnClickListener(editValue);
        return box;
    }

    private static final String[] ELEMENT_NAMES = {"Wi-Fi", "Réseau", "Heure", "Batterie",
            "Date", "Jour", "Son", "Mode", "Météo"};
    private static final String[] SHOW_KEYS = {"showWifi", "showCellular", "showTime",
            "showPercent", "showDate", "showWeekday", "showSound", "showMode", "showWeather"};
    private static final String[] SIDE_KEYS = {"wifiRight", "cellularRight", "timeRight",
            "batteryRight", "dateRight", "weekdayRight", "soundRight", "modeRight", "weatherRight"};
    private static final boolean[] SIDE_DEFAULTS = {false, true, false, true, false, false, false, true, true};

    private java.util.List<Integer> sideElements(boolean right) {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (int id = 0; id < 9; id++) {
            if (Prefs.boolValue(prefs, SIDE_KEYS[id], SIDE_DEFAULTS[id]) == right) ids.add(id);
        }
        ids.sort((x, y) -> Integer.compare(Prefs.intValue(prefs, "order" + x, x), Prefs.intValue(prefs, "order" + y, y)));
        return ids;
    }

    /** Display sequence: left side exterior->centre, -1 = camera, right centre->exterior. */
    private java.util.List<Integer> displaySequence() {
        java.util.List<Integer> left = sideElements(false);
        java.util.Collections.reverse(left);
        java.util.List<Integer> seq = new java.util.ArrayList<>(left);
        seq.add(-1);
        seq.addAll(sideElements(true));
        return seq;
    }

    private void applySequence(java.util.List<Integer> seq) {
        int separator = seq.indexOf(-1);
        SharedPreferences.Editor editor = prefs.edit();
        int order = 0;
        // Left items: centre (just above separator) gets the smallest order.
        for (int i = separator - 1; i >= 0; i--) {
            editor.putBoolean(SIDE_KEYS[seq.get(i)], false);
            editor.putInt("order" + seq.get(i), order++);
        }
        for (int i = separator + 1; i < seq.size(); i++) {
            editor.putBoolean(SIDE_KEYS[seq.get(i)], true);
            editor.putInt("order" + seq.get(i), order++);
        }
        editor.apply();
    }

    private void addElementRows(LinearLayout card) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        card.addView(list);
        buildList(list);
    }

    private TextView siloCaption(String text) {
        TextView t = label(text, 11, true);
        t.setTextColor(accent());
        t.setLetterSpacing(0.12f);
        t.setPadding(dp(6), dp(8), 0, dp(2));
        return t;
    }

    private void buildList(LinearLayout list) {
        list.removeAllViews();
        boolean captionLeft = false, captionRight = false;
        for (int element : displaySequence()) {
            if (element != -1 && !captionLeft && !captionRight) {
                list.addView(siloCaption(L.t("CÔTÉ GAUCHE")));
                captionLeft = true;
            }
            if (element == -1) {
                list.addView(siloCaption(L.t("CAMÉRA — FIXE, NON DÉPLAÇABLE")));
                captionRight = true;
            } else if (captionRight && captionLeft) {
                list.addView(siloCaption(L.t("CÔTÉ DROIT")));
                captionLeft = false;
            }
            if (element == -1) {
                // Camera silo (1.7.12): the battery ring lives here,
                // fixed on the camera, eye to show/hide, not draggable.
                boolean ringShown = Prefs.boolValue(prefs, "showRing", true);
                LinearLayout cameraRow = new LinearLayout(this);
                cameraRow.setOrientation(LinearLayout.HORIZONTAL);
                cameraRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
                GradientDrawable camBg = new GradientDrawable();
                camBg.setColor(lightTheme() ? Color.rgb(224, 242, 240) : Color.rgb(18, 42, 42));
                camBg.setCornerRadius(dp(12));
                camBg.setStroke(dp(2), accent());
                cameraRow.setBackground(camBg);
                cameraRow.setAlpha(ringShown ? 1f : 0.45f);
                cameraRow.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams camParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
                camParams.setMargins(0, dp(12), 0, dp(12)); // silo isolé (1.7.14)
                cameraRow.setLayoutParams(camParams);
                TextView camName = label(L.t("◎  Anneau batterie — caméra"), 15, true);
                camName.setTextColor(accent());
                camName.setLayoutParams(new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                cameraRow.addView(camName);
                Button camEye = smallButton(ringShown ? "👁" : "—");
                camEye.setOnClickListener(v -> {
                    prefs.edit().putBoolean("showRing", !ringShown).apply();
                    list.post(() -> {
                        buildList(list);
                        updatePreview();
                    });
                });
                cameraRow.addView(camEye);
                list.addView(cameraRow);
            } else {
                list.addView(elementRow(list, element));
            }
        }
    }

    private LinearLayout elementRow(LinearLayout list, int element) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        boolean shown = Prefs.boolValue(prefs, SHOW_KEYS[element], true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), lightTheme() ? Color.rgb(205, 214, 224) : Color.rgb(42, 52, 64));
        row.setBackground(bg);
        row.setAlpha(shown ? 1f : 0.45f);
        row.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        rowParams.setMargins(0, dp(3), 0, dp(3));
        row.setLayoutParams(rowParams);

        TextView handle = label("⠿", 20, false);
        handle.setPadding(dp(4), 0, dp(10), 0);
        handle.setOnTouchListener(handleListener(list, element, row));
        row.addView(handle);
        row.setOnTouchListener(handleListener(list, element, row));

        TextView name = label(ELEMENT_NAMES[element], 15, true);
        name.setPadding(0, 0, 0, 0);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(name);

        Button eye = smallButton(shown ? "👁" : "—");
        eye.setOnClickListener(v -> {
            prefs.edit().putBoolean(SHOW_KEYS[element], !shown).apply();
            list.post(() -> {
                buildList(list);
                updatePreview();
            });
        });
        row.addView(eye);
        return row;
    }

    private android.view.View.OnTouchListener handleListener(
            LinearLayout list, int element, LinearLayout row) {
        return new android.view.View.OnTouchListener() {
            private float downY;
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent event) {
                switch (event.getAction()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downY = event.getRawY();
                        android.view.ViewParent parent = v.getParent();
                        while (parent != null) {
                            parent.requestDisallowInterceptTouchEvent(true);
                            parent = parent.getParent();
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        row.setTranslationY(event.getRawY() - downY);
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        int steps = Math.round((event.getRawY() - downY) / dp(58));
                        row.setTranslationY(0);
                        if (steps != 0) {
                            java.util.List<Integer> seq = displaySequence();
                            int index = seq.indexOf(element);
                            int target = Math.max(0, Math.min(seq.size() - 1, index + steps));
                            seq.remove(index);
                            seq.add(target, element);
                            applySequence(seq);
                        }
                        list.post(() -> {
                            buildList(list);
                            updatePreview();
                        });
                        return true;
                    default:
                        return false;
                }
            }
        };
    }

    // Indexed by item id; id 3 (Réglages, gear since 1.6.5),
    // 4 (Date) and 7 (removed) are unused tile slots.
    // 9 tiles in both modes since 1.9.2 (Date included in
    // Heritage); Réglages is out of the order and the counter.
    // Heritage lines are explicit (briefRowOf<id>, capacities
    // 3-2-5); Orbital places/visibility are stored separately,
    // so editing one presentation never reshuffles the other.
    private static final int[] ORBITAL_IDS = RingController.ORBITAL_IDS.clone();

    private int defaultMenuOrder(int id) {
        return RingController.menuOrderValue(prefs, id, orbitalStyle());
    }

    /** All 9 items in shared-list order for the current mode. */
    private java.util.List<Integer> menuSequence() {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (int id : ORBITAL_IDS) ids.add(id);
        ids.sort((x, y) -> Integer.compare(defaultMenuOrder(x), defaultMenuOrder(y)));
        return ids;
    }

    private boolean menuShown(int id) {
        return Prefs.boolValue(prefs, "menuShow" + id, true);
    }

    /** Visible items of a Heritage line, optionally ignoring one
     *  (the dragged item does not count against its own line). */
    private int heritageVisibleCount(int row, int excludeId) {
        int n = 0;
        for (int id : RingController.heritageLineIds(prefs, row, false)) {
            if (id != excludeId) n++;
        }
        return n;
    }

    private int briefActiveCount() {
        int n = 0;
        if (orbitalStyle()) {
            int[] slots = RingController.orbitalSlots(prefs);
            boolean[] slotShow = RingController.orbitalSlotShow(prefs);
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] >= 0 && slotShow[i]) n++;
            }
            return n;
        }
        if (scrollingStyle()) {
            int[] order = RingController.scrollingOrder(prefs);
            boolean[] show = RingController.scrollingShow(prefs);
            for (int i = 0; i < order.length; i++) {
                if (order[i] >= 0 && show[i]) n++;
            }
            return n;
        }
        for (int id : ORBITAL_IDS) if (menuShown(id)) n++;
        return n;
    }

    private void updateBriefPlacesCounter() {
        if (briefPlacesCounter == null) return;
        if (scrollingStyle()) {
            int active = briefActiveCount();
            briefPlacesCounter.setText(active + L.t(" / 9 planètes · boucle, voisins au choix"));
            briefPlacesCounter.setTextColor(lightTheme()
                    ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
            return;
        }
        if (orbitalStyle()) {
            int active = briefActiveCount();
            briefPlacesCounter.setText(active + L.t(" / 9 lieux · 1 orbe · 2 haut · 4 bas · 2 filins"));
            briefPlacesCounter.setTextColor(lightTheme()
                    ? Color.rgb(70, 82, 96) : Color.rgb(170, 180, 190));
            return;
        }
        StringBuilder text = new StringBuilder();
        boolean overflow = false;
        for (int row = 0; row < 3; row++) {
            int n = heritageVisibleCount(row, -1);
            if (n > RingController.BRIEF_ROW_MAX[row]) overflow = true;
            if (row > 0) text.append(" · ");
            text.append(L.t("Ligne ")).append(row + 1).append(" ")
                    .append(n).append("/")
                    .append(RingController.BRIEF_ROW_MAX[row]);
        }
        if (overflow) text.append(L.t(" · ligne pleine à corriger"));
        briefPlacesCounter.setTextColor(overflow
                ? Color.rgb(217, 164, 32)
                : lightTheme() ? Color.rgb(70, 82, 96)
                        : Color.rgb(170, 180, 190));
        briefPlacesCounter.setText(text.toString());
    }

    /** Heritage / Orbital presentation switch (1.7.0), at the top of
     *  the Tuiles bloc. Heritage (lines) is the default; Orbital is
     *  optional. Heritage order and Orbital places are separate
     *  stored models underneath. */
    private void addBriefStyleRow(LinearLayout root) {
        TextView styleLabel = label(L.t("Présentation du Board"), 15, true);
        styleLabel.setPadding(dp(4), dp(6), 0, 0);
        root.addView(styleLabel);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"Heritage", "Orbital", L.t("Défilant")};
        java.util.List<Button> buttons = new java.util.ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int value = i;
            Button b = choiceButton(labels[i]);
            styleChoiceButton(b, briefStyle() == value);
            b.setOnClickListener(v -> {
                if (briefStyle() == value) return;
                prefs.edit().putInt("briefStyle", value).apply();
                rebuildUiPreservingScroll();
            });
            buttons.add(b);
            line.addView(b);
        }
        root.addView(line);
        TextView sub = label(briefStyle() == 2
                ? L.t("Défilant · une planète au premier plan, glisser pour défiler")
                : orbitalStyle()
                ? L.t("Orbital · orbe, satellites et filins-infos")
                : L.t("Heritage · lignes actuelles"), 12, false);
        sub.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                : Color.rgb(170, 180, 190));
        sub.setPadding(dp(4), 0, 0, dp(6));
        root.addView(sub);
        if (briefStyle() == 2) {
            // Main planet side (1.2.6): left (default) or right,
            // whole scene mirrored, brightness arc included.
            TextView sideLabel = label(L.t("Planète principale"), 15, true);
            sideLabel.setPadding(dp(4), dp(6), 0, 0);
            root.addView(sideLabel);
            LinearLayout sideLine = new LinearLayout(this);
            sideLine.setOrientation(LinearLayout.HORIZONTAL);
            boolean mirror = Prefs.boolValue(prefs, "scrollingMirror", false);
            String[] sideLabels = {L.t("À gauche"), L.t("À droite")};
            for (int i = 0; i < sideLabels.length; i++) {
                final boolean value = i == 1;
                Button b = choiceButton(sideLabels[i]);
                styleChoiceButton(b, mirror == value);
                b.setOnClickListener(v -> {
                    if (Prefs.boolValue(prefs, "scrollingMirror", false)
                            == value) return;
                    prefs.edit().putBoolean("scrollingMirror", value).apply();
                    rebuildUiPreservingScroll();
                });
                sideLine.addView(b);
            }
            root.addView(sideLine);
        }
    }

    private void addMenuRows(LinearLayout card) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        briefMenuList = list;
        card.addView(list);
        buildMenuList(list);
    }

    private TextView briefSeparator(String text, boolean warning) {
        TextView sep = label(text, 12, true);
        sep.setTextColor(warning ? Color.rgb(217, 164, 32)
                : lightTheme() ? Color.rgb(100, 114, 130)
                : Color.rgb(140, 152, 166));
        sep.setPadding(dp(4), dp(10), 0, dp(2));
        return sep;
    }


    /** Orbital explicit places (1.8.1, eye in place since the
     *  next beta): each zone shows its numbered slots, a slot may
     *  stay "Vide" (drag swap with an empty slot), the eye toggles
     *  visible/hidden IN PLACE — the item keeps its slot, greyed
     *  when hidden, one tap brings it back. No Masqués section.
     *  Nothing reshuffles the other zones; Heritage untouched. */

    /** Visual lift for a dragged row WITHOUT reordering child
     *  views: elevation/translationZ raise it in Z only. Never
     *  bringToFront() in a vertical list — that physically moves
     *  the row to the end of the list (the Masqués zone), so a
     *  mere touch made the item "invisible" (1.9.2 bug). */
    private void setDragLift(android.view.View row, boolean lifted) {
        row.setElevation(lifted ? dp(10) : 0f);
        row.setTranslationZ(lifted ? dp(10) : 0f);
        float scale = lifted ? 1.015f : 1f;
        row.setScaleX(scale);
        row.setScaleY(scale);
    }

    /** Frozen Heritage geometry at pickup: separator tops and
     *  row centres/sections as they were before the drag, so the
     *  drop target never depends on live layout mid-gesture. */
    private static class HeritageDragGeometry {
        final float[] separatorTops = new float[4];
        final java.util.List<Integer> rowElements =
                new java.util.ArrayList<>();
        final java.util.List<Integer> rowSections =
                new java.util.ArrayList<>();
        final java.util.List<Float> rowCentres =
                new java.util.ArrayList<>();
    }

    private HeritageDragGeometry freezeHeritageGeometry(
            LinearLayout list) {
        HeritageDragGeometry geometry = new HeritageDragGeometry();
        java.util.Arrays.fill(geometry.separatorTops, Float.MAX_VALUE);
        int section = 0;
        for (int i = 0; i < list.getChildCount(); i++) {
            android.view.View child = list.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof String
                    && ((String) tag).startsWith("sep")) {
                section = Character.getNumericValue(
                        ((String) tag).charAt(3));
                if (section >= 0 && section < 4) {
                    geometry.separatorTops[section] = child.getTop();
                }
            } else if (tag instanceof Integer) {
                geometry.rowElements.add((Integer) tag);
                geometry.rowSections.add(section);
                geometry.rowCentres.add(
                        child.getTop() + child.getHeight() / 2f);
            }
        }
        return geometry;
    }

    /** Frozen Orbital row centres at pickup, indexed by place. */
    private float[] freezeOrbitalCentres(LinearLayout list, int places) {
        float[] centres = new float[places];
        java.util.Arrays.fill(centres, Float.MAX_VALUE);
        for (int i = 0; i < list.getChildCount(); i++) {
            android.view.View child = list.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof Integer) {
                int place = (Integer) tag;
                if (place >= 0 && place < places) {
                    centres[place] =
                            child.getTop() + child.getHeight() / 2f;
                }
            }
        }
        return centres;
    }

    private void buildOrbitalMenuList(LinearLayout list) {
        list.setClipChildren(false);
        list.removeAllViews();
        final int[] slots = RingController.orbitalSlots(prefs);
        final boolean[] slotShow = RingController.orbitalSlotShow(prefs);
        String[] zoneNames = {L.t("Orbe · 1 place"), L.t("Satellites haut · 2 places"),
                L.t("Satellites bas · 4 places"), L.t("Filins-infos · 2 places")};
        int[] zoneStarts = {0, 1, 3, 7};
        final int rowCount = OrbitalBriefView.PLACES;
        for (int place = 0; place < rowCount; place++) {
            final int element = slots[place];
            final boolean shown = slotShow[place];
            for (int z = 0; z < zoneStarts.length; z++) {
                if (place == zoneStarts[z]) {
                    list.addView(briefSeparator(zoneNames[z], false));
                }
            }
            boolean empty = element < 0;
            LinearLayout row = new LinearLayout(this);
            row.setTag(place);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(place == 0 ? 2 : 1),
                    place == 0 ? accent()
                    : lightTheme() ? Color.rgb(205, 214, 224) : Color.rgb(42, 52, 64));
            row.setBackground(bg);
            row.setAlpha(empty ? 0.55f : shown ? 1f : 0.45f);
            row.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
            rowParams.setMargins(0, dp(3), 0, dp(3));
            row.setLayoutParams(rowParams);
            TextView handle = label("⠿", 20, false);
            handle.setPadding(dp(4), 0, dp(10), 0);
            final int fromRow = place;
            handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                private float downY;
                private float[] centres;
                private float restingAlpha;
                @Override public boolean onTouch(android.view.View v,
                        android.view.MotionEvent event) {
                    switch (event.getAction()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            downY = event.getRawY();
                            // Freeze geometry, lift in Z only:
                            // child order never changes mid-drag.
                            centres = freezeOrbitalCentres(list, rowCount);
                            restingAlpha = row.getAlpha();
                            row.setAlpha(Math.max(restingAlpha, 0.95f));
                            setDragLift(row, true);
                            android.view.ViewParent parent = v.getParent();
                            while (parent != null) {
                                parent.requestDisallowInterceptTouchEvent(true);
                                parent = parent.getParent();
                            }
                            return true;
                        case android.view.MotionEvent.ACTION_MOVE:
                            row.setTranslationY(event.getRawY() - downY);
                            return true;
                        case android.view.MotionEvent.ACTION_UP:
                        case android.view.MotionEvent.ACTION_CANCEL: {
                            float dy = event.getRawY() - downY;
                            float centre = row.getTop()
                                    + row.getHeight() / 2f
                                    + row.getTranslationY();
                            row.setTranslationY(0);
                            row.setAlpha(restingAlpha);
                            setDragLift(row, false);
                            // Cancel (or a mere touch) changes
                            // nothing: no write, no rebuild.
                            if (event.getAction()
                                    != android.view.MotionEvent.ACTION_UP
                                    || Math.abs(dy) < dp(4)) {
                                return true;
                            }
                            int target = fromRow;
                            float best = Float.MAX_VALUE;
                            if (centres != null) {
                                for (int i = 0; i < centres.length; i++) {
                                    float distance =
                                            Math.abs(centre - centres[i]);
                                    if (distance < best) {
                                        best = distance;
                                        target = i;
                                    }
                                }
                            }
                            if (target != fromRow) {
                                // Swap slots, visibility follows
                                // the item, both keys in one pass.
                                int[] next = slots.clone();
                                boolean[] nextShow = slotShow.clone();
                                int tmp = next[fromRow];
                                next[fromRow] = next[target];
                                next[target] = tmp;
                                boolean tmpShow = nextShow[fromRow];
                                nextShow[fromRow] = nextShow[target];
                                nextShow[target] = tmpShow;
                                RingController.saveOrbital(prefs, next,
                                        nextShow);
                            }
                            list.post(() -> { buildMenuList(list);
                                    updateBriefPlacesCounter(); updatePreview(); });
                            return true;
                        }
                        default:
                            return false;
                    }
                }
            });
            row.addView(handle);
            TextView badge = label(String.valueOf(place + 1), 13, true);
            badge.setGravity(android.view.Gravity.CENTER);
            badge.setPadding(0, 0, 0, 0);
            badge.setIncludeFontPadding(false);
            boolean badgeDim = empty || !shown;
            badge.setTextColor(badgeDim
                    ? (lightTheme() ? Color.rgb(90, 104, 120)
                            : Color.rgb(150, 163, 178))
                    : Accent.onAccent(accent()));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(badgeDim
                    ? (lightTheme() ? Color.rgb(205, 214, 224)
                            : Color.rgb(42, 52, 64))
                    : accent());
            badge.setBackground(badgeBg);
            LinearLayout.LayoutParams badgeParams =
                    new LinearLayout.LayoutParams(dp(24), dp(24));
            badgeParams.setMargins(0, 0, dp(10), 0);
            badge.setLayoutParams(badgeParams);
            row.addView(badge);
            LinearLayout nameCol = new LinearLayout(this);
            nameCol.setOrientation(LinearLayout.VERTICAL);
            nameCol.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView name = label(empty ? L.t("Vide") : BoardItems.NAMES[element], 15, !empty);
            if (empty || !shown) {
                name.setTextColor(lightTheme() ? Color.rgb(90, 104, 120)
                        : Color.rgb(150, 163, 178));
            }
            nameCol.addView(name);
            String roleText = (place == 0 ? L.t("orbe centrale")
                    : place <= 2 ? L.t("satellite haut")
                    : place <= 6 ? L.t("satellite bas")
                    : L.t("info sur filin"))
                    + (!empty && !shown ? L.t(" · masqué") : "");
            TextView role = label(roleText, 12, false);
            role.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                    : Color.rgb(150, 163, 178));
            nameCol.addView(role);
            row.addView(nameCol);
            if (!empty) {
                final int placeF = place;
                Button eye = smallButton(shown ? "👁" : "—");
                eye.setOnClickListener(v -> {
                    if (shown) {
                        int visible = 0;
                        for (int i = 0; i < slots.length; i++) {
                            if (slots[i] >= 0 && slotShow[i]) visible++;
                        }
                        if (visible <= 1) {
                            Toast.makeText(this, L.t("Au moins un lieu reste visible"),
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    boolean[] nextShow = slotShow.clone();
                    nextShow[placeF] = !shown;
                    RingController.saveOrbitalSlotShow(prefs, nextShow);
                    list.post(() -> { buildMenuList(list);
                            updateBriefPlacesCounter(); updatePreview(); });
                });
                row.addView(eye);
            }
            list.addView(row);
        }
    }

    /** Défilant list (1.2.5): one reorganisable loop, handle
     *  to choose neighbours, eye to show/hide in place. Drag
     *  moves the item (insertion), visibility follows it. */
    private void buildScrollingMenuList(LinearLayout list) {
        list.setClipChildren(false);
        list.removeAllViews();
        final int[] order = RingController.scrollingOrder(prefs);
        final boolean[] show = RingController.scrollingShow(prefs);
        list.addView(briefSeparator(
                L.t("Boucle · glisser pour choisir les voisins"), false));
        for (int place = 0; place < order.length; place++) {
            final int element = order[place];
            final boolean shown = show[place];
            if (element < 0) continue;
            LinearLayout row = new LinearLayout(this);
            row.setTag(place);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(lightTheme() ? Color.rgb(233, 238, 244) : Color.rgb(28, 36, 46));
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(1), lightTheme() ? Color.rgb(205, 214, 224)
                    : Color.rgb(42, 52, 64));
            row.setBackground(bg);
            row.setAlpha(shown ? 1f : 0.45f);
            row.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
            rowParams.setMargins(0, dp(3), 0, dp(3));
            row.setLayoutParams(rowParams);
            TextView handle = label("\u283f", 20, false);
            handle.setPadding(dp(4), 0, dp(10), 0);
            final int fromRow = place;
            handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                private float downY;
                private float[] centres;
                private float restingAlpha;
                @Override public boolean onTouch(android.view.View v,
                        android.view.MotionEvent event) {
                    switch (event.getAction()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            downY = event.getRawY();
                            centres = freezeOrbitalCentres(list, order.length);
                            restingAlpha = row.getAlpha();
                            row.setAlpha(Math.max(restingAlpha, 0.95f));
                            setDragLift(row, true);
                            android.view.ViewParent parent = v.getParent();
                            while (parent != null) {
                                parent.requestDisallowInterceptTouchEvent(true);
                                parent = parent.getParent();
                            }
                            return true;
                        case android.view.MotionEvent.ACTION_MOVE:
                            row.setTranslationY(event.getRawY() - downY);
                            return true;
                        case android.view.MotionEvent.ACTION_UP:
                        case android.view.MotionEvent.ACTION_CANCEL: {
                            float dy = event.getRawY() - downY;
                            float centre = row.getTop()
                                    + row.getHeight() / 2f
                                    + row.getTranslationY();
                            row.setTranslationY(0);
                            row.setAlpha(restingAlpha);
                            setDragLift(row, false);
                            if (event.getAction()
                                    != android.view.MotionEvent.ACTION_UP
                                    || Math.abs(dy) < dp(4)) {
                                return true;
                            }
                            int target = fromRow;
                            float best = Float.MAX_VALUE;
                            if (centres != null) {
                                for (int i = 0; i < centres.length; i++) {
                                    float distance =
                                            Math.abs(centre - centres[i]);
                                    if (distance < best) {
                                        best = distance;
                                        target = i;
                                    }
                                }
                            }
                            if (target != fromRow) {
                                java.util.List<Integer> nextOrder =
                                        new java.util.ArrayList<>();
                                java.util.List<Boolean> nextShow =
                                        new java.util.ArrayList<>();
                                for (int i = 0; i < order.length; i++) {
                                    nextOrder.add(order[i]);
                                    nextShow.add(show[i]);
                                }
                                int movedId = nextOrder.remove(fromRow);
                                boolean movedShow = nextShow.remove(fromRow);
                                nextOrder.add(target, movedId);
                                nextShow.add(target, movedShow);
                                int[] next = new int[order.length];
                                boolean[] nextS = new boolean[order.length];
                                for (int i = 0; i < order.length; i++) {
                                    next[i] = nextOrder.get(i);
                                    nextS[i] = nextShow.get(i);
                                }
                                RingController.saveScrolling(prefs, next, nextS);
                            }
                            list.post(() -> { buildMenuList(list);
                                    updateBriefPlacesCounter(); updatePreview(); });
                            return true;
                        }
                        default:
                            return false;
                    }
                }
            });
            row.addView(handle);
            LinearLayout.LayoutParams iconParams =
                    new LinearLayout.LayoutParams(dp(28), dp(28));
            iconParams.setMargins(0, 0, dp(10), 0);
            row.addView(previewIcon(element, false), iconParams);
            LinearLayout nameCol = new LinearLayout(this);
            nameCol.setOrientation(LinearLayout.VERTICAL);
            nameCol.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView name = label(BoardItems.NAMES[element], 15, true);
            if (!shown) {
                name.setTextColor(lightTheme() ? Color.rgb(90, 104, 120)
                        : Color.rgb(150, 163, 178));
            }
            nameCol.addView(name);
            TextView role = label(shown ? L.t("planète")
                    : L.t("planète · masquée"), 12, false);
            role.setTextColor(lightTheme() ? Color.rgb(70, 82, 96)
                    : Color.rgb(150, 163, 178));
            nameCol.addView(role);
            row.addView(nameCol);
            final int placeF = place;
            Button eye = smallButton(shown ? "\ud83d\udc41" : "\u2014");
            eye.setOnClickListener(v -> {
                if (shown) {
                    int visible = 0;
                    for (int i = 0; i < order.length; i++) {
                        if (order[i] >= 0 && show[i]) visible++;
                    }
                    if (visible <= 1) {
                        Toast.makeText(this,
                                L.t("Au moins une planète reste visible"),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                boolean[] nextShow = show.clone();
                nextShow[placeF] = !shown;
                RingController.saveScrolling(prefs, order, nextShow);
                list.post(() -> { buildMenuList(list);
                        updateBriefPlacesCounter(); updatePreview(); });
            });
            row.addView(eye);
            list.addView(row);
        }
    }

    /** Heritage list (1.9.2): three explicit lines, capacities
     *  3-2-5 shown on each separator, then Masqués. Items move
     *  between lines by dragging; a full line refuses cleanly
     *  (toast, nothing moves). Dragging into Masqués hides,
     *  dragging out shows again if the line has room. The eye
     *  refuses the same way when the item's line is full.
     *  Orbital has its own explicit-place list; editing one
     *  presentation never reshuffles the other. */
    private void buildMenuList(LinearLayout list) {
        if (orbitalStyle()) { buildOrbitalMenuList(list); return; }
        if (scrollingStyle()) { buildScrollingMenuList(list); return; }
        RingController.ensureHeritageRows(prefs);
        list.setClipChildren(false);
        list.removeAllViews();
        String[] rowNames = {L.t("Ligne 1 · grandes"), L.t("Ligne 2 · fines"),
                L.t("Ligne 3 · pastilles")};
        // Sections 0-2 = lines (visible, uncapped so overflow is
        // visible and fixable), section 3 = Masqués.
        java.util.List<java.util.List<Integer>> sections =
                new java.util.ArrayList<>();
        for (int row = 0; row < 3; row++) {
            sections.add(RingController.heritageLineIds(prefs, row, false));
        }
        java.util.List<Integer> hidden = new java.util.ArrayList<>();
        for (int id : ORBITAL_IDS) if (!menuShown(id)) hidden.add(id);
        hidden.sort((x, y) -> Integer.compare(
                RingController.menuOrderValue(prefs, x, false),
                RingController.menuOrderValue(prefs, y, false)));
        sections.add(hidden);

        for (int section = 0; section < 4; section++) {
            java.util.List<Integer> ids = sections.get(section);
            if (section < 3) {
                int max = RingController.BRIEF_ROW_MAX[section];
                TextView sep = briefSeparator(rowNames[section] + " · "
                        + ids.size() + "/" + max + L.t(" maximum"),
                        ids.size() > max);
                sep.setTag("sep" + section);
                list.addView(sep);
            } else {
                TextView sep = briefSeparator(L.t("Masqués"), false);
                sep.setTag("sep3");
                list.addView(sep);
            }
            for (int pos = 0; pos < ids.size(); pos++) {
                final int element = ids.get(pos);
                final int fromSection = section;
                final boolean shown = section < 3;
                final boolean overflow = shown
                        && pos >= RingController.BRIEF_ROW_MAX[section];
                LinearLayout row = new LinearLayout(this);
                row.setTag(element);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(lightTheme() ? Color.rgb(233, 238, 244)
                        : Color.rgb(28, 36, 46));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(overflow ? 2 : 1), overflow
                        ? Color.rgb(217, 164, 32)
                        : lightTheme() ? Color.rgb(205, 214, 224)
                                : Color.rgb(42, 52, 64));
                row.setBackground(bg);
                row.setAlpha(!shown ? 0.45f : overflow ? 0.65f : 1f);
                row.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams rowParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
                rowParams.setMargins(0, dp(3), 0, dp(3));
                row.setLayoutParams(rowParams);
                TextView handle = label("⠿", 20, false);
                handle.setPadding(dp(4), 0, dp(10), 0);
                handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                    private float downY;
                    private HeritageDragGeometry geometry;
                    private float restingAlpha;
                    @Override public boolean onTouch(android.view.View v,
                            android.view.MotionEvent event) {
                        switch (event.getAction()) {
                            case android.view.MotionEvent.ACTION_DOWN:
                                downY = event.getRawY();
                                // Freeze geometry at pickup and
                                // lift in Z only. NEVER reorder
                                // child views during the drag:
                                // bringToFront() moved the row to
                                // the end of the list (Masqués),
                                // so touching made it invisible.
                                geometry = freezeHeritageGeometry(list);
                                restingAlpha = row.getAlpha();
                                row.setAlpha(
                                        Math.max(restingAlpha, 0.95f));
                                setDragLift(row, true);
                                android.view.ViewParent parent = v.getParent();
                                while (parent != null) {
                                    parent.requestDisallowInterceptTouchEvent(true);
                                    parent = parent.getParent();
                                }
                                return true;
                            case android.view.MotionEvent.ACTION_MOVE:
                                row.setTranslationY(event.getRawY() - downY);
                                return true;
                            case android.view.MotionEvent.ACTION_UP:
                            case android.view.MotionEvent.ACTION_CANCEL: {
                                float dy = event.getRawY() - downY;
                                float centre = row.getTop()
                                        + row.getHeight() / 2f
                                        + row.getTranslationY();
                                row.setTranslationY(0);
                                row.setAlpha(restingAlpha);
                                setDragLift(row, false);
                                // Cancel (or a mere touch) changes
                                // nothing: no write, no rebuild.
                                if (event.getAction()
                                        != android.view.MotionEvent.ACTION_UP
                                        || Math.abs(dy) < dp(4)) {
                                    return true;
                                }
                                dropHeritageItem(element, fromSection,
                                        centre, geometry);
                                // Rebuild once, only on drop.
                                list.post(() -> { buildMenuList(list);
                                        updateBriefPlacesCounter();
                                        updatePreview(); });
                                return true;
                            }
                            default:
                                return false;
                        }
                    }
                });
                row.addView(handle);
                LinearLayout nameCol = new LinearLayout(this);
                nameCol.setOrientation(LinearLayout.VERTICAL);
                nameCol.setLayoutParams(new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                nameCol.addView(label(BoardItems.NAMES[element], 15, true));
                String roleText = overflow
                        ? L.t("au-delà du maximum · à déplacer ou masquer")
                        : !shown ? L.t("masqué · ligne ")
                                + (RingController.heritageRowOf(prefs, element) + 1)
                        : null;
                if (roleText != null) {
                    TextView role = label(roleText, 12, false);
                    role.setTextColor(overflow ? Color.rgb(217, 164, 32)
                            : lightTheme() ? Color.rgb(70, 82, 96)
                                    : Color.rgb(150, 163, 178));
                    nameCol.addView(role);
                }
                row.addView(nameCol);
                Button eye = smallButton(shown ? "👁" : "—");
                eye.setOnClickListener(v -> {
                    if (!shown) {
                        int line = RingController.heritageRowOf(prefs, element);
                        if (heritageVisibleCount(line, element)
                                >= RingController.BRIEF_ROW_MAX[line]) {
                            Toast.makeText(this, L.t("Ligne ") + (line + 1)
                                    + L.t(" pleine (") + RingController.BRIEF_ROW_MAX[line]
                                    + L.t(" maximum) : déplace ou masque un élément d’abord"),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                    prefs.edit().putBoolean("menuShow" + element, !shown).apply();
                    list.post(() -> { buildMenuList(list);
                            updateBriefPlacesCounter(); updatePreview(); });
                });
                row.addView(eye);
                list.addView(row);
            }
        }
    }

    /** Drop half of the Heritage drag: geometry decides the
     *  destination section and insertion point (separators
     *  included, so crossing a line boundary is exact), capacity
     *  refuses cleanly, then order/line/visibility are written
     *  in one editor pass. */
    private void dropHeritageItem(int element, int fromSection,
            float centreY, HeritageDragGeometry geometry) {
        // Destination from the geometry frozen at pickup: the
        // last separator above the dragged centre decides the
        // section (empty lines included), then insertion among
        // that section's frozen row centres only.
        int destSection = 0;
        int insertBefore = -1;
        if (geometry != null) {
            for (int section = 0; section < 4; section++) {
                if (centreY >= geometry.separatorTops[section]) {
                    destSection = section;
                }
            }
            for (int i = 0; i < geometry.rowElements.size(); i++) {
                if (geometry.rowSections.get(i) != destSection) continue;
                int other = geometry.rowElements.get(i);
                if (other == element) continue;
                if (centreY < geometry.rowCentres.get(i)) {
                    insertBefore = other;
                    break;
                }
            }
        }
        if (destSection < 3 && destSection != fromSection
                && heritageVisibleCount(destSection, element)
                        >= RingController.BRIEF_ROW_MAX[destSection]) {
            Toast.makeText(this, L.t("Ligne ") + (destSection + 1) + L.t(" pleine (")
                    + RingController.BRIEF_ROW_MAX[destSection]
                    + L.t(" maximum) : rien n’a bougé"),
                    Toast.LENGTH_LONG).show();
            return;
        }
        java.util.List<java.util.List<Integer>> sections =
                new java.util.ArrayList<>();
        for (int row = 0; row < 3; row++) {
            sections.add(new java.util.ArrayList<>(
                    RingController.heritageLineIds(prefs, row, false)));
        }
        java.util.List<Integer> hidden = new java.util.ArrayList<>();
        for (int id : ORBITAL_IDS) if (!menuShown(id)) hidden.add(id);
        hidden.sort((x, y) -> Integer.compare(
                RingController.menuOrderValue(prefs, x, false),
                RingController.menuOrderValue(prefs, y, false)));
        sections.add(hidden);
        for (java.util.List<Integer> ids : sections) {
            ids.remove((Integer) element);
        }
        java.util.List<Integer> dest = sections.get(destSection);
        int at = insertBefore >= 0 ? dest.indexOf(insertBefore) : -1;
        if (at < 0) dest.add(element); else dest.add(at, element);
        SharedPreferences.Editor editor = prefs.edit();
        int order = 0;
        for (java.util.List<Integer> ids : sections) {
            for (int id : ids) editor.putInt("menuOrder" + id, order++);
        }
        if (destSection < 3) {
            editor.putInt("briefRowOf" + element, destSection);
            editor.putBoolean("menuShow" + element, true);
        } else {
            editor.putBoolean("menuShow" + element, false);
        }
        editor.apply();
    }


    private static String intervalText(int minutes) {
        return minutes < 60 ? minutes + " min" : (minutes / 60) + " h";
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(L.t(text));
        b.setTextSize(14);
        b.setTextColor(lightTheme() ? Color.rgb(18, 24, 32) : Color.WHITE);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(lightTheme() ? Color.rgb(218, 226, 234) : Color.rgb(36, 46, 58));
        bg.setCornerRadius(dp(9));
        b.setBackground(bg);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setSingleLine(true);
        b.setEllipsize(null);
        b.setIncludeFontPadding(false);
        b.setGravity(android.view.Gravity.CENTER);
        b.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setPadding(dp(6), 0, dp(6), 0);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(44), dp(40));
        bp.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(bp);
        return b;
    }

    private void updatePreview() {
        if (preview == null) return;
        preview.showPercent = Prefs.boolValue(prefs, "showPercent", true);
        preview.showTime = Prefs.boolValue(prefs, "showTime", true);
        preview.showWifi = Prefs.boolValue(prefs, "showWifi", true);
        preview.wifiRight = Prefs.boolValue(prefs, "wifiRight", false);
        preview.cellularRight = Prefs.boolValue(prefs, "cellularRight", true);
        preview.timeRight = Prefs.boolValue(prefs, "timeRight", false);
        preview.batteryRight = Prefs.boolValue(prefs, "batteryRight", true);
        preview.soundRight = Prefs.boolValue(prefs, "soundRight", false);
        preview.modeRight = Prefs.boolValue(prefs, "modeRight", true);
        preview.showDate = Prefs.boolValue(prefs, "showDate", true);
        preview.dateRight = Prefs.boolValue(prefs, "dateRight", false);
        preview.accent = accent();
        preview.dateColor = Accent.dateColor(prefs);
        preview.dateFrame = Prefs.boolValue(prefs, "dateFrame", true);
        preview.showCellular = Prefs.boolValue(prefs, "showCellular", true);
        preview.showSound = Prefs.boolValue(prefs, "showSound", true);
        preview.showMode = Prefs.boolValue(prefs, "showMode", true);
        preview.showWeekday = Prefs.boolValue(prefs, "showWeekday", true);
        preview.weekdayRight = Prefs.boolValue(prefs, "weekdayRight", false);
        for (int i = 0; i < 9; i++) preview.elementOrder[i] = Prefs.intValue(prefs, "order" + i, i);
        preview.thicknessDp = Prefs.floatValue(prefs, "thickness", 3.2f);
        preview.showIsland = Prefs.boolValue(prefs, "showIsland", true);
        preview.waistOn = Prefs.boolValue(prefs, "waistOn", true);
        preview.symmetricMonocle = Prefs.boolValue(prefs, "symmetricMonocle", false);
        preview.showRing = Prefs.boolValue(prefs, "showRing", true);
        preview.ringDrainDirection = Prefs.intValue(prefs,
                "ringDrainDirection", 1);
        preview.arcStyle = Prefs.intValue(prefs, "arcStyle", 0);
        preview.monocleAnim = Prefs.boolValue(prefs, "monocleAnim", true);
        preview.ringAnim = Prefs.boolValue(prefs, "ringAnim", true);
        preview.monocleAnimMs = Math.round(Prefs.floatValue(prefs, "monocleAnimMs", 1200f));
        preview.ringAnimMs = Math.round(Prefs.floatValue(prefs, "ringAnimMs", 2400f));
        preview.pulsePeriodMs = Math.round(
                Prefs.floatValue(prefs, "pulsePeriodSec", 5.2f) * 1000f);
        preview.animFps = Prefs.animFpsValue(prefs);
        preview.islandAlpha = Math.round(Prefs.floatValue(prefs, "islandAlpha", 65f) * 2.55f);
        preview.islandCorner = Prefs.floatValue(prefs, "islandCorner", 76f);
        preview.itemSpacingPct = RingView.itemSpacingPct(prefs);
        preview.edgeMargin = Prefs.floatValue(prefs, "edgeMargin", 8.5f);
        preview.haloPct = 0f;
        preview.showIsland = Prefs.boolValue(prefs, "showIsland", true);
        preview.itemOutline = Prefs.boolValue(prefs, "itemOutline", false);
        preview.ringReliefPct = Prefs.floatValue(prefs, "ringReliefPct", 40f);
        preview.radiusDp = 14f + Prefs.floatValue(prefs, "radiusExtra", 2.5f);
        preview.batteryGradient = Prefs.boolValue(prefs, "batteryGradient", true);
        preview.gradientCurrentStateOnly = Prefs.boolValue(prefs, "gradientCurrentStateOnly", false);
        preview.wifiGradient = Prefs.boolValue(prefs, "wifiGradient", true);
        preview.cellularGradient = Prefs.boolValue(prefs, "cellularGradient", true);
        preview.batteryLow = Prefs.intValue(prefs, "batteryLow", preview.batteryLow);
        preview.batteryMid = Prefs.intValue(prefs, "batteryMid", preview.batteryMid);
        preview.batteryHigh = Prefs.intValue(prefs, "batteryHigh", preview.batteryHigh);
        preview.wifiLow = Prefs.intValue(prefs, "wifiLow", preview.wifiLow);
        preview.wifiMid = Prefs.intValue(prefs, "wifiMid", preview.wifiMid);
        preview.wifiHigh = Prefs.intValue(prefs, "wifiHigh", preview.wifiHigh);
        preview.cellularLow = Prefs.intValue(prefs, "cellularLow", preview.cellularLow);
        preview.cellularMid = Prefs.intValue(prefs, "cellularMid", preview.cellularMid);
        preview.cellularHigh = Prefs.intValue(prefs, "cellularHigh", preview.cellularHigh);
        preview.showWeather = Prefs.boolValue(prefs, "showWeather", true);
        preview.weatherRight = Prefs.boolValue(prefs, "weatherRight", true);
        preview.weatherTemp = Prefs.stringValue(prefs, "weatherTemp", "--°");
        preview.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        preview.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        preview.battery = previewBatteryPct();
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    getSystemService(AUDIO_SERVICE);
            if (am != null) preview.ringerMode = am.getRingerMode();
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            preview.dnd = nm != null && nm.getCurrentInterruptionFilter()
                    != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                    && nm.getCurrentInterruptionFilter()
                    != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
            preview.airplane = android.provider.Settings.Global.getInt(
                    getContentResolver(),
                    android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
        } catch (Exception ignored) {}
        preview.invalidate();
        updateBriefPreview();
    }

    private void updateStatus() {
        if (statusText == null) return;
        boolean enabled = Prefs.boolValue(prefs, "enabled", false);
        statusText.setText(!RingAccessibilityService.active
                ? L.t("Active le service d’accessibilité MonOrb dans Autorisations, tout en bas.")
                : enabled ? L.t("Monocle actif, sans notification. Tu peux quitter cette appli.")
                : L.t("Prêt. Active MonOrb quand tu veux."));
        if (enableSwitch != null) {
            updatingSwitch = true;
            enableSwitch.setChecked(enabled);
            updatingSwitch = false;
        }
    }

    /** Active/désactive le composant tuile Quick Settings. Désactivé,
     *  la tuile disparaît du panneau et de son éditeur ; réactivé,
     *  elle redevient ajoutable (le système ne la remet pas tout seul
     *  dans le panneau). */
    private void setQsTileComponentEnabled(boolean enabled) {
        try {
            getPackageManager().setComponentEnabledSetting(
                    new android.content.ComponentName(this, MonOrbTileService.class),
                    enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) {}
    }

    /** Demande au système de relire l'état de la tuile (après une
     *  bascule MonOrb activé/coupé depuis l'appli). */
    private void refreshQsTile() {
        try {
            android.service.quicksettings.TileService.requestListeningState(this,
                    new android.content.ComponentName(this, MonOrbTileService.class));
        } catch (Exception ignored) {}
    }

    private void toggleOverlay() {
        boolean enabled = Prefs.boolValue(prefs, "enabled", false);
        if (enabled) {
            prefs.edit().putBoolean("enabled", false).apply();
            refreshQsTile();
            updateStatus();
            return;
        }
        if (!RingAccessibilityService.active) {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception ignored) {}
            Toast.makeText(this, L.t("Active d’abord le service MonOrb"), Toast.LENGTH_LONG).show();
            return;
        }
        requestRuntimePermissions();
        prefs.edit().putBoolean("enabled", true).apply();
        refreshQsTile();
        Toast.makeText(this, L.t("MonOrb activé"), Toast.LENGTH_SHORT).show();
        updateStatus();
    }

    private void requestRuntimePermissions() {
        java.util.List<String> needed = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_PHONE_STATE);
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 7);
        }
    }
}
