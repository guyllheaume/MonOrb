package com.vincent.cameraring;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import java.util.List;

/** Hosts the Monocle, touch zones and Board inside accessibility
 *  windows: no SYSTEM_ALERT_WINDOW, no foreground service, no
 *  notifications. */
public class RingController {
    // Live controller for the Quick Settings tile (1.9.8): the
    // tile service runs in-process but owns no overlay, so Board /
    // Favorites actions go through the accessibility controller.
    private static volatile RingController activeInstance;

    static RingController activeInstance() {
        return activeInstance;
    }

    private Context ctx;
    private final SharedPreferences prefs;
    public RingController(Context ctx) {
        L.init(ctx);
        this.ctx = ctx;
        this.prefs = Prefs.get(ctx);
    }

    private WindowManager windowManager;
    private RingView ringView;
    private View soundTouch, timeTouch, batteryTouch, dateTouch, weatherTouch, centerTouch, symmetricTouch;
    private LinearLayout panel;
    private View scrim;
    private WindowManager.LayoutParams scrimParams;
    private TextView panelTime, panelSeconds, panelDate, panelDateValue, panelDateFull, panelWeatherTemp, panelWeatherLabel, panelWeatherCity;
    private View panelWeatherIcon;
    private TextView panelEventTime, panelEventTitle, panelEventCountdown;
    private float briefScale = 1f;
    private int accent = Accent.DEFAULT;
    // Debounce (bêta 1.5.0): Board tiles are rebuilt for a new accent
    // only once it has been stable for over a second, never in the
    // middle of a gesture in the settings.
    private int accentTilesApplied = Accent.DEFAULT;
    private long accentChangedAt = 0;
    private View panelSound;
    private TextView brightnessHud;
    private android.widget.SeekBar briefBrightness;
    private LinearLayout briefSliderRow;
    private View panelBattery;
    private TextView panelBatteryDetail;
    // Charging infos (sticky battery intent + BatteryManager, no
    // new permission): watts, temperature, time to full. NaN/-1
    // when unavailable. Fixed 80 % threshold note while charging.
    private float burnDx = 0f, burnDy = 0f; // anti-burn-in drift
    private float chargeWatts = Float.NaN;
    private float chargeTempC = Float.NaN;
    private float chargeVoltageV = Float.NaN;
    private long chargeEtaMs = -1;
    // Conso (1.8.11) : signal mobile relu toutes les 3 s écran
    // allumé (largement suffisant pour un arc), détection barre
    // de statut sur événement seulement, géométrie cutout cachée.
    private long lastSignalPollMs = 0;
    private boolean statusBarDirty = true;
    private boolean statusBarPresentCached = true;
    private Boolean lastKeepFullscreen = null;
    private Boolean lastWindowsPresent = null;
    private Boolean lastAppFullscreen = null;
    private boolean geometryDirty = true;
    private Rect cachedCutout = null;
    private int cachedScreenW = 0, cachedScreenH = 0;
    private WindowManager.LayoutParams panelParams;
    private LinearLayout favPanel;
    private WindowManager.LayoutParams favParams;
    private OrbAvatarView avatarView;
    private WindowManager.LayoutParams avatarParams;
    private boolean avatarFront;
    // Settings gear: own overlay window, centred on the Board
    // Heritage bottom edge and at the Orbital orb south pole.
    // Always present with the Board, no setting to hide or move it.
    private android.widget.FrameLayout briefGear;
    private View briefGearIcon;
    private WindowManager.LayoutParams briefGearParams;
    // Orb avatar (C2): two luminous points travelling the
    // elliptical orbit in opposite directions, cadenced by the
    // 30/45/60 fps setting, Board open only.
    private boolean avatarOrbitRunning = false;
    private long avatarCycleMs = 0;
    private long avatarOrbitLastMs = 0;
    private float avatarPulseScale = 1f; // click feedback
    private boolean avatarPulsing = false;
    // Levitation (1.9.6): slow regular up/down drift, same loop
    // as the orbit point, Board open only. Phase in ms so the
    // motion resumes smoothly across openings.
    private float avatarLevitationPx = 0f;
    private long avatarLevitationMs = 0;
    private boolean favVisible = false;
    private View favPillView;
    private View panelTorch, panelDnd;
    // Orbital B (1.8.0): background filament window (not touchable)
    // plus one small overlay window per place (orb, 6 satellites,
    // 2 filament infos), so touches between planets fall through.
    private OrbitalBriefView orbitalBgView;
    private final java.util.List<OrbitalBriefView> orbitalViews =
            new java.util.ArrayList<>();
    private final java.util.List<WindowManager.LayoutParams> orbitalParams =
            new java.util.ArrayList<>();
    private WindowManager.LayoutParams orbitalBgParams;
    private int orbitalLeft = 0, orbitalTop = 0, orbitalW = 0;
    private boolean orbitalShown = false;
    // Overlay attachment state (1.8.12): every accessibility window
    // is tracked by identity. A failed add/update is recorded in
    // the diagnostic and retried with backoff instead of leaving a
    // visible-but-untouchable capsule or an invisible Board until
    // the service restarts. Main thread only.
    private final java.util.Set<View> attachedWindows =
            java.util.Collections.newSetFromMap(
                    new java.util.IdentityHashMap<View, Boolean>());
    private final java.util.Map<View, WindowManager.LayoutParams>
            windowParamsByView = new java.util.IdentityHashMap<>();
    private final java.util.Map<View, String> windowNamesByView =
            new java.util.IdentityHashMap<>();
    private final java.util.List<View> windowOrder =
            new java.util.ArrayList<>();
    private boolean windowsCreated = false;
    private boolean started = false;
    private boolean stopped = true;
    private boolean windowRetryPending = false;
    private long windowRetryDelayMs = 500L;
    private String lastWindowDiag = null;
    private android.telephony.PhoneStateListener legacySignalListener;
    private boolean legacySignalRegistered = false;
    static boolean orbitalStyle(SharedPreferences prefs) {
        return Prefs.intValue(prefs, "briefStyle", 0) == 1;
    }
    static boolean scrollingStyle(SharedPreferences prefs) {
        return Prefs.intValue(prefs, "briefStyle", 0) == 2;
    }
    private ScrollingBoardView scrollingView;
    // 9 Orbital places by default: Batterie, Météo, Son, Favorites,
    // Torche, Ne pas déranger, RDV, Heure (top filament), Date
    // (bottom filament, id 4). Heritage has the same 9 items since
    // 1.9.2 (Date included), in explicit lines; Orbital places are
    // a separate explicit model, so edits never reshuffle Heritage.
    static final int[] ORBITAL_IDS = {1, 5, 2, 8, 9, 10, 6, 0, 4};
    // 9 Heritage tiles; Réglages (old id 3) left the tiles for the
    // gear. Internal brief* names/keys are kept as stored. Date is
    // last in the default order: it joins line 3 on migration and
    // only appears there if its stored eye is open and a place is
    // free, so the previous Heritage picture is otherwise kept.
    static final int[] BRIEF_IDS = {0, 5, 6, 1, 2, 8, 9, 10, 4};
    static final int[] BRIEF_ROW_MAX = {3, 2, 5};
    static int defaultOrbitalOrder(int id) {
        for (int i = 0; i < ORBITAL_IDS.length; i++) {
            if (ORBITAL_IDS[i] == id) return i;
        }
        return id;
    }
    static int menuOrderValue(SharedPreferences prefs, int id, boolean orbital) {
        if (prefs.contains("menuOrder" + id)) return Prefs.intValue(prefs, "menuOrder" + id, 0);
        return orbital ? defaultOrbitalOrder(id) : defaultHeritageOrder(id);
    }
    static int defaultHeritageOrder(int id) {
        for (int i = 0; i < BRIEF_IDS.length; i++) {
            if (BRIEF_IDS[i] == id) return i;
        }
        return BRIEF_IDS.length;
    }

    /** Heritage explicit lines (1.9.2): every item belongs to one
     *  line (briefRowOf<id> = 0/1/2), capacities 3-2-5, order
     *  inside a line is the stored menuOrder. The old per-line
     *  count selectors are gone: items themselves move between
     *  lines by dragging in settings.
     *  Migration from the count model, once: the previously
     *  visible tiles (Date excluded, it was Orbital-only) keep
     *  exactly their line and order from briefRow*Count + order;
     *  excess visible tiles land on line 3 (marked full in
     *  settings, not rendered beyond capacity); hidden tiles and
     *  Date land on line 3 with their stored visibility untouched.
     *  Nothing is reshuffled and no eye state is rewritten. */
    static void ensureHeritageRows(SharedPreferences prefs) {
        if (Prefs.boolValue(prefs, "briefRowsV2", false)) return;
        int[] counts = {briefRowCount(prefs, 0), briefRowCount(prefs, 1),
                briefRowCount(prefs, 2)};
        java.util.List<Integer> visible = new java.util.ArrayList<>();
        for (int id : BRIEF_IDS) {
            if (id != 4 && Prefs.boolValue(prefs, "menuShow" + id, true)) {
                visible.add(id);
            }
        }
        visible.sort((x, y) -> Integer.compare(
                menuOrderValue(prefs, x, false),
                menuOrderValue(prefs, y, false)));
        SharedPreferences.Editor editor = prefs.edit();
        int index = 0;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < counts[row] && index < visible.size();
                    col++, index++) {
                editor.putInt("briefRowOf" + visible.get(index), row);
            }
        }
        for (int id : BRIEF_IDS) {
            if (!visible.contains(id) || visible.indexOf(id) >= index) {
                editor.putInt("briefRowOf" + id, 2);
            }
        }
        editor.putBoolean("briefRowsV2", true).apply();
    }

    static int heritageRowOf(SharedPreferences prefs, int id) {
        ensureHeritageRows(prefs);
        return Math.max(0, Math.min(2,
                Prefs.intValue(prefs, "briefRowOf" + id, 2)));
    }

    /** Visible Heritage items of one line, in stored order,
     *  capped at the line capacity (overflow stays in settings,
     *  marked, until Vincent moves or hides it). */
    static java.util.List<Integer> heritageLineIds(
            SharedPreferences prefs, int row, boolean cap) {
        ensureHeritageRows(prefs);
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (int id : BRIEF_IDS) {
            if (Prefs.boolValue(prefs, "menuShow" + id, true)
                    && heritageRowOf(prefs, id) == row) ids.add(id);
        }
        ids.sort((x, y) -> Integer.compare(
                menuOrderValue(prefs, x, false),
                menuOrderValue(prefs, y, false)));
        if (cap && ids.size() > BRIEF_ROW_MAX[row]) {
            return new java.util.ArrayList<>(
                    ids.subList(0, BRIEF_ROW_MAX[row]));
        }
        return ids;
    }

    /** Orbital explicit places (1.8.1, visibility in place since
     *  the next beta): 9 slots, -1 = deliberately empty, plus a
     *  per-slot visible flag ("orbitalSlotShow" CSV). The eye
     *  toggles visibility IN PLACE: the item keeps its slot, greyed
     *  in the list, no Masqués pool to dig it back from. Separate
     *  prefs model so Orbital edits never reshuffle Heritage
     *  (menuOrder/menuShow untouched).
     *  Migration: items absent from the old slots (the old masked
     *  pool) are placed into the empty slots in hidden state, so
     *  the visual arrangement is unchanged and each masked item
     *  reappears in the list where an empty slot was, ready to be
     *  re-shown with one eye tap. 9 items, 9 slots: every masked
     *  item fits an empty slot. */
    static int[] orbitalSlots(SharedPreferences prefs) {
        int[] slots = new int[OrbitalBriefView.PLACES];
        java.util.Arrays.fill(slots, -1);
        String csv = Prefs.stringValue(prefs, "orbitalSlots", null);
        if (csv == null) {
            java.util.List<Integer> visible = new java.util.ArrayList<>();
            java.util.List<Integer> hidden = new java.util.ArrayList<>();
            for (int id : ORBITAL_IDS) {
                if (Prefs.boolValue(prefs, "menuShow" + id, true)) visible.add(id);
                else hidden.add(id);
            }
            visible.sort((x, y) -> Integer.compare(
                    menuOrderValue(prefs, x, true), menuOrderValue(prefs, y, true)));
            boolean[] show = new boolean[slots.length];
            int i = 0;
            for (int id : visible) {
                if (i >= slots.length) break;
                slots[i] = id; show[i] = true; i++;
            }
            for (int id : hidden) {
                if (i >= slots.length) break;
                slots[i] = id; show[i] = false; i++;
            }
            saveOrbitalSlots(prefs, slots);
            saveOrbitalSlotShow(prefs, show);
            return slots;
        }
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        String[] parts = csv.split(",");
        for (int i = 0; i < Math.min(slots.length, parts.length); i++) {
            try {
                int id = Integer.parseInt(parts[i].trim());
                boolean known = false;
                for (int k : ORBITAL_IDS) if (k == id) known = true;
                if (known && seen.add(id)) slots[i] = id;
            } catch (Exception ignored) {}
        }
        if (!prefs.contains("orbitalSlotShow")) {
            // Migrate the old masked pool into the empty slots,
            // hidden: same picture, item back in the list.
            boolean[] show = new boolean[slots.length];
            for (int i = 0; i < slots.length; i++) show[i] = slots[i] >= 0;
            for (int id : ORBITAL_IDS) {
                if (seen.contains(id)) continue;
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] < 0) { slots[i] = id; show[i] = false; break; }
                }
            }
            saveOrbitalSlots(prefs, slots);
            saveOrbitalSlotShow(prefs, show);
        }
        return slots;
    }

    /** Per-slot visibility, parallel to orbitalSlots(). */
    static boolean[] orbitalSlotShow(SharedPreferences prefs) {
        orbitalSlots(prefs); // ensure migration ran
        boolean[] show = new boolean[OrbitalBriefView.PLACES];
        java.util.Arrays.fill(show, true);
        String csv = Prefs.stringValue(prefs, "orbitalSlotShow", null);
        if (csv != null) {
            String[] parts = csv.split(",");
            for (int i = 0; i < Math.min(show.length, parts.length); i++) {
                show[i] = !"0".equals(parts[i].trim());
            }
        }
        return show;
    }

    static void saveOrbitalSlots(SharedPreferences prefs, int[] slots) {
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i < OrbitalBriefView.PLACES; i++) {
            if (i > 0) csv.append(',');
            csv.append(i < slots.length ? slots[i] : -1);
        }
        prefs.edit().putString("orbitalSlots", csv.toString()).apply();
    }

    /** Slots + visibility in ONE editor pass (drag drop): the
     *  two keys can never be observed half-swapped. */
    static void saveOrbital(SharedPreferences prefs, int[] slots,
            boolean[] show) {
        StringBuilder slotCsv = new StringBuilder();
        StringBuilder showCsv = new StringBuilder();
        for (int i = 0; i < OrbitalBriefView.PLACES; i++) {
            if (i > 0) { slotCsv.append(','); showCsv.append(','); }
            slotCsv.append(i < slots.length ? slots[i] : -1);
            showCsv.append(i < show.length && !show[i] ? '0' : '1');
        }
        prefs.edit().putString("orbitalSlots", slotCsv.toString())
                .putString("orbitalSlotShow", showCsv.toString()).apply();
    }

    static void saveOrbitalSlotShow(SharedPreferences prefs, boolean[] show) {
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i < OrbitalBriefView.PLACES; i++) {
            if (i > 0) csv.append(',');
            csv.append(i < show.length && !show[i] ? '0' : '1');
        }
        prefs.edit().putString("orbitalSlotShow", csv.toString()).apply();
    }
    private LinearLayout panelTorchCard, panelDndCard;
    private TextView panelTorchLabel, panelDndLabel;
    private int panelTorchSlot = 2, panelDndSlot = 2;
    private Boolean lastTorchVisual = null, lastDndVisual = null;
    private int lastToggleAccent = Integer.MIN_VALUE;
    private CameraManager cameraManager;
    private String torchCameraId;
    private volatile boolean torchOn = false;
    private boolean torchCallbackRegistered = false;
    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String cameraId, boolean enabled) {
            if (cameraId.equals(torchCameraId)) {
                torchOn = enabled;
                handler.post(RingController.this::refreshToggleVisuals);
            }
        }
        @Override public void onTorchModeUnavailable(String cameraId) {
            if (cameraId.equals(torchCameraId)) {
                torchOn = false;
                handler.post(RingController.this::refreshToggleVisuals);
            }
        }
    };
    private boolean panelVisible = false;
    // System-swipe close (1.9.4, imposed, no option): foreground
    // window identity snapshot at Board opening; any later window
    // state change away from it (back / home / recents / another
    // app) closes the Board instead of leaving it floating over
    // the new context.
    private long panelOpenedAtMs = 0;
    private String lastWindowPackage = null;
    private String lastWindowClass = null;
    private String panelWindowPackage = null;
    private String panelWindowClass = null;
    private boolean fullscreenHidden = false;
    private boolean lastIslandVisible = true;
    private volatile boolean statusBarInsetVisible = true;
    private volatile int statusBarInsetTop = -1;
    private float gestureDownX = 0;
    private float gestureDownY = 0;
    private float gestureStartAdj = 0;
    private int gestureStartBrightness = 128;
    private boolean gestureMoved = false;
    private float capsuleLeftDp = 60, capsuleRightDp = 60;
    // Stick-to-camera (always on since 1.5.3): counter-rotation animated
    // from the current angle to the debounced target (~280 ms, decelerate).
    private float stickDeg = 0f;
    private float stickPendingDeg = 0f;
    private boolean stickAnimating = false;
    private android.animation.ValueAnimator stickAnimator;
    private final Runnable stickApply = () -> {
        if (stickAnimator != null) stickAnimator.cancel();
        float from = stickDeg;
        float delta = stickPendingDeg - from;
        while (delta > 180f) delta -= 360f;
        while (delta < -180f) delta += 360f;
        if (delta == 0f) { stickAnimating = false; refresh(); return; }
        final float start = from, span = delta;
        stickAnimating = true;
        stickAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        stickAnimator.setDuration(animDuration(280));
        stickAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        stickAnimator.addUpdateListener(anim -> {
            stickDeg = start + span * (Float) anim.getAnimatedValue();
            if (ringView != null) {
                ringView.stickRotationDeg = stickDeg;
                ringView.invalidate();
            }
        });
        stickAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                stickDeg = stickPendingDeg;
                stickAnimating = false;
                // Touch zones repositioned only now, at the final angle.
                refresh();
            }
            @Override public void onAnimationCancel(android.animation.Animator a) {
                stickAnimating = false;
            }
        });
        stickAnimator.start();
    };
    private WindowManager.LayoutParams soundParams, timeParams, batteryParams, dateParams, centerParams, weatherParams, symmetricParams;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ConnectivityManager connectivity;
    // Conso (1.9.6): system managers and event-driven state are
    // cached once instead of being re-fetched every ticker second.
    // Battery/ringer/DND/airplane arrive by broadcast (already
    // registered); the ticker only reads the cached values.
    private android.os.PowerManager powerManager;
    private AudioManager audioManager;
    private NotificationManager notificationManager;
    private BatteryManager batteryManager;
    private int cachedBatteryPct = 0;
    private boolean cachedCharging = false;
    private int cachedBatteryTempTenths = Integer.MIN_VALUE;
    private int cachedBatteryVoltageMv = 0;
    private boolean batterySeeded = false;
    private int cachedRingerMode = AudioManager.RINGER_MODE_NORMAL;
    private boolean cachedDnd = false;
    private boolean cachedAirplane = false;
    private boolean stateSeeded = false;
    // Settings snapshot: the ~50 preference reads of refresh()
    // only re-run when a relevant key actually changes (listener
    // below), not every second. Diagnostic/event/weather-data
    // writes are ignored so the controller never loops on itself.
    private boolean settingsDirty = true;
    private int settingsVersion = 0;
    private boolean cachedKeepFullscreen = true;
    private boolean cachedEnabled = false;
    private boolean cachedBriefEnabled = true;
    private float cachedOffsetXDp = 0f, cachedOffsetYDp = 0f;
    private float cachedRadiusExtra = 2.5f;
    private String lastTouchSignature = null;
    private boolean weatherCheckForced = true;
    private long lastWeatherCheckMs = 0;
    private final SharedPreferences.OnSharedPreferenceChangeListener
            prefsListener = (shared, key) -> {
        if (key == null) { settingsDirty = true; }
        else if (key.equals("language")) {
            L.init(ctx);
            settingsDirty = true;
        }
        else if (key.equals("weatherCity") || key.equals("weatherLat")
                || key.startsWith("weatherCityName")
                || key.equals("weatherLon")
                || key.equals("weatherIntervalMin")) {
            settingsDirty = true;
            weatherCheckForced = true;
        } else if (key.equals("windowsDump") || key.equals("windowDiag")
                || key.equals("brightnessDiag") || key.equals("eventDiag")
                || key.equals("eventTitle") || key.equals("eventBegin")
                || key.equals("eventAllDay") || key.equals("weatherUpdated")
                || key.equals("geoCx") || key.equals("geoCy")
                || key.equals("geoR") || key.equals("uiSection")
                || key.equals("uiZoomScrollY")) {
            return; // data/diagnostic, not a setting
        } else {
            settingsDirty = true;
        }
        scheduleRefresh();
    };
    private final Runnable coalescedRefresh = this::refresh;

    /** Event refreshes (network callbacks, broadcasts, settings
     *  writes) are coalesced over 50 ms: a burst that used to run
     *  several full refreshes back to back now runs one. The 1 s
     *  ticker and direct user actions still refresh at once. */
    private void scheduleRefresh() {
        if (stopped) return;
        handler.removeCallbacks(coalescedRefresh);
        handler.postDelayed(coalescedRefresh, 50);
    }
    private volatile int wifiLevel = 0;
    private volatile int cellularLevel = 0;
    private boolean receiverRegistered = false;
    // Last windowsDump written: the diagnostic text is only persisted
    // when it actually changes, not every ticker second
    // (audit 2026-12-17).
    // Two writers alternate on this key (refresh diagnostic and
    // onWindowsChanged dump, different formats), so each keeps its
    // own last value or they would defeat each other's check.
    private String lastWindowsDumpRefresh = null;
    private String lastWindowsDumpWindows = null;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            try {
                refresh();
            } catch (RuntimeException e) {
                // Prefs are read through Prefs (bounded, type-safe),
                // but no unexpected refresh failure may kill the
                // loop: record it and keep ticking.
                recordFailure("refresh", e);
            } finally {
                // Screen off: nothing needs to be fresh to the second
                // on a black screen, so the ticker drops to 1x/min.
                // Waking the screen reschedules it immediately
                // (stateReceiver, ACTION_SCREEN_ON).
                if (!stopped) {
                    handler.postDelayed(this,
                            screenInteractive() ? 1000 : 60000);
                }
            }
        }
    };

    private boolean screenInteractive() {
        try {
            if (powerManager == null) {
                powerManager = (android.os.PowerManager)
                        ctx.getSystemService(Context.POWER_SERVICE);
            }
            return powerManager == null || powerManager.isInteractive();
        } catch (Exception ignored) {
            return true;
        }
    }

    /** Persist the windows diagnostic only when its content changes. */
    private void writeWindowsDump(SharedPreferences prefs, String dump,
                                  boolean fromWindows) {
        if (dump.equals(fromWindows ? lastWindowsDumpWindows
                : lastWindowsDumpRefresh)) return;
        if (fromWindows) lastWindowsDumpWindows = dump;
        else lastWindowsDumpRefresh = dump;
        prefs.edit().putString("windowsDump", dump).apply();
    }

    private void writeWindowDiag(String diag) {
        if (diag == null || diag.equals(lastWindowDiag)) return;
        lastWindowDiag = diag;
        try {
            prefs.edit().putString("windowDiag", diag).apply();
        } catch (RuntimeException ignored) {}
    }

    private void recordFailure(String what, RuntimeException error) {
        String message = error == null ? "" : error.getMessage();
        writeWindowDiag(L.t("échec ") + (what == null ? L.t("fenêtre") : what) + " : "
                + (error == null ? "inconnu"
                        : error.getClass().getSimpleName())
                + (message == null || message.isEmpty()
                        ? "" : " (" + message + ")")
                + L.t("\nfenêtres attachées : ") + attachedWindows.size()
                + "/" + windowParamsByView.size());
    }

    private void recordWindowRecoveryIfComplete() {
        if (stopped || windowParamsByView.isEmpty()
                || attachedWindows.size() < windowParamsByView.size()) {
            return;
        }
        windowRetryDelayMs = 500L;
        writeWindowDiag(L.t("fenêtres overlay OK : ")
                + attachedWindows.size() + "/" + windowParamsByView.size());
    }

    private void scheduleWindowRetry() {
        if (stopped || windowRetryPending) return;
        windowRetryPending = true;
        long delay = windowRetryDelayMs;
        windowRetryDelayMs = Math.min(30000L, windowRetryDelayMs * 2L);
        handler.postDelayed(() -> {
            windowRetryPending = false;
            retryMissingWindows();
        }, delay);
    }

    private void retryMissingWindows() {
        if (stopped || windowManager == null) return;
        java.util.List<View> missing = new java.util.ArrayList<>();
        for (View view : windowOrder) {
            if (!attachedWindows.contains(view)) missing.add(view);
        }
        for (View view : missing) {
            addWindow(windowNamesByView.get(view), view,
                    windowParamsByView.get(view));
        }
        recordWindowRecoveryIfComplete();
    }

    private boolean isAttached(View view) {
        return view != null && attachedWindows.contains(view);
    }

    private boolean addWindow(String name, View view,
                              WindowManager.LayoutParams params) {
        name = L.t(name);
        if (view == null || params == null) return false;
        if (name != null) windowNamesByView.put(view, name);
        if (!windowParamsByView.containsKey(view)) windowOrder.add(view);
        windowParamsByView.put(view, params);
        if (attachedWindows.contains(view)) return true;
        if (windowManager == null) {
            recordFailure(name == null ? L.t("fenêtre") : name,
                    new IllegalStateException(L.t("WindowManager absent")));
            scheduleWindowRetry();
            return false;
        }
        try {
            windowManager.addView(view, params);
            attachedWindows.add(view);
            recordWindowRecoveryIfComplete();
            return true;
        } catch (RuntimeException e) {
            String message = e.getMessage();
            if (message != null && message.contains("already been added")) {
                // State repair: Android says it is attached even if
                // our bookkeeping had lost it after a failed re-add.
                attachedWindows.add(view);
                recordWindowRecoveryIfComplete();
                return true;
            }
            attachedWindows.remove(view);
            recordFailure(name == null ? L.t("fenêtre") : name, e);
            scheduleWindowRetry();
            return false;
        }
    }

    private boolean updateWindow(View view,
                                 WindowManager.LayoutParams params) {
        if (view == null || params == null) return false;
        windowParamsByView.put(view, params);
        if (!attachedWindows.contains(view)) {
            return addWindow(windowNamesByView.get(view), view, params);
        }
        if (windowManager == null) {
            attachedWindows.remove(view);
            recordFailure(windowNamesByView.get(view),
                    new IllegalStateException(L.t("WindowManager absent")));
            scheduleWindowRetry();
            return false;
        }
        try {
            windowManager.updateViewLayout(view, params);
            return true;
        } catch (RuntimeException e) {
            attachedWindows.remove(view);
            recordFailure(windowNamesByView.get(view), e);
            scheduleWindowRetry();
            return false;
        }
    }

    private boolean removeWindow(View view) {
        if (view == null || !attachedWindows.contains(view)) return true;
        if (windowManager == null) {
            attachedWindows.remove(view);
            return false;
        }
        try {
            windowManager.removeView(view);
            attachedWindows.remove(view);
            return true;
        } catch (IllegalArgumentException detached) {
            attachedWindows.remove(view);
            return true;
        } catch (RuntimeException e) {
            // Mark missing so the retry path can repair the state;
            // addWindow treats "already been added" as attached.
            attachedWindows.remove(view);
            if (!stopped) {
                recordFailure(windowNamesByView.get(view), e);
                scheduleWindowRetry();
            }
            return false;
        }
    }

    /** Remove + add for z-order, with the same tracked retry. */
    private boolean readdWindow(String name, View view,
                                WindowManager.LayoutParams params) {
        name = L.t(name);
        if (view == null || params == null) return false;
        if (name != null) windowNamesByView.put(view, name);
        if (!windowParamsByView.containsKey(view)) windowOrder.add(view);
        windowParamsByView.put(view, params);
        removeWindow(view);
        return addWindow(name, view, params);
    }

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                // Cache only: level changes are percent-sized, the
                // 1 s ticker (or the next event) paints them. No
                // sticky-intent query per second any more.
                updateBatteryCache(intent);
                scheduleRefresh();
            } else if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(action)
                    || NotificationManager
                            .ACTION_INTERRUPTION_FILTER_CHANGED.equals(action)
                    || Intent.ACTION_AIRPLANE_MODE_CHANGED.equals(action)) {
                seedEventState();
                scheduleRefresh();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                // Wake-up: cancel the slow screen-off tick and resume
                // the 1x/s ticker right away instead of waiting out
                // the minute. Prochain événement rafraîchi à
                // l'allumage (décision Vincent 1.8.11), jamais écran
                // éteint.
                handler.removeCallbacks(ticker);
                handler.post(ticker);
                lastEventFetch = 0;
                maybeFetchNextEvent(prefs);
            } else {
                scheduleRefresh();
            }
        }
    };

    private void updateBatteryCache(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) {
            cachedBatteryPct = Math.round(level * 100f / scale);
        }
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        cachedCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        cachedBatteryTempTenths = intent.getIntExtra(
                BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        cachedBatteryVoltageMv = intent.getIntExtra(
                BatteryManager.EXTRA_VOLTAGE, 0);
        batterySeeded = true;
    }

    /** One-shot reads of the event-driven state (start, and on
     *  each relevant broadcast). Never called by the ticker. */
    private void seedEventState() {
        try {
            if (audioManager == null) {
                audioManager = (AudioManager)
                        ctx.getSystemService(Context.AUDIO_SERVICE);
            }
            if (audioManager != null) {
                cachedRingerMode = audioManager.getRingerMode();
            }
        } catch (Exception ignored) {}
        try {
            if (notificationManager == null) {
                notificationManager = (NotificationManager)
                        ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            }
            if (notificationManager != null) {
                int filter = notificationManager
                        .getCurrentInterruptionFilter();
                cachedDnd = filter
                        != NotificationManager.INTERRUPTION_FILTER_ALL
                        && filter
                        != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
            }
        } catch (Exception ignored) {}
        try {
            cachedAirplane = Settings.Global.getInt(
                    ctx.getContentResolver(),
                    Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
        } catch (Exception ignored) {}
        stateSeeded = true;
    }

    private final ConnectivityManager.NetworkCallback wifiCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
            // getSignalStrength() is API 29; minSdk stays 26.
            if (Build.VERSION.SDK_INT >= 29) {
                wifiLevel = wifiLevelFromRssi(caps.getSignalStrength());
            } else {
                refreshWifiLevelFallback();
            }
            handler.post(RingController.this::scheduleRefresh);
        }
        @Override public void onLost(Network network) {
            wifiLevel = 0;
            handler.post(RingController.this::scheduleRefresh);
        }
    };

    private final ConnectivityManager.NetworkCallback cellularCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
            // getSignalStrength() is API 29; before that the poll
            // (API 28) or the legacy listener (API 26-27) feeds it.
            if (Build.VERSION.SDK_INT >= 29) {
                cellularLevel = cellularLevelFromDbm(caps.getSignalStrength());
            } else if (Build.VERSION.SDK_INT >= 28) {
                refreshCellularLevelFallback();
            }
            handler.post(RingController.this::scheduleRefresh);
        }
        @Override public void onLost(Network network) {
            cellularLevel = 0;
            handler.post(RingController.this::scheduleRefresh);
        }
    };


    public void start() {
        if (started) return;
        started = true;
        activeInstance = this;
        stopped = false;
        windowManager = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        connectivity = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (!windowsCreated) {
            addOverlay();
            addTouchZones();
            addPanel();
            windowsCreated = true;
        } else {
            // Restart of the same controller: re-attach the existing
            // windows in creation order, never recreate duplicates.
            for (View view : new java.util.ArrayList<>(windowOrder)) {
                addWindow(windowNamesByView.get(view), view,
                        windowParamsByView.get(view));
            }
        }
        settingsDirty = true;
        weatherCheckForced = true;
        try { prefs.registerOnSharedPreferenceChangeListener(prefsListener); }
        catch (Exception ignored) {}
        seedEventState();
        if (!batterySeeded) {
            try {
                updateBatteryCache(ctx.registerReceiver(null,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
            } catch (Exception ignored) {}
        }
        registerStateReceiver();
        registerNetworkCallbacks();
        registerTorchCallback();
        handler.post(ticker);
    }

    public void stop() {
        if (activeInstance == this) activeInstance = null;
        stopped = true;
        started = false;
        panelVisible = false;
        orbitalShown = false;
        favVisible = false;
        // Purge every pending postDelayed (ticker, window retry,
        // stick debounce, anonymous invalidates) so nothing fires
        // after teardown.
        handler.removeCallbacksAndMessages(null);
        windowRetryPending = false;
        try { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener); }
        catch (Exception ignored) {}
        if (receiverRegistered) {
            try { ctx.unregisterReceiver(stateReceiver); } catch (Exception ignored) {}
            receiverRegistered = false;
        }
        if (connectivity != null) {
            try { connectivity.unregisterNetworkCallback(wifiCallback); } catch (Exception ignored) {}
            try { connectivity.unregisterNetworkCallback(cellularCallback); } catch (Exception ignored) {}
        }
        if (legacySignalRegistered && legacySignalListener != null) {
            try {
                TelephonyManager tm = (TelephonyManager)
                        ctx.getSystemService(Context.TELEPHONY_SERVICE);
                if (tm != null) {
                    tm.listen(legacySignalListener,
                            android.telephony.PhoneStateListener.LISTEN_NONE);
                }
            } catch (Exception ignored) {}
            legacySignalRegistered = false;
            legacySignalListener = null;
        }
        if (torchCallbackRegistered && cameraManager != null) {
            try { cameraManager.unregisterTorchCallback(torchCallback); } catch (Exception ignored) {}
            torchCallbackRegistered = false;
        }
        if (stickAnimator != null) { stickAnimator.cancel(); stickAnimator = null; }
        stickAnimating = false;
        stopAvatarAnimation();
        if (orbitalBgView != null) orbitalBgView.stopPropagation();
        for (OrbitalBriefView v : orbitalViews) v.stopPropagation();
        // Remove every tracked window, including any whose add had
        // failed and was waiting for retry: no orphan overlays.
        java.util.List<View> windows =
                new java.util.ArrayList<>(windowOrder);
        for (View view : windows) removeWindow(view);
        attachedWindows.clear();
        // Params/names/order are kept so start() can re-attach the
        // same windows after a stop without duplicating views.
    }

    private void addOverlay() {
        ringView = new RingView(ctx);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        ringView.setOnApplyWindowInsetsListener((v, insets) -> {
            boolean wasVisible = statusBarInsetVisible;
            int wasTop = statusBarInsetTop;
            if (Build.VERSION.SDK_INT >= 30) {
                statusBarInsetVisible = insets.isVisible(WindowInsets.Type.statusBars());
                statusBarInsetTop = insets.getInsets(WindowInsets.Type.statusBars()).top;
            } else {
                statusBarInsetTop = insets.getSystemWindowInsetTop();
                statusBarInsetVisible = statusBarInsetTop > 0;
            }
            // Détection barre de statut sur événement (1.8.11) :
            // insets changés = géométrie et signaux à relire une
            // fois, au lieu du polling chaque seconde.
            if (statusBarInsetVisible != wasVisible
                    || statusBarInsetTop != wasTop) {
                statusBarDirty = true;
                geometryDirty = true;
                handler.post(RingController.this::scheduleRefresh);
            }
            return insets;
        });
        addWindow("Monocle", ringView, params);
    }

    private void registerStateReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                ctx.registerReceiver(stateReceiver, filter);
            }
            receiverRegistered = true;
        } catch (RuntimeException e) {
            receiverRegistered = false;
            recordFailure(L.t("récepteur état"), e);
        }
    }

    private void registerNetworkCallbacks() {
        if (connectivity != null) {
            try {
                connectivity.registerNetworkCallback(
                        new NetworkRequest.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                        wifiCallback);
            } catch (RuntimeException e) {
                recordFailure("callback Wi-Fi", e);
            }
            try {
                connectivity.registerNetworkCallback(
                        new NetworkRequest.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).build(),
                        cellularCallback);
            } catch (RuntimeException e) {
                recordFailure(L.t("callback réseau mobile"), e);
            }
        }
        // API 26-27: TelephonyManager.getSignalStrength() (API 28)
        // does not exist, so the legacy listener feeds the arc.
        // minSdk 26 is therefore honest, with no NoSuchMethodError.
        if (Build.VERSION.SDK_INT < 28 && !legacySignalRegistered) {
            try {
                TelephonyManager tm = (TelephonyManager)
                        ctx.getSystemService(Context.TELEPHONY_SERVICE);
                if (tm != null) {
                    legacySignalListener =
                            new android.telephony.PhoneStateListener() {
                        @Override public void onSignalStrengthsChanged(
                                SignalStrength signalStrength) {
                            if (signalStrength != null) {
                                cellularLevel = signalStrength.getLevel();
                                handler.post(RingController.this::scheduleRefresh);
                            }
                        }
                    };
                    tm.listen(legacySignalListener,
                            android.telephony.PhoneStateListener
                                    .LISTEN_SIGNAL_STRENGTHS);
                    legacySignalRegistered = true;
                }
            } catch (RuntimeException e) {
                legacySignalRegistered = false;
                legacySignalListener = null;
                recordFailure(L.t("signal mobile API 26-27"), e);
            }
        }
    }

    /** Wi-Fi level before API 29, from the current connection RSSI. */
    private void refreshWifiLevelFallback() {
        try {
            android.net.wifi.WifiManager wifi =
                    (android.net.wifi.WifiManager) ctx.getApplicationContext()
                            .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null && wifi.getConnectionInfo() != null) {
                int rssi = wifi.getConnectionInfo().getRssi();
                wifiLevel = rssi <= -127 ? 0 : wifiLevelFromRssi(rssi);
            }
        } catch (RuntimeException ignored) {}
    }

    /** Cellular level on API 28, where the callback has no dBm. */
    private void refreshCellularLevelFallback() {
        if (Build.VERSION.SDK_INT < 28) return;
        try {
            TelephonyManager tm = (TelephonyManager)
                    ctx.getSystemService(Context.TELEPHONY_SERVICE);
            SignalStrength ss = tm != null ? tm.getSignalStrength() : null;
            if (ss != null) cellularLevel = ss.getLevel();
        } catch (RuntimeException ignored) {}
    }

    private void refresh() {
        if (ringView == null) return;
        if (!screenInteractive()) {
            // Écran éteint (1.8.11) : strict minimum batterie/heure.
            // Ni téléphonie, ni fenêtres, ni touch zones, ni
            // diagnostic, ni calendrier, ni météo : tout repart au
            // refresh d'allumage (ACTION_SCREEN_ON). L'heure se
            // dessine depuis Date dans onDraw, rien à stocker.
            // Cached from ACTION_BATTERY_CHANGED (1.9.6): the
            // screen-off tick no longer queries the sticky intent.
            ringView.battery = cachedBatteryPct;
            ringView.charging = cachedCharging;
            return;
        }
        if (settingsDirty) {
            settingsDirty = false;
            applySettingsSnapshot();
        }
        // Accent tile rebuild, debounced until the accent has
        // settled (glitch hardening, 1.5.0). Checked here, in the
        // dynamic half, because the snapshot only runs on change
        // and would never see the settle moment (1.9.6).
        if (accent != accentTilesApplied
                && System.currentTimeMillis() - accentChangedAt > 1000) {
            accentTilesApplied = accent;
            if (panelVisible && panel != null) {
                applyBriefScale(prefs);
                buildBriefSlots(prefs);
            }
        }
        // Weather due-check throttled (1.9.6): the interval is in
        // minutes, checking every second was pure overhead. A
        // city/interval change forces an immediate check.
        long nowMs = System.currentTimeMillis();
        if (weatherCheckForced || nowMs - lastWeatherCheckMs >= 30000) {
            weatherCheckForced = false;
            lastWeatherCheckMs = nowMs;
            maybeFetchWeather(prefs);
        }
        // Battery from the broadcast cache (1.9.6). Watts/ETA
        // (binder calls) only while the Board shows them; temp
        // and voltage ride the cached intent extras.
        ringView.battery = cachedBatteryPct;
        ringView.charging = cachedCharging;
        chargeWatts = Float.NaN;
        chargeTempC = Float.NaN;
        chargeVoltageV = Float.NaN;
        chargeEtaMs = -1;
        if (cachedCharging && panelVisible) {
            if (cachedBatteryTempTenths != Integer.MIN_VALUE) {
                chargeTempC = cachedBatteryTempTenths / 10f;
            }
            if (cachedBatteryVoltageMv > 0) {
                chargeVoltageV = cachedBatteryVoltageMv / 1000f;
            }
            try {
                if (batteryManager == null) {
                    batteryManager = (BatteryManager)
                            ctx.getSystemService(Context.BATTERY_SERVICE);
                }
                if (batteryManager != null) {
                    long currentUa = batteryManager.getLongProperty(
                            BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    if (currentUa != Long.MIN_VALUE && currentUa != 0
                            && cachedBatteryVoltageMv > 0) {
                        // Sign convention varies by OEM: magnitude.
                        chargeWatts = Math.abs(currentUa) / 1_000_000f
                                * (cachedBatteryVoltageMv / 1000f);
                    }
                    if (Build.VERSION.SDK_INT >= 28) {
                        chargeEtaMs =
                                batteryManager.computeChargeTimeRemaining();
                    }
                }
            } catch (Exception ignored) {}
        }

        ringView.wifiLevel = wifiLevel;
        boolean airplaneNow = cachedAirplane;
        // Cellular: poll TelephonyManager directly. The network callback only
        // fires for the active data network, so on Wi-Fi it never reports the
        // mobile signal and the arc stayed empty. Airplane mode forces
        // zero (1.7.7). Conso (1.8.11) : relu toutes les 3 s écran
        // allumé, largement suffisant pour un arc ; sortie du mode
        // avion = relecture immédiate.
        if (airplaneNow) {
            cellularLevel = 0;
            lastSignalPollMs = 0;
        } else if (ctx.checkSelfPermission(
                android.Manifest.permission.READ_PHONE_STATE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Refus téléphone: arc réseau à zéro, tout le reste
            // fonctionne (dégradation gracieuse).
            cellularLevel = 0;
        } else if (Build.VERSION.SDK_INT >= 28
                && System.currentTimeMillis() - lastSignalPollMs >= 3000) {
            // getSignalStrength() is API 28; before that the legacy
            // PhoneStateListener maintains cellularLevel.
            lastSignalPollMs = System.currentTimeMillis();
            refreshCellularLevelFallback();
        }
        ringView.cellularLevel = cellularLevel;

        ringView.ringerMode = cachedRingerMode;
        ringView.airplane = airplaneNow;
        ringView.dnd = cachedDnd;

        if (statusBarDirty) {
            statusBarDirty = false;
            // Multi-signal status bar detection, sur événement
            // seulement (1.8.11) : changement d'insets ou de fenêtres,
            // plus de polling chaque seconde. Diagnostic idem :
            // reconstruit uniquement lors d'une redétection.
            boolean insetSignal = statusBarInsetVisible;
            boolean rootSignal = false;
            boolean metricsSignal = false;
            boolean windowsSignal = false;
            int windowsCount = -1;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    WindowInsets root = ringView.getRootWindowInsets();
                    if (root != null) rootSignal = root.isVisible(WindowInsets.Type.statusBars());
                } catch (Exception ignored) {}
                try {
                    WindowInsets metrics = windowManager.getCurrentWindowMetrics().getWindowInsets();
                    metricsSignal = metrics.isVisible(WindowInsets.Type.statusBars())
                            || metrics.getInsets(WindowInsets.Type.statusBars()).top > 0;
                } catch (Exception ignored) {}
            }
            try {
                if (ctx instanceof android.accessibilityservice.AccessibilityService) {
                    java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows =
                            ((android.accessibilityservice.AccessibilityService) ctx).getWindows();
                    windowsCount = windows != null ? windows.size() : -1;
                    if (windows != null) {
                        android.graphics.Rect bounds = new android.graphics.Rect();
                        float density = ctx.getResources().getDisplayMetrics().density;
                        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
                        for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
                            window.getBoundsInScreen(bounds);
                            CharSequence title = window.getTitle();
                            if ((window.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM
                                    && bounds.top <= 2 && bounds.height() > 0
                                    && bounds.height() < 80 * density
                                    && bounds.width() > screenWidth / 2)
                                    || (title != null && title.toString().toLowerCase().contains("status"))) {
                                windowsSignal = true;
                                break;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
            statusBarPresentCached = insetSignal || rootSignal || metricsSignal || windowsSignal;
            boolean statusBarPresent = statusBarPresentCached;
            if (cachedKeepFullscreen) {
                fullscreenHidden = false;
            } else {
                fullscreenHidden = !statusBarPresent;
            }
            writeWindowsDump(prefs,
                    L.t("barre de statut présente : ") + statusBarPresent
                            + L.t("\nsignaux insets/racine/métriques/fenêtres : ")
                            + insetSignal + "/" + rootSignal + "/" + metricsSignal + "/" + windowsSignal
                            + L.t("\nfenêtres vues : ") + windowsCount
                            + L.t("\ninset haut : ") + statusBarInsetTop + L.t(" px\nréseau mobile lu : niveau ") + cellularLevel + L.t("/4\nWi-Fi lu : niveau ") + wifiLevel + L.t("/4\nluminosité : ") + Prefs.stringValue(prefs, "brightnessDiag", L.t("pas encore testée"))
                            + L.t("\nstick caméra : toujours actif, rotation ")
                            + Math.round(stickDeg) + "°", false);
        }
        boolean keepFs = cachedKeepFullscreen;
        if (keepFs) {
            fullscreenHidden = false;
        } else if (lastKeepFullscreen == null || lastKeepFullscreen) {
            // Bascule du réglage : appliquer la valeur cachée tout
            // de suite, sans attendre un événement. Entre
            // événements, fullscreenHidden reste tel que posé par
            // la dernière détection ou onWindowsChanged.
            fullscreenHidden = !statusBarPresentCached;
        }
        lastKeepFullscreen = keepFs;
        boolean enabled = cachedEnabled && !fullscreenHidden;
        if (enabled != lastIslandVisible) {
            lastIslandVisible = enabled;
            if (enabled) {
                ringView.setVisibility(View.VISIBLE);
                ringView.setAlpha(0f);
                ringView.animate().alpha(1f).setDuration(animDuration(220)).start();
            } else {
                ringView.animate().alpha(0f).setDuration(animDuration(180))
                        .withEndAction(() -> ringView.setVisibility(View.GONE)).start();
            }
        } else if (enabled) {
            ringView.setVisibility(View.VISIBLE);
        }
        if (!enabled || !cachedBriefEnabled) hidePanel();
        positionAroundCutout(prefs);
        applyAntiBurnIn();
        ringView.invalidate();
        // Charging pulse animates itself at ~60 fps from onDraw
        // (postInvalidateDelayed(16)); the four extra invalidates the
        // ticker used to schedule here were redundant (audit
        // 2026-12-17).
        updatePanel();
    }

    /** The settings half of refresh(): every preference read and
     *  RingView field assignment, run only when a relevant key
     *  changed (or at start). Dynamic values (battery, signal,
     *  ringer, DND, clock) stay in refresh() every second. */
    private void applySettingsSnapshot() {
        ringView.showPercent = Prefs.boolValue(prefs, "showPercent", true);
        ringView.showTime = Prefs.boolValue(prefs, "showTime", true);
        ringView.showWifi = Prefs.boolValue(prefs, "showWifi", true);
        ringView.showCellular = Prefs.boolValue(prefs, "showCellular", true);
        ringView.showSound = Prefs.boolValue(prefs, "showSound", true);
        ringView.showMode = Prefs.boolValue(prefs, "showMode", true);
        ringView.showWeekday = Prefs.boolValue(prefs, "showWeekday", true);
        ringView.weekdayRight = Prefs.boolValue(prefs, "weekdayRight", false);
        for (int i = 0; i < 9; i++) ringView.elementOrder[i] = Prefs.intValue(prefs, "order" + i, i);
        ringView.wifiRight = Prefs.boolValue(prefs, "wifiRight", false);
        ringView.cellularRight = Prefs.boolValue(prefs, "cellularRight", true);
        ringView.timeRight = Prefs.boolValue(prefs, "timeRight", false);
        ringView.batteryRight = Prefs.boolValue(prefs, "batteryRight", true);
        ringView.soundRight = Prefs.boolValue(prefs, "soundRight", false);
        ringView.modeRight = Prefs.boolValue(prefs, "modeRight", true);
        ringView.showDate = Prefs.boolValue(prefs, "showDate", true);
        ringView.dateRight = Prefs.boolValue(prefs, "dateRight", false);
        ringView.showWeather = Prefs.boolValue(prefs, "showWeather", true);
        ringView.weatherRight = Prefs.boolValue(prefs, "weatherRight", true);
        ringView.weatherTemp = Prefs.stringValue(prefs, "weatherTemp", "--°");
        ringView.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        ringView.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        // Calendrier (1.8.11) : plus de refresh dans le ticker.
        // Rafraîchi à l'allumage écran et à l'ouverture du Board
        // seulement (décision Vincent).
        int newAccent = Accent.color(prefs);
        boolean accentChanged = newAccent != accent;
        accent = newAccent;
        ringView.accent = accent;
        ringView.dateColor = Accent.dateColor(prefs);
        ringView.dateFrame = Prefs.boolValue(prefs, "dateFrame", true);
        if (accentChanged) accentChangedAt = System.currentTimeMillis();
        if (accentChanged) {
            if (briefBrightness != null) {
                briefBrightness.setProgressTintList(
                        android.content.res.ColorStateList.valueOf(accent));
                briefBrightness.setThumbTintList(
                        android.content.res.ColorStateList.valueOf(accent));
            }
            if (briefSliderRow != null) {
                for (int i = 0; i < briefSliderRow.getChildCount(); i++) {
                    briefSliderRow.getChildAt(i).invalidate();
                }
            }
            if (panelVisible) updatePanel();
            if (briefGearIcon != null) briefGearIcon.invalidate();
            if (orbitalBgView != null) orbitalBgView.setAccent(accent);
            if (avatarView != null) avatarView.setAccent(accent);
            for (OrbitalBriefView v : orbitalViews) v.setAccent(accent);
        }
        ringView.thicknessDp = Prefs.floatValue(prefs, "thickness", 3.2f);
        ringView.showIsland = Prefs.boolValue(prefs, "showIsland", true);
        ringView.waistOn = Prefs.boolValue(prefs, "waistOn", true);
        ringView.symmetricMonocle = Prefs.boolValue(prefs, "symmetricMonocle", false);
        ringView.showRing = Prefs.boolValue(prefs, "showRing", true);
        ringView.ringDrainDirection = Prefs.intValue(prefs,
                "ringDrainDirection", 1);
        ringView.arcStyle = Prefs.intValue(prefs, "arcStyle", 0);
        ringView.monocleAnim = Prefs.boolValue(prefs, "monocleAnim", true);
        ringView.ringAnim = Prefs.boolValue(prefs, "ringAnim", true);
        ringView.monocleAnimMs = Math.round(Prefs.floatValue(prefs, "monocleAnimMs", 1200f));
        ringView.ringAnimMs = Math.round(Prefs.floatValue(prefs, "ringAnimMs", 2400f));
        ringView.pulsePeriodMs = Math.round(
                Prefs.floatValue(prefs, "pulsePeriodSec", 5.2f) * 1000f);
        ringView.animFps = Prefs.animFpsValue(prefs);
        ringView.itemOutline = Prefs.boolValue(prefs, "itemOutline", false);
        ringView.haloIntensity = 0f;
        ringView.islandAlpha = Math.max(0, Math.min(255,
                Math.round(Prefs.floatValue(prefs, "islandAlpha", 65f) * 2.55f)));
        ringView.islandCorner = Prefs.floatValue(prefs, "islandCorner", 76f);
        ringView.itemSpacingPct = RingView.itemSpacingPct(prefs);
        ringView.edgeMargin = Prefs.floatValue(prefs, "edgeMargin", 8.5f);
        ringView.haloPct = 0f;
        ringView.ringReliefPct = Prefs.floatValue(prefs, "ringReliefPct", 40f);
        ringView.batteryGradient = Prefs.boolValue(prefs, "batteryGradient", true);
        ringView.gradientCurrentStateOnly = Prefs.boolValue(prefs, "gradientCurrentStateOnly", false);
        ringView.wifiGradient = Prefs.boolValue(prefs, "wifiGradient", true);
        ringView.cellularGradient = Prefs.boolValue(prefs, "cellularGradient", true);
        ringView.batteryLow = Prefs.intValue(prefs, "batteryLow", ringView.batteryLow);
        ringView.batteryMid = Prefs.intValue(prefs, "batteryMid", ringView.batteryMid);
        ringView.batteryHigh = Prefs.intValue(prefs, "batteryHigh", ringView.batteryHigh);
        ringView.wifiLow = Prefs.intValue(prefs, "wifiLow", ringView.wifiLow);
        ringView.wifiMid = Prefs.intValue(prefs, "wifiMid", ringView.wifiMid);
        ringView.wifiHigh = Prefs.intValue(prefs, "wifiHigh", ringView.wifiHigh);
        ringView.cellularLow = Prefs.intValue(prefs, "cellularLow", ringView.cellularLow);
        ringView.cellularMid = Prefs.intValue(prefs, "cellularMid", ringView.cellularMid);
        ringView.cellularHigh = Prefs.intValue(prefs, "cellularHigh", ringView.cellularHigh);
        cachedKeepFullscreen = Prefs.boolValue(prefs, "keepFullscreen", true);
        cachedEnabled = Prefs.boolValue(prefs, "enabled", false);
        cachedBriefEnabled = Prefs.boolValue(prefs, "briefEnabled", true);
        cachedOffsetXDp = Prefs.floatValue(prefs, "offsetX", 0f);
        cachedOffsetYDp = Prefs.floatValue(prefs, "offsetY", 0f);
        cachedRadiusExtra = Prefs.floatValue(prefs, "radiusExtra", 2.5f);
        settingsVersion++;
    }

    /** Anti-burn-in for the Board left open in overlay (Heritage
     *  panel, Orbital windows, avatar, gear, favorites): same
     *  imperceptible ~2 px horizontal / 1.4 px vertical,
     *  4-minute drift as the Monocle, applied as view translation
     *  on the existing 1 s ticker. Zero extra frame; reset to 0
     *  when the Board is hidden. */
    private void applyAntiBurnIn() {
        float dx = 0f, dy = 0f;
        if (panelVisible) { // anti-marquage toujours actif, sans option (1.8.6)
            double phase = 2.0 * Math.PI
                    * (System.currentTimeMillis() % 240000L) / 240000.0;
            dx = (float) (2.0 * Math.sin(phase));
            dy = (float) (1.4 * Math.cos(phase));
        }
        burnDx = dx; burnDy = dy;
        if (panel != null) { panel.setTranslationX(dx); panel.setTranslationY(dy); }
        if (favPanel != null) { favPanel.setTranslationX(dx); favPanel.setTranslationY(dy); }
        if (briefGear != null) { briefGear.setTranslationX(dx); briefGear.setTranslationY(dy); }
        if (orbitalBgView != null) {
            orbitalBgView.setTranslationX(dx);
            orbitalBgView.setTranslationY(dy);
        }
        for (OrbitalBriefView v : orbitalViews) {
            v.setTranslationX(dx); v.setTranslationY(dy);
        }
        // Orb translation is only the anti-burn-in drift (plus the
        // click pulse scale), refreshed here on the 1 s ticker.
        if (avatarView != null) applyAvatarTransform();
    }

    /** Charging detail line, e.g. L.t("12,4 W · 31 °C · plein dans
     *  42 min"); empty parts dropped, "En charge" fallback. Fixed
     *  80 % threshold: once reached while still charging, the line
     *  says so (the ring already pulses); no extra setting. */
    private String chargeDetail() {
        if (ringView == null || !ringView.charging) return "";
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (!Float.isNaN(chargeWatts) && chargeWatts > 0.05f) {
            parts.add(String.format(L.locale(),
                    "%.1f W", chargeWatts));
        }
        if (!Float.isNaN(chargeTempC)) {
            parts.add(Math.round(chargeTempC) + " °C");
        }
        if (chargeEtaMs > 0) {
            long min = Math.round(chargeEtaMs / 60000.0);
            parts.add(min < 60 ? L.t("plein dans ") + min + " min"
                    : L.t("plein dans ") + (min / 60) + L.t(" h ")
                            + String.format(L.locale(),
                                    "%02d", min % 60));
        }
        if (ringView.battery >= 80 && ringView.battery < 100) {
            parts.add(L.t("seuil 80 % atteint"));
        }
        return parts.isEmpty() ? L.t("En charge")
                : String.join(" · ", parts);
    }

    /** Infos de charge Orbital (1.8.11), priorité Vincent :
     *  température, temps de charge restant, voltage, puis watts
     *  si la place le permet. Format court pour tenir sur l'orbe
     *  et le filin ; Heritage garde chargeDetail() inchangé. */
    private String orbitalChargeDetail() {
        if (ringView == null || !ringView.charging) return "";
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (!Float.isNaN(chargeTempC)) {
            parts.add(Math.round(chargeTempC) + " °C");
        }
        if (chargeEtaMs > 0) {
            long min = Math.round(chargeEtaMs / 60000.0);
            parts.add(min < 60 ? min + " min"
                    : (min / 60) + L.t(" h ") + String.format(
                            L.locale(), "%02d", min % 60));
        }
        if (!Float.isNaN(chargeVoltageV) && chargeVoltageV > 0) {
            parts.add(String.format(L.locale(),
                    "%.1f V", chargeVoltageV));
        }
        if (!Float.isNaN(chargeWatts) && chargeWatts > 0.05f) {
            parts.add(String.format(L.locale(),
                    "%.1f W", chargeWatts));
        }
        if (ringView.battery >= 80 && ringView.battery < 100) {
            parts.add(L.t("seuil 80 %"));
        }
        return parts.isEmpty() ? L.t("En charge")
                : String.join(" · ", parts);
    }

    private void positionAroundCutout(SharedPreferences prefs) {
        float density = ctx.getResources().getDisplayMetrics().density;
        float offsetX = cachedOffsetXDp * density;
        float offsetY = cachedOffsetYDp * density;
        float radiusExtra = cachedRadiusExtra;

        // Géométrie cachée (1.8.11) : cutout et dimensions relus
        // seulement sur événement (insets/fenêtres/rotation), les
        // offsets de calibrage restent appliqués à chaque refresh.
        Rect cutout = cachedCutout;
        int metricsW = ctx.getResources().getDisplayMetrics().widthPixels;
        int metricsH = ctx.getResources().getDisplayMetrics().heightPixels;
        if (cachedScreenW > 0 && cachedScreenH > 0
                && (cachedScreenW != metricsW || cachedScreenH != metricsH)) {
            // Rotation / fold / density change, even if no insets or
            // window event arrived first.
            geometryDirty = true;
            statusBarDirty = true;
        }
        int screenWidth = cachedScreenW > 0 ? cachedScreenW : metricsW;
        int screenHeight = cachedScreenH > 0 ? cachedScreenH : metricsH;
        if (geometryDirty && Build.VERSION.SDK_INT < 30) {
            // No WindowMetrics cutout before API 30: drop the stale
            // rect and use the centred fallback at current size.
            cutout = null;
            cachedCutout = null;
            cachedScreenW = metricsW;
            cachedScreenH = metricsH;
            screenWidth = metricsW;
            screenHeight = metricsH;
            geometryDirty = false;
        }
        if (geometryDirty && Build.VERSION.SDK_INT >= 30 && windowManager != null) {
            cutout = null;
            try {
                WindowInsets insets = windowManager.getCurrentWindowMetrics().getWindowInsets();
                android.graphics.Rect bounds =
                        windowManager.getCurrentWindowMetrics().getBounds();
                screenWidth = bounds.width();
                screenHeight = bounds.height();
                if (insets.getDisplayCutout() != null) {
                    // Any edge: in landscape the hole sits mid side-edge,
                    // so the old top-only filter lost it. Pick the rect
                    // whose centre is closest to an edge.
                    int bestEdge = Integer.MAX_VALUE;
                    for (Rect r : insets.getDisplayCutout().getBoundingRects()) {
                        if (r.width() <= 0 || r.height() <= 0) continue;
                        int edge = Math.min(
                                Math.min(r.centerX(), screenWidth - r.centerX()),
                                Math.min(r.centerY(), screenHeight - r.centerY()));
                        if (edge < bestEdge) { bestEdge = edge; cutout = r; }
                    }
                }
            } catch (Exception ignored) {}
            cachedCutout = cutout;
            cachedScreenW = screenWidth;
            cachedScreenH = screenHeight;
            geometryDirty = false;
        }

        // Stick-to-camera: counter-rotate around the hole so the capsule
        // stays exactly as in portrait along the physical top edge.
        // Ground truth is which edge the hole is on, not the rotation
        // constant (whose sign conventions vary by vendor).
        float targetDeg = 0f;
        if (cutout != null) {
            int dLeft = cutout.centerX(), dRight = screenWidth - cutout.centerX();
            int dTop = cutout.centerY(), dBottom = screenHeight - cutout.centerY();
            int nearest = Math.min(Math.min(dLeft, dRight), Math.min(dTop, dBottom));
            if (nearest == dLeft) targetDeg = -90f;
            else if (nearest == dRight) targetDeg = 90f;
            else if (nearest == dBottom) targetDeg = 180f;
        }
        if (targetDeg != stickDeg && targetDeg != stickPendingDeg) {
            // Debounce the flip, then animate to the settled angle.
            stickPendingDeg = targetDeg;
            handler.removeCallbacks(stickApply);
            handler.postDelayed(stickApply, 120);
        } else if (targetDeg == stickDeg && !stickAnimating) {
            stickPendingDeg = targetDeg;
            handler.removeCallbacks(stickApply);
        }
        ringView.stickRotationDeg = stickDeg;
        // Calibration offsets live in the portrait frame: rotate them too.
        double stickRad = Math.toRadians(stickDeg);
        float rotOffsetX = (float) (offsetX * Math.cos(stickRad)
                - offsetY * Math.sin(stickRad));
        float rotOffsetY = (float) (offsetX * Math.sin(stickRad)
                + offsetY * Math.cos(stickRad));

        if (cutout != null) {
            ringView.centerX = cutout.centerX() + rotOffsetX;
            ringView.centerY = cutout.centerY() + rotOffsetY;
            ringView.radiusDp = (Math.max(cutout.width(), cutout.height()) / 2f) / density + radiusExtra;
        } else {
            // Fallback: centred punch-hole near the top (Galaxy S25 style).
            ringView.centerX = screenWidth / 2f + offsetX;
            ringView.centerY = 30f * density + offsetY;
            ringView.radiusDp = 14f + radiusExtra;
        }
        if (!stickAnimating) {
            // Touch-zone layout only when something it depends on
            // changed (1.9.6): settings, geometry, stick angle or
            // visibility state. place() already skipped the IPC;
            // this skips the layout math + visibility writes too.
            String signature = settingsVersion + "|" + ringView.centerX
                    + "|" + ringView.centerY + "|" + ringView.radiusDp
                    + "|" + stickDeg + "|" + cachedEnabled
                    + "|" + fullscreenHidden;
            if (!signature.equals(lastTouchSignature)) {
                lastTouchSignature = signature;
                positionTouchZones(prefs);
            }
        }
    }

    private WindowManager.LayoutParams touchParams(int size) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        return params;
    }

    private void addTouchZones() {
        int size = Math.round(34 * ctx.getResources().getDisplayMetrics().density);
        soundTouch = new View(ctx);
        timeTouch = new View(ctx);
        batteryTouch = new View(ctx);
        dateTouch = new View(ctx);
        weatherTouch = new View(ctx);
        centerTouch = new View(ctx);
        symmetricTouch = new View(ctx);
        soundTouch.setOnClickListener(v -> { cycleRingerMode(ctx); refresh(); });
        timeTouch.setOnClickListener(v -> openClock(ctx));
        batteryTouch.setOnClickListener(v -> openBatterySettings(ctx));
        dateTouch.setOnClickListener(v -> openCalendar(ctx));
        weatherTouch.setOnClickListener(v -> onWeatherClick(false));
        View.OnTouchListener centerListener = (v, event) -> {
            if (!Prefs.boolValue(prefs, "brightnessSlider", false)) {
                if (event.getAction() == android.view.MotionEvent.ACTION_UP) togglePanel();
                return true;
            }
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    gestureDownX = event.getRawX();
                    gestureDownY = event.getRawY();
                    gestureMoved = false;
                    try {
                        gestureStartAdj = Settings.System.getFloat(ctx.getContentResolver(),
                                "screen_brightness_adj", 0f);
                        gestureStartBrightness = Settings.System.getInt(ctx.getContentResolver(),
                                Settings.System.SCREEN_BRIGHTNESS, 128);
                    } catch (Exception ignored) {}
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    // Slide along the capsule axis (vertical in stick mode).
                    double rad = Math.toRadians(stickDeg);
                    float dx = (float) ((event.getRawX() - gestureDownX) * Math.cos(rad)
                            + (event.getRawY() - gestureDownY) * Math.sin(rad));
                    float density = ctx.getResources().getDisplayMetrics().density;
                    if (Math.abs(dx) > 12 * density) {
                        gestureMoved = true;
                        // Bêta 1.5.5, softer drag per Vincent: dead zone
                        // compensated so the gesture starts at 0 instead
                        // of jumping ~5.5 %, and full scale over 275 dp
                        // instead of 220 (-20 % sensitivity). The 12 dp
                        // tap/Board threshold itself is unchanged.
                        float useful = Math.signum(dx) * (Math.abs(dx) - 12 * density);
                        float frac = useful / (275f * density);
                        showBrightnessHud(Math.max(1, Math.min(255,
                                Math.round(gestureStartBrightness + frac * 255f))));
                        adjustBrightness(useful);
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (!gestureMoved) togglePanel();
                    else hideBrightnessHudSoon();
                    return true;
                default:
                    return false;
            }
        };
        centerTouch.setOnTouchListener(centerListener);
        // Symmetric Monocle (1.7.24): the empty extension on the short
        // side behaves exactly like the capsule centre — tap opens the
        // Board, drag slides brightness when the slider is on.
        symmetricTouch.setOnTouchListener(centerListener);
        soundParams = touchParams(size);
        timeParams = touchParams(size);
        batteryParams = touchParams(size);
        dateParams = touchParams(size);
        weatherParams = touchParams(size);
        centerParams = touchParams(size);
        symmetricParams = touchParams(size);
        // Each zone isolated: one failed add must not deprive the
        // following zones (capsule visible but untouchable).
        addWindow("zone son", soundTouch, soundParams);
        addWindow("zone heure", timeTouch, timeParams);
        addWindow("zone batterie", batteryTouch, batteryParams);
        addWindow("zone date", dateTouch, dateParams);
        addWindow("zone météo", weatherTouch, weatherParams);
        addWindow("zone centre", centerTouch, centerParams);
        addWindow("zone symétrique", symmetricTouch, symmetricParams);
    }

    private void place(View view, WindowManager.LayoutParams params, float cx, float cy, int w, int h) {
        if (view == null || params == null) return;
        int x = Math.round(cx - w / 2f);
        int y = Math.round(cy - h / 2f);
        // Conso (1.8.11) : updateViewLayout (IPC WindowManager)
        // seulement si la position/taille a réellement changé,
        // plus 7 fois par seconde à vide.
        if (isAttached(view) && params.width == w && params.height == h
                && params.x == x && params.y == y) return;
        params.width = w;
        params.height = h;
        params.x = x;
        params.y = y;
        updateWindow(view, params);
    }

    /** Place a touch zone along the capsule axis. In stick mode the axis
     *  runs along the side edge: centre follows the counter-rotation and
     *  width/height swap at 90 degrees. Portrait is the plain case. */
    private void placeStick(View view, WindowManager.LayoutParams params,
                            float cx, float cy, float alongPx, int alongSize, int acrossSize) {
        double rad = Math.toRadians(stickDeg);
        float ux = (float) Math.cos(rad), uy = (float) Math.sin(rad);
        boolean sideways = Math.abs(stickDeg) == 90f;
        place(view, params, cx + ux * alongPx, cy + uy * alongPx,
                sideways ? acrossSize : alongSize,
                sideways ? alongSize : acrossSize);
    }

    private void positionTouchZones(SharedPreferences prefs) {
        float density = ctx.getResources().getDisplayMetrics().density;
        int size = Math.round(34 * density);
        float cx = ringView.centerX, cy = ringView.centerY;
        float r = ringView.radiusDp * density;
        int h = Math.round(r * 2 + 6 * density);
        // Mirror RingView's ordered per-side layout (approx. widths in dp).
        float rDp = ringView.radiusDp;
        boolean[] shown = {ringView.showWifi, ringView.showCellular, ringView.showTime,
                ringView.showPercent, ringView.showDate, ringView.showWeekday,
                ringView.showSound, ringView.showMode, ringView.showWeather};
        boolean[] rightSide = {ringView.wifiRight, ringView.cellularRight, ringView.timeRight,
                ringView.batteryRight, ringView.dateRight, ringView.weekdayRight,
                ringView.soundRight, ringView.modeRight, ringView.weatherRight};
        float[] widths = {0, 0, 34, 28, 24, 30, 25, 25, 46};
        // Miroir de RingView (1.8.10) : l'espacement % choisit
        // l'écart entre éléments textuels/icônes (encombrement),
        // chaque côté indépendant ; rayon des arcs fixe, marge
        // minimale seule, jamais fonction de l'espacement.
        float spacing = RingView.spacingGapDp(RingView.itemSpacingPct(prefs));
        float arcGap = RingView.MIN_ARC_GAP_DP;
        boolean symmetricLayout = Prefs.boolValue(prefs, "symmetricMonocle", false);
        float[] offsets = new float[9];
        float[] boxInnerDp = new float[9];
        float[] boxOuterDp = new float[9];
        boolean[] fixedItem = new boolean[9];
        @SuppressWarnings("unchecked")
        java.util.List<Integer>[] idsPerSide = new java.util.List[2];
        float[] cursorDp = new float[2];
        float leftCursorDp = rDp + 2.5f, rightCursorDp = rDp + 2.5f;
        for (int side = 0; side < 2; side++) {
            boolean right = side == 1;
            java.util.List<Integer> ids = new java.util.ArrayList<>();
            for (int id = 0; id < 9; id++) if (shown[id] && rightSide[id] == right) ids.add(id);
            ids.sort((a, b) -> Integer.compare(ringView.elementOrder[a], ringView.elementOrder[b]));
            idsPerSide[side] = ids;
            int arcsOnSide = 0;
            for (int id : ids) if (id < 2) arcsOnSide++;
            int arcIndex = 0;
            float cursor = rDp + 2.5f;
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                float before = cursor;
                if (id < 2) {
                    boolean concentric = i == 0 || arcsOnSide == 2;
                    // Boîte réservée fixe (1.3.0) : indépendante
                    // du curseur d'épaisseur, comme RingView.
                    float arcOuterDp = rDp
                            + RingView.ARC_REF_THICKNESS_DP / 2f
                            + arcGap + 1.4f + 3.4f;
                    if (i == 0 && arcsOnSide == 1) cursor = arcOuterDp;
                    else if (i < 2 && arcsOnSide == 2 && arcIndex < 2 && (i == 0 || ids.get(0) < 2))
                        cursor = arcIndex == 0 ? arcOuterDp
                                : arcOuterDp + 1.4f + arcGap;
                    else cursor += 7 + spacing * 2;
                    arcIndex++;
                    // Boîte visuelle approchée, comme RingView.
                    boxInnerDp[id] = concentric ? before
                            : before + 5 + spacing;
                    boxOuterDp[id] = cursor;
                    fixedItem[id] = concentric;
                    offsets[id] = cursor;
                } else if (id < 6 || id == 8) {
                    boxInnerDp[id] = cursor + 5 + spacing;
                    offsets[id] = boxInnerDp[id] + widths[id] / 2f;
                    cursor += 5 + spacing + widths[id];
                    boxOuterDp[id] = cursor;
                } else {
                    boxInnerDp[id] = cursor;
                    offsets[id] = cursor + 17 + spacing / 2f;
                    cursor += 25 + spacing;
                    boxOuterDp[id] = cursor;
                }
            }
            cursorDp[side] = cursor;
            if (side == 0) leftCursorDp = cursor; else rightCursorDp = cursor;
        }
        // Symétrie cochée : miroir de RingView — le côté le plus
        // occupé dicte la largeur, le côté plus vide répartit le
        // surplus équitablement entre ses espacements.
        float[] distributedDp = {leftCursorDp, rightCursorDp};
        if (symmetricLayout) {
            float targetDp = Math.max(leftCursorDp, rightCursorDp);
            for (int side = 0; side < 2; side++) {
                float extra = targetDp - cursorDp[side];
                java.util.List<Integer> ids = idsPerSide[side];
                if (extra <= 0f || ids.isEmpty()) continue;
                int gaps = 0;
                for (int i = 0; i < ids.size(); i++) {
                    if (!fixedItem[ids.get(i)] && (i > 0 || ids.size() == 1)) gaps++;
                }
                if (gaps == 0) continue;
                float perGap = extra / gaps;
                float shift = 0f;
                for (int i = 0; i < ids.size(); i++) {
                    int id = ids.get(i);
                    if (!fixedItem[id] && (i > 0 || ids.size() == 1)) {
                        shift += perGap;
                    }
                    if (shift != 0f && !fixedItem[id]) {
                        offsets[id] += shift;
                        boxInnerDp[id] += shift;
                        boxOuterDp[id] += shift;
                    }
                }
                distributedDp[side] = targetDp;
            }
        }
        capsuleLeftDp = leftCursorDp;
        capsuleRightDp = rightCursorDp;
        placeStick(soundTouch, soundParams, cx, cy, (ringView.soundRight ? 1 : -1) * offsets[6] * density, size, h);
        placeStick(timeTouch, timeParams, cx, cy, (ringView.timeRight ? 1 : -1) * offsets[2] * density, Math.round(42*density), h);
        placeStick(batteryTouch, batteryParams, cx, cy, (ringView.batteryRight ? 1 : -1) * offsets[3] * density, Math.round(46*density), h);
        placeStick(dateTouch, dateParams, cx, cy, (ringView.dateRight ? 1 : -1) * offsets[4] * density, Math.round(34*density), h);
        placeStick(weatherTouch, weatherParams, cx, cy, (ringView.weatherRight ? 1 : -1) * offsets[8] * density, Math.round(52*density), h);
        boolean slider = Prefs.boolValue(prefs, "brightnessSlider", false);
        if (slider) {
            float effLeftDp = symmetricLayout
                    ? Math.max(capsuleLeftDp, capsuleRightDp) : capsuleLeftDp;
            float effRightDp = symmetricLayout
                    ? Math.max(capsuleLeftDp, capsuleRightDp) : capsuleRightDp;
            float widthDp = effLeftDp + effRightDp + 20;
            placeStick(centerTouch, centerParams, cx, cy,
                    (effRightDp - effLeftDp) / 2f * density,
                    Math.round(widthDp * density), h);
        } else {
            placeStick(centerTouch, centerParams, cx, cy, 0,
                    Math.round(r*2 + 30*density), h);
        }
        // Symmetric empty zone: from the short side's extent to the
        // mirrored long extent (plus edge margin, like the background).
        boolean symmetric = symmetricLayout;
        float shortDp = Math.min(capsuleLeftDp, capsuleRightDp);
        float longDp = Math.max(capsuleLeftDp, capsuleRightDp);
        // La zone vide tactile ne couvre que ce que la répartition
        // symétrique a laissé vide : les éléments gardent leurs
        // propres zones, au-dessus desquelles elle ne doit pas
        // passer (elle est ajoutée en dernier, donc au premier plan).
        float distributedShortDp = capsuleLeftDp < capsuleRightDp
                ? distributedDp[0] : distributedDp[1];
        float emptyInnerDp = Math.max(shortDp, distributedShortDp);
        if (symmetric && longDp - shortDp > 0.5f) {
            float sign = capsuleLeftDp < capsuleRightDp ? -1f : 1f;
            float outerDp = longDp + Prefs.floatValue(prefs, "edgeMargin", 8.5f);
            if (outerDp - emptyInnerDp > 0.5f) {
                placeStick(symmetricTouch, symmetricParams, cx, cy,
                        sign * (emptyInnerDp + outerDp) / 2f * density,
                        Math.round((outerDp - emptyInnerDp) * density), h);
            }
        }
        boolean enabled = Prefs.boolValue(prefs, "enabled", false) && !fullscreenHidden;
        boolean sliderOn = Prefs.boolValue(prefs, "brightnessSlider", false);
        if (soundTouch != null) soundTouch.setVisibility(enabled && !sliderOn && ringView.showSound ? View.VISIBLE : View.GONE);
        if (timeTouch != null) timeTouch.setVisibility(enabled && !sliderOn && ringView.showTime ? View.VISIBLE : View.GONE);
        if (batteryTouch != null) batteryTouch.setVisibility(enabled && !sliderOn && ringView.showPercent ? View.VISIBLE : View.GONE);
        if (dateTouch != null) dateTouch.setVisibility(enabled && !sliderOn && ringView.showDate ? View.VISIBLE : View.GONE);
        if (weatherTouch != null) weatherTouch.setVisibility(enabled && !sliderOn && ringView.showWeather ? View.VISIBLE : View.GONE);
        if (centerTouch != null) centerTouch.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (symmetricTouch != null) symmetricTouch.setVisibility(
                enabled && symmetric && longDp - shortDp > 0.5f
                        && longDp + Prefs.floatValue(prefs, "edgeMargin", 8.5f)
                                - emptyInnerDp > 0.5f
                        ? View.VISIBLE : View.GONE);
        if (Prefs.floatValue(prefs, "geoCy", -1f) != cy
                || Prefs.floatValue(prefs, "geoR", -1f) != r) {
            prefs.edit().putFloat("geoCy", cy)
                    .putFloat("geoR", r).apply();
        }
    }


    private void addPanel() {
        scrim = new View(ctx);
        scrim.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> { if (favVisible) hideFavorites(); else hidePanel(); });
        scrimParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        scrimParams.gravity = Gravity.TOP | Gravity.LEFT;
        addWindow("voile Board", scrim, scrimParams);
        float density = ctx.getResources().getDisplayMetrics().density;
        brightnessHud = new TextView(ctx);
        brightnessHud.setTextColor(Color.WHITE);
        brightnessHud.setTextSize(15);
        brightnessHud.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        brightnessHud.setGravity(Gravity.CENTER);
        GradientDrawable hudBg = new GradientDrawable();
        hudBg.setColor(Color.argb(235, 13, 18, 24));
        hudBg.setCornerRadius(24 * density);
        hudBg.setStroke(Math.max(1, Math.round(density)), Color.rgb(52, 64, 78));
        brightnessHud.setBackground(hudBg);
        brightnessHud.setVisibility(View.GONE);
        WindowManager.LayoutParams hudParams = new WindowManager.LayoutParams(
                Math.round(110 * density), Math.round(42 * density),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        hudParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hudParams.y = Math.round(72 * density);
        addWindow("HUD luminosité", brightnessHud, hudParams);
        // Orb avatar resting on the Board edge: own overlay added
        // before the panel so the edge masks the orbit's lowest arc.
        avatarView = new OrbAvatarView(ctx);
        avatarView.setVisibility(View.GONE);
        avatarView.setOnClickListener(v -> onAvatarClick());
        // Window height stops exactly at the Board edge, so the orb
        // never steals tile clicks.
        avatarParams = new WindowManager.LayoutParams(
                Math.round(112 * density), Math.round(122 * density),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        avatarParams.gravity = Gravity.TOP | Gravity.LEFT;
        addWindow("avatar", avatarView, avatarParams);
        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(242, 13, 18, 24));
        bg.setCornerRadius(26 * density);
        bg.setStroke(Math.max(1, Math.round(density)), Color.rgb(52, 64, 78));
        panel.setBackground(bg);
        int pad = Math.round(14 * density);
        panel.setPadding(pad, pad, pad, pad);
        briefSliderRow = new LinearLayout(ctx);
        briefSliderRow.setOrientation(LinearLayout.HORIZONTAL);
        briefSliderRow.setGravity(Gravity.CENTER_VERTICAL);
        // Drawn flat suns (the \u2600 glyph rendered as a yellow emoji,
        // ignoring the text colour). Hollow = low, filled = high, both in
        // the accent, pulled in from the Board edges with air.
        briefSliderRow.setPadding(Math.round(10 * density), 0,
                Math.round(10 * density), 0);
        View sunLow = boardIconView(new BoardItems.Item(11, "", "", ""));
        LinearLayout.LayoutParams sunLowParams = new LinearLayout.LayoutParams(
                Math.round(16 * density), Math.round(16 * density));
        sunLowParams.rightMargin = Math.round(6 * density);
        briefSliderRow.addView(sunLow, sunLowParams);
        briefBrightness = new android.widget.SeekBar(ctx);
        briefBrightness.setMax(254);
        briefBrightness.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        briefBrightness.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        briefBrightness.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(51, 65, 80)));
        briefBrightness.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        briefBrightness.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                writeBrightnessLevel(progress + 1);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
        });
        briefSliderRow.addView(briefBrightness);
        View sunHigh = boardIconView(new BoardItems.Item(12, "", "", ""));
        LinearLayout.LayoutParams sunHighParams = new LinearLayout.LayoutParams(
                Math.round(20 * density), Math.round(20 * density));
        sunHighParams.leftMargin = Math.round(6 * density);
        briefSliderRow.addView(sunHigh, sunHighParams);
        LinearLayout.LayoutParams sliderRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.round(36 * density));
        sliderRowParams.topMargin = Math.round(6 * density);
        panel.addView(briefSliderRow, sliderRowParams);
        panelParams = new WindowManager.LayoutParams(
                Math.round(320 * density), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        panelParams.y = Math.round(64 * density);
        panel.setVisibility(View.GONE);
        addWindow("Board Heritage", panel, panelParams);
        // Settings gear: 44dp touch window, 29dp dark disc, 20dp
        // gear icon, centred on the Heritage bottom edge / Orbital
        // orb south pole (see layoutBriefGear).
        // Only the 44dp circle consumes touches: corners of the
        // square window return false, so tile touches stay distinct
        // and are never blocked by the transparent parts.
        briefGear = new android.widget.FrameLayout(ctx) {
            @Override public boolean onTouchEvent(android.view.MotionEvent event) {
                float dx = event.getX() - getWidth() / 2f;
                float dy = event.getY() - getHeight() / 2f;
                float r = Math.min(getWidth(), getHeight()) / 2f;
                if (dx * dx + dy * dy > r * r) return false;
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
                } else if (event.getAction() == android.view.MotionEvent.ACTION_UP
                        || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
                return super.onTouchEvent(event);
            }
        };
        briefGear.setContentDescription(L.t("Réglages"));
        View gearDisc = new View(ctx);
        GradientDrawable gearDiscBg = new GradientDrawable();
        gearDiscBg.setShape(GradientDrawable.OVAL);
        gearDiscBg.setColor(Color.rgb(22, 32, 45));
        gearDiscBg.setStroke(Math.max(1, Math.round(density)),
                Color.rgb(70, 88, 108));
        gearDisc.setBackground(gearDiscBg);
        android.widget.FrameLayout.LayoutParams discParams =
                new android.widget.FrameLayout.LayoutParams(
                        Math.round(29 * density), Math.round(29 * density));
        discParams.gravity = Gravity.CENTER;
        briefGear.addView(gearDisc, discParams);
        briefGearIcon = boardIconView(new BoardItems.Item(3, "", "", ""));
        android.widget.FrameLayout.LayoutParams gearIconParams =
                new android.widget.FrameLayout.LayoutParams(
                        Math.round(20 * density), Math.round(20 * density));
        gearIconParams.gravity = Gravity.CENTER;
        briefGear.addView(briefGearIcon, gearIconParams);
        briefGear.setOnClickListener(v -> {
            hidePanel();
            try {
                ctx.startActivity(new Intent(ctx, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
        });
        briefGear.setVisibility(View.GONE);
        briefGearParams = new WindowManager.LayoutParams(
                Math.round(44 * density), Math.round(44 * density),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        briefGearParams.gravity = Gravity.TOP | Gravity.LEFT;
        addWindow("engrenage Board", briefGear, briefGearParams);
        favPanel = new LinearLayout(ctx);
        favPanel.setOrientation(LinearLayout.HORIZONTAL);
        favPanel.setGravity(Gravity.CENTER);
        GradientDrawable favBg = new GradientDrawable();
        favBg.setColor(Color.argb(242, 13, 18, 24));
        favBg.setCornerRadius(26 * density);
        favBg.setStroke(Math.max(1, Math.round(density)), Color.rgb(52, 64, 78));
        favPanel.setBackground(favBg);
        int favPad = Math.round(12 * density);
        favPanel.setPadding(favPad, favPad, favPad, favPad);
        favPanel.setVisibility(View.GONE);
        favParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        favParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        addWindow("favoris Board", favPanel, favParams);
        addOrbitalWindows();
    }

    private WindowManager.LayoutParams orbitalWindowParams(boolean touchable) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | (touchable ? 0
                                : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        return params;
    }

    /** Orbital B windows, created once, GONE outside Orbital: the
     *  filament background first (never touchable), then one window
     *  per place. restackBoardWindows() re-establishes z-order on
     *  every opening, including after a retry re-add. */
    private void addOrbitalWindows() {
        OrbitalBriefView.Listener listener = new OrbitalBriefView.Listener() {
            @Override public void onItem(int id) { onOrbitalItem(id); }
            @Override public void onOutside() {
                if (Prefs.boolValue(prefs, "closeOutside", true)) {
                    if (favVisible) hideFavorites(); else hidePanel();
                }
            }
            @Override public void onBrightness(float fraction) {
                writeBrightnessLevel(Math.max(1, Math.min(255,
                        Math.round(1 + fraction * 254f))));
                refreshOrbitalItems();
            }
        };
        orbitalBgView = new OrbitalBriefView(ctx);
        orbitalBgView.setInteractive(false);
        orbitalBgParams = orbitalWindowParams(false);
        orbitalBgView.setVisibility(View.GONE);
        addWindow("fond Orbital", orbitalBgView, orbitalBgParams);
        for (int place = 0; place < OrbitalBriefView.PLACES; place++) {
            OrbitalBriefView view = new OrbitalBriefView(ctx);
            view.setListener(listener);
            WindowManager.LayoutParams params = orbitalWindowParams(true);
            view.setVisibility(View.GONE);
            orbitalViews.add(view);
            orbitalParams.add(params);
            addWindow("Orbital lieu " + (place + 1), view, params);
        }
    }

    /** Position every Orbital window from the fixed geometry.
     *  Returns false if any window is detached (retry scheduled). */
    private boolean layoutOrbitalWindows() {
        if (orbitalW <= 0 || orbitalBgView == null) return false;
        boolean attached = true;
        float density = ctx.getResources().getDisplayMetrics().density;
        int height = Math.round(orbitalW * OrbitalBriefView.HEIGHT_RATIO);
        orbitalBgView.setPlace(OrbitalBriefView.PLACE_BACKGROUND, orbitalW, 0, 0);
        orbitalBgParams.width = orbitalW;
        orbitalBgParams.height = height;
        orbitalBgParams.x = orbitalLeft;
        orbitalBgParams.y = orbitalTop;
        attached &= updateWindow(orbitalBgView, orbitalBgParams);
        for (int place = 0; place < orbitalViews.size(); place++) {
            android.graphics.RectF bounds =
                    OrbitalBriefView.placeBounds(place, orbitalW, density);
            OrbitalBriefView view = orbitalViews.get(place);
            view.setPlace(place, orbitalW, bounds.left, bounds.top);
            WindowManager.LayoutParams params = orbitalParams.get(place);
            params.width = Math.max(1, Math.round(bounds.width()));
            params.height = Math.max(1, Math.round(bounds.height()));
            params.x = orbitalLeft + Math.round(bounds.left);
            params.y = orbitalTop + Math.round(bounds.top);
            attached &= updateWindow(view, params);
        }
        return attached;
    }

    /** Re-add Board windows back-to-front on opening. A retry may
     *  have re-added a window later than its neighbours; without
     *  this, the transparent scrim could cover the planets or the
     *  avatar could mask Heritage tiles. Critical windows are the
     *  scrim plus panel/planets; avatar/gear failures only hide
     *  those two. Windows are GONE here, so no visible flicker. */
    private boolean restackBoardWindows(boolean orbital) {
        boolean critical = readdWindow("voile Board", scrim, scrimParams);
        if (orbital) {
            critical &= readdWindow("fond Orbital", orbitalBgView,
                    orbitalBgParams);
            for (int place = 0; place < orbitalViews.size(); place++) {
                critical &= readdWindow("Orbital lieu " + (place + 1),
                        orbitalViews.get(place), orbitalParams.get(place));
            }
            readdWindow("avatar", avatarView, avatarParams);
            readdWindow("engrenage Board", briefGear, briefGearParams);
            avatarFront = isAttached(avatarView);
        } else {
            readdWindow("avatar", avatarView, avatarParams);
            critical &= readdWindow("Board Heritage", panel, panelParams);
            readdWindow("engrenage Board", briefGear, briefGearParams);
            avatarFront = false;
        }
        return critical;
    }

    private void hideOrbitalWindows(boolean animate) {
        orbitalShown = false;
        if (orbitalBgView != null) {
            orbitalBgView.stopPropagation();
            orbitalBgView.animate().cancel();
            orbitalBgView.setVisibility(View.GONE);
        }
        for (OrbitalBriefView view : orbitalViews) {
            view.stopPropagation();
            if (animate && view.getVisibility() == View.VISIBLE) {
                view.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f)
                        .setDuration(animDuration(220))
                        .setInterpolator(new android.view.animation.AccelerateInterpolator())
                        .withEndAction(() -> view.setVisibility(View.GONE)).start();
            } else {
                view.animate().cancel();
                view.setVisibility(View.GONE);
            }
        }
    }


    /** Fullscreen heuristic: app window covers the whole screen and the
     *  system status bar window is gone. Both conditions, to avoid hiding
     *  on ordinary screens where the status bar window is not reported. */
    /** Accessibility entry point: window-state events feed both the
     *  fullscreen heuristic and the imposed system-swipe close.
     *  Back / home / recents all surface as a window-state change
     *  away from the foreground window the Board was opened over;
     *  when that happens the Board closes, always, no option
     *  (Vincent, 1.9.4). Our own overlay windows, toasts and the
     *  status/navigation bars never count, and a short grace after
     *  opening absorbs the events the opening itself provokes. */
    public void onAccessibilityEvent(
            android.view.accessibility.AccessibilityEvent event,
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows) {
        if (event != null && event.getEventType()
                == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkgCs = event.getPackageName();
            CharSequence clsCs = event.getClassName();
            String pkg = pkgCs == null ? null : pkgCs.toString();
            String cls = clsCs == null ? null : clsCs.toString();
            boolean own = ctx.getPackageName().equals(pkg);
            boolean systemChrome = cls != null && (cls.contains("StatusBar")
                    || cls.contains("NavigationBar") || cls.contains("Toast"));
            if (!own && !systemChrome && pkg != null) {
                if (panelVisible) {
                    boolean sameWindow = pkg.equals(panelWindowPackage)
                            && (cls == null || cls.equals(panelWindowClass));
                    if (!sameWindow
                            && System.currentTimeMillis() - panelOpenedAtMs > 800) {
                        hidePanel();
                    }
                }
                lastWindowPackage = pkg;
                lastWindowClass = cls;
            }
        }
        onWindowsChanged(windows);
    }

    public void onWindowsChanged(java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows) {
        float density = ctx.getResources().getDisplayMetrics().density;
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = ctx.getResources().getDisplayMetrics().heightPixels;
        boolean statusBarPresent = false;
        boolean appFullscreen = false;
        StringBuilder dump = new StringBuilder();
        if (windows != null) {
            android.graphics.Rect bounds = new android.graphics.Rect();
            for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
                window.getBoundsInScreen(bounds);
                CharSequence title = window.getTitle();
                dump.append(window.getType()).append(':').append(bounds.toShortString())
                        .append(title != null ? " " + title : "").append("\n");
                if (window.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM
                        && bounds.top <= 2 && bounds.height() > 0 && bounds.height() < 80 * density
                        && bounds.width() > screenWidth / 2) {
                    statusBarPresent = true;
                }
                if (title != null && title.toString().toLowerCase().contains("status")) {
                    statusBarPresent = true;
                }
                if (window.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
                        && bounds.top <= 2 && bounds.height() >= screenHeight * 0.98f
                        && bounds.width() >= screenWidth * 0.98f) {
                    appFullscreen = true;
                }
            }
        }
        writeWindowsDump(prefs, dump.toString(), true);
        // Événement fenêtres (1.8.11) : redétection seulement si
        // le signal a réellement changé, pas à chaque événement
        // d'accessibilité.
        if (lastWindowsPresent == null
                || lastWindowsPresent != statusBarPresent
                || lastAppFullscreen == null
                || lastAppFullscreen != appFullscreen) {
            lastWindowsPresent = statusBarPresent;
            lastAppFullscreen = appFullscreen;
            statusBarDirty = true;
            geometryDirty = true;
        }
        if (Prefs.boolValue(prefs, "keepFullscreen", true)) {
            if (fullscreenHidden) { fullscreenHidden = false; refresh(); }
            return;
        }
        boolean hidden = appFullscreen && !statusBarPresent;
        if (hidden != fullscreenHidden) {
            fullscreenHidden = hidden;
            refresh();
        }
    }


    /** Horizontal drag on the capsule: in adaptive mode, shift the adaptive
     *  adjustment bias so adaptive brightness keeps working; in manual mode,
     *  set the brightness level directly. */

    private void writeBrightnessLevel(int level) {
        if (!Settings.System.canWrite(ctx)) return;
        try {
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, Math.max(1, Math.min(255, level)));
            int mode = Settings.System.getInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                float adj = Math.max(-1f, Math.min(1f, (level / 255f) * 2f - 1f));
                Settings.System.putFloat(ctx.getContentResolver(),
                        "screen_brightness_adj", adj);
            }
        } catch (Exception ignored) {}
    }

    private void showBrightnessHud(int level) {
        // Drawn inside the ring overlay itself: a separate HUD window did not
        // reliably appear above other apps on One UI.
        ringView.hudText = Math.round(level * 100f / 255f) + " %";
        ringView.hudFraction = Math.max(0f, Math.min(1f, level / 255f));
        ringView.hudUntil = System.currentTimeMillis() + 1600;
        ringView.invalidate();
    }

    private void hideBrightnessHudSoon() {
        ringView.hudUntil = System.currentTimeMillis() + 550;
        handler.postDelayed(() -> { if (ringView != null) ringView.invalidate(); }, 600);
    }

    private void adjustBrightness(float dxPx) {
        if (!Settings.System.canWrite(ctx)) {
            prefs.edit().putString("brightnessDiag", "canWrite=false").apply();
            return;
        }
        float density = ctx.getResources().getDisplayMetrics().density;
        // dxPx is already dead-zone compensated by the gesture handler;
        // 275 dp full scale = -20 % sensitivity (bêta 1.5.5).
        float fraction = dxPx / (275f * density);
        try {
            int mode = Settings.System.getInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            int level = Math.max(1, Math.min(255,
                    Math.round(gestureStartBrightness + fraction * 255f)));
            // Write the level directly: on One UI the adaptive bias alone is
            // ignored, while the level acts as an override the adaptive mode
            // then relearns from, without switching it off.
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, level);
            if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                float adj = Math.max(-1f, Math.min(1f, gestureStartAdj + fraction * 2f));
                Settings.System.putFloat(ctx.getContentResolver(),
                        "screen_brightness_adj", adj);
            }
            int readBack = Settings.System.getInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, -1);
            prefs.edit().putString("brightnessDiag",
                    "mode=" + mode + L.t(" niveau écrit=") + level + L.t(" relu=") + readBack).apply();
            showBrightnessHud(level);
        } catch (Exception e) {
            prefs.edit().putString("brightnessDiag", L.t("erreur: ") + e.getMessage()).apply();
        }
    }


    private long animDuration(long base) {
        float speed = Prefs.floatValue(prefs, "animSpeed", 100f);
        return Math.max(40, Math.round(base * 100f / Math.max(10f, speed)));
    }

    private android.view.animation.Interpolator animInterpolator() {
        float bounce = Prefs.floatValue(prefs, "animBounce", 35f);
        if (bounce <= 1f) return new android.view.animation.DecelerateInterpolator();
        return new android.view.animation.OvershootInterpolator(bounce / 40f);
    }

    /** Background shared by the Board panel and the favorites sub-menu:
     *  same opacity (briefAlpha), same tones, same corner radius. */
    private GradientDrawable briefBackground(SharedPreferences prefs, float density) {
        GradientDrawable bg = new GradientDrawable();
        int alpha = Math.max(0, Math.min(255, Math.round(
                255 * Prefs.floatValue(prefs, "briefAlpha", 95f) / 100f)));
        bg.setColor(Color.argb(alpha, 13, 18, 24));
        bg.setCornerRadius(34 * density * Prefs.floatValue(prefs, "briefCorner", 76f) / 100f);
        bg.setStroke(Math.max(1, Math.round(density)), Color.rgb(52, 64, 78));
        return bg;
    }

    private TextView briefText(int sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        return t;
    }

    private void pressFeedback(View v) {
        v.setOnTouchListener((view, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start();
            } else if (event.getAction() == android.view.MotionEvent.ACTION_UP
                    || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
            return false;
        });
    }

    /** Everything in the Board scales with its width setting, so narrowing
     *  the panel shrinks fonts, icons and card heights together instead of
     *  truncating text. Reference width: 92 % of the screen. The floor is
     *  low enough to follow the width slider down to its 40 % minimum;
     *  FitTextView and graceful hiding handle the rest, so nothing is
     *  ever cut off. */
    private void applyBriefScale(SharedPreferences prefs) {
        float widthPct = Math.max(40f, Math.min(91f, Prefs.floatValue(prefs, "panelWidthPct", 91f)));
        briefScale = Math.max(0.4f, Math.min(1.05f, widthPct / 92f));
    }

    /** Outer padding and item spacing follow the scale only once the
     *  panel gets really narrow, so near-normal widths look unchanged
     *  while a 40 % panel keeps its room for content. */
    private float briefChromeFactor() {
        return briefScale >= 0.8f ? 1f : briefScale / 0.8f;
    }

    /** Live snapshot for the shared BoardItems factory: this host
     *  only acquires values, all item wording lives in BoardItems. */
    private BoardItems.Source boardSource() {
        BoardItems.Source source = new BoardItems.Source();
        source.weatherTemp = Prefs.stringValue(prefs, "weatherTemp", "--°");
        source.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        source.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        source.weatherCity = Prefs.stringValue(prefs, "weatherCity", "Paris");
        source.eventTitle = Prefs.stringValue(prefs, "eventTitle", "");
        source.eventBegin = Prefs.longValue(prefs, "eventBegin", 0);
        source.eventAllDay = Prefs.boolValue(prefs, "eventAllDay", false);
        source.batteryPct = ringView != null ? ringView.battery : 0;
        source.ringerMode = ringView != null ? ringView.ringerMode
                : AudioManager.RINGER_MODE_NORMAL;
        source.torchOn = torchOn;
        source.dndOn = dndOn();
        source.chargeDetail = chargeDetail();
        source.orbitalChargeDetail = orbitalChargeDetail();
        return source;
    }

    /** Live icon state for BoardItems.drawIcon (Heritage style);
     *  also refreshes the item's active/battery snapshot so toggle
     *  and battery icons track the real state between rebuilds. */
    private BoardItems.IconState boardIconState(BoardItems.Item item) {
        BoardItems.IconState state = new BoardItems.IconState();
        state.accent = accent;
        state.ringerMode = ringView != null ? ringView.ringerMode
                : AudioManager.RINGER_MODE_NORMAL;
        state.weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        state.weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        state.batteryPct = ringView != null ? ringView.battery : 0;
        state.density = ctx.getResources().getDisplayMetrics().density;
        item.batteryPct = state.batteryPct;
        if (item.id == 9) item.active = torchOn;
        if (item.id == 10) item.active = dndOn();
        if (item.id == 1 && ringView != null && ringView.ringAnim
                && ringView.charging && ringView.battery > 0) {
            // Same whole-ring pulse as the Monocle, same clock.
            long nowMs = System.currentTimeMillis();
            int precursor = ringView.monocleAnim && ringView.showRing
                    ? RingView.precursorMs(ringView.monocleAnimMs) : 0;
            state.batteryPulse = RingView.chargingPulse(nowMs,
                    ringView.monocleAnimMs, ringView.ringAnimMs,
                    precursor, ringView.pulsePeriodMs);
            state.batteryPulseActive = RingView.chargingPulseActive(
                    nowMs, ringView.monocleAnimMs, ringView.ringAnimMs,
                    precursor, ringView.pulsePeriodMs);
        }
        return state;
    }

    /** Animation frame scheduling after a Heritage icon draw:
     *  battery pulse and weather glyph only, Board open only. The
     *  weather chain stops for a clear night (fixed moon); the 1 s
     *  ticker refreshes it anyway via updatePanel(). */
    private void afterBoardIconDraw(View view, BoardItems.Item item,
                                    BoardItems.IconState state) {
        if (!panelVisible || ringView == null) return;
        if (item.id == 1 && state.batteryPulseActive) {
            view.postInvalidateDelayed(ringView.frameDelayMs());
        } else if (item.id == 5) {
            boolean animated = !((state.weatherCode == 0
                    || state.weatherCode == 1) && !state.weatherDay);
            if (animated) {
                view.postInvalidateDelayed(ringView.frameDelayMs());
            }
        }
    }

    private View boardIconView(BoardItems.Item item) {
        return BoardItems.iconView(ctx, item, BoardItems.Style.HERITAGE,
                this::boardIconState, this::afterBoardIconDraw);
    }

    /** setText only on real change (conso 1.9.6): TextView
     *  relayouts on every setText, even with the same string. */
    private static void setTextIfChanged(TextView view, String text) {
        if (view == null) return;
        CharSequence current = view.getText();
        if (current == null || !current.toString().equals(text)) {
            view.setText(text);
        }
    }

    private void updatePanel() {
        if (!panelVisible) return;
        BoardItems.Source source = boardSource();
        BoardItems.Item time = BoardItems.item(0, source, false);
        setTextIfChanged(panelTime, time.value);
        setTextIfChanged(panelSeconds, time.seconds);
        setTextIfChanged(panelDate, time.sub);
        BoardItems.Item date = BoardItems.item(4, source, false);
        setTextIfChanged(panelDateValue, date.value);
        setTextIfChanged(panelDateFull, date.sub);
        if (orbitalShown) refreshOrbitalItems();
        if (scrollingStyle(prefs) && panelVisible) refreshScrollingItems();
        // No unconditional icon invalidates (1.9.6): sound follows
        // the ringer broadcast refresh, weather/battery icons run
        // their own animation chains while the Board is open.
        refreshToggleVisuals(false);
        BoardItems.Item weather = BoardItems.item(5, source, false);
        setTextIfChanged(panelWeatherTemp, weather.value);
        setTextIfChanged(panelWeatherLabel, weather.sub);
        setTextIfChanged(panelWeatherCity, weather.extra);
        // (weather/battery icons: own chains, see above)
        if (panelBatteryDetail != null) {
            String detail = source.chargeDetail;
            setTextIfChanged(panelBatteryDetail, detail);
            panelBatteryDetail.setVisibility(
                    detail.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (panelEventTitle != null) {
            if (!source.eventTitle.isEmpty() && source.eventBegin > 0
                    && source.eventBegin <= System.currentTimeMillis()) {
                // Cached event has started: it is no longer "next".
                // Force a refetch (throttled inside) instead of showing it.
                lastEventFetch = 0;
                maybeFetchNextEvent(prefs);
                source.eventTitle = "";
            }
            BoardItems.Item event = BoardItems.item(6, source, false);
            setTextIfChanged(panelEventTime, event.value);
            setTextIfChanged(panelEventTitle, event.sub);
            setTextIfChanged(panelEventCountdown, event.extra);
        }
    }


    /** Legacy per-line counts, read only by the one-time
     *  migration to explicit lines (ensureHeritageRows). The
     *  selectors themselves are gone since 1.9.2. */
    static int briefRowCount(SharedPreferences prefs, int row) {
        int def = row == 0 ? 2 : row == 1 ? 1 : 5;
        int max = row == 0 ? 3 : row == 1 ? 2 : 5;
        return Math.max(1, Math.min(max,
                Prefs.intValue(prefs, "briefRow" + (row + 1) + "Count", def)));
    }

    private void buildBriefSlots(SharedPreferences prefs) {
        if (orbitalStyle(prefs)) { buildOrbitalSlots(prefs); return; }
        if (scrollingStyle(prefs)) { buildScrollingSlots(prefs); return; }
        hideOrbitalWindows(false);
        float density = ctx.getResources().getDisplayMetrics().density;
        int spacing = Math.round(Prefs.floatValue(prefs, "briefSpacing", 3f) * briefChromeFactor() * density);
        panelTime = null; panelSeconds = null; panelDate = null;
        panelDateValue = null; panelDateFull = null;
        panelWeatherTemp = null; panelWeatherLabel = null; panelWeatherCity = null;
        panelWeatherIcon = null; panelBattery = null; panelBatteryDetail = null; panelSound = null;
        panelEventTime = null; panelEventTitle = null; panelEventCountdown = null;
        panelTorch = null; panelDnd = null;
        lastTorchVisual = null; lastDndVisual = null;
        panelTorchCard = null; panelDndCard = null;
        panelTorchLabel = null; panelDndLabel = null;
        panel.removeAllViews();
        BoardItems.Source source = boardSource();
        int[] heights = {72, 44, 38};
        for (int row = 0; row < 3; row++) {
            java.util.List<Integer> ids = heritageLineIds(prefs, row, true);
            if (ids.isEmpty()) continue; // empty line: no blank band
            LinearLayout line = new LinearLayout(ctx);
            line.setOrientation(LinearLayout.HORIZONTAL);
            // Option C: only the tiles present in this row, each with
            // weight 1, so an incomplete row fills the whole width.
            for (int id : ids) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, Math.round(heights[row] * briefScale * density), 1f);
                lp.setMargins(spacing, spacing, spacing, spacing);
                line.addView(buildBriefItem(id, row, density, source), lp);
            }
            panel.addView(line);
        }
        panel.addView(briefSliderRow);
    }


    /** Défilant prototype (1.2.0): scrolling planets in the
     *  Heritage panel window. Items follow the Orbital slots. */
    private void buildScrollingSlots(SharedPreferences prefs) {
        hideOrbitalWindows(false);
        panel.removeAllViews();
        if (scrollingView == null) {
            scrollingView = new ScrollingBoardView(ctx);
            scrollingView.setListener(new ScrollingBoardView.Listener(){
                @Override public void onItem(int id){
                    try { onOrbitalItem(id); } catch (Throwable ignored) {}
                    refreshScrollingItems();
                }
                @Override public void onBrightness(float fraction){
                    try {
                        writeBrightnessLevel(Math.max(1, Math.min(255, Math.round(1+fraction*254f))));
                    } catch (Throwable ignored) {}
                }
            });
        }
        float density = ctx.getResources().getDisplayMetrics().density;
        panel.addView(scrollingView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.round(430 * density)));
        refreshScrollingItems();
    }

    /** Défilant order (1.2.5): own neighbour order + eye state,
     *  CSV prefs, initialised from the Orbital slots so the
     *  current picture is preserved. Loop: only who sits next
     *  to whom matters. */
    static int[] scrollingOrder(SharedPreferences prefs) {
        int[] order = new int[ORBITAL_IDS.length];
        java.util.Arrays.fill(order, -1);
        String csv = Prefs.stringValue(prefs, "scrollingOrder", null);
        if (csv == null) {
            int[] slots = orbitalSlots(prefs);
            boolean[] show = orbitalSlotShow(prefs);
            int i = 0;
            for (int s = 0; s < slots.length; s++) {
                if (slots[s] >= 0) { order[i] = slots[s]; i++; }
            }
            for (int id : ORBITAL_IDS) {
                boolean seen = false;
                for (int o : order) if (o == id) seen = true;
                if (!seen && i < order.length) { order[i] = id; i++; }
            }
            boolean[] nextShow = new boolean[order.length];
            for (int k = 0; k < order.length; k++) {
                nextShow[k] = true;
                for (int s = 0; s < slots.length; s++) {
                    if (slots[s] == order[k]) nextShow[k] = show[s];
                }
            }
            saveScrolling(prefs, order, nextShow);
            return order;
        }
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        String[] parts = csv.split(",");
        int i = 0;
        for (String part : parts) {
            if (i >= order.length) break;
            try {
                int id = Integer.parseInt(part.trim());
                boolean known = false;
                for (int k : ORBITAL_IDS) if (k == id) known = true;
                if (known && seen.add(id)) { order[i] = id; i++; }
            } catch (Exception ignored) {}
        }
        for (int id : ORBITAL_IDS) {
            if (!seen.contains(id) && i < order.length) {
                order[i] = id; i++;
            }
        }
        return order;
    }

    static boolean[] scrollingShow(SharedPreferences prefs) {
        scrollingOrder(prefs);
        boolean[] show = new boolean[ORBITAL_IDS.length];
        java.util.Arrays.fill(show, true);
        String csv = Prefs.stringValue(prefs, "scrollingShow", null);
        if (csv != null) {
            String[] parts = csv.split(",");
            for (int i = 0; i < Math.min(show.length, parts.length); i++) {
                show[i] = !"0".equals(parts[i].trim());
            }
        }
        return show;
    }

    static void saveScrolling(SharedPreferences prefs, int[] order,
            boolean[] show) {
        StringBuilder orderCsv = new StringBuilder();
        StringBuilder showCsv = new StringBuilder();
        for (int i = 0; i < ORBITAL_IDS.length; i++) {
            if (i > 0) { orderCsv.append(','); showCsv.append(','); }
            orderCsv.append(i < order.length ? order[i] : -1);
            showCsv.append(i < show.length && !show[i] ? '0' : '1');
        }
        prefs.edit().putString("scrollingOrder", orderCsv.toString())
                .putString("scrollingShow", showCsv.toString()).apply();
    }

    private void refreshScrollingItems() {
        if (scrollingView == null) return;
        try {
            int[] slots = scrollingOrder(prefs);
            boolean[] slotShow = scrollingShow(prefs);
            BoardItems.Source source = boardSource();
            java.util.List<BoardItems.Item> items = new java.util.ArrayList<>();
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] >= 0 && slotShow[i]) {
                    items.add(BoardItems.item(slots[i], source, true));
                }
            }
            scrollingView.setItems(items);
            scrollingView.setAccent(accent);
            scrollingView.setWeather(Prefs.intValue(prefs, "weatherCode", 3),
                    Prefs.boolValue(prefs, "weatherDay", true));
            scrollingView.setRingerMode(ringView != null ? ringView.ringerMode : 2);
            scrollingView.setShowBrightness(Prefs.boolValue(prefs, "briefBrightnessSlider", true));
            scrollingView.setMirrorSide(Prefs.boolValue(prefs, "scrollingMirror", false));
            try { scrollingView.setBrightness(Math.max(0f,Math.min(1f,(Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128)-1)/254f))); } catch (Throwable ignored) {}
        } catch (Exception ignored) {}
    }

    /** Orbital B (1.8.0): fixed 9-place geometry in separate
     *  windows; the Heritage panel window stays hidden. Explicit
     *  per-place slots (1.8.1); Date (id 4) lives in both modes. */
    private void buildOrbitalSlots(SharedPreferences prefs) {
        panelTime = null; panelSeconds = null; panelDate = null;
        panelDateValue = null; panelDateFull = null;
        panelWeatherTemp = null; panelWeatherLabel = null; panelWeatherCity = null;
        panelWeatherIcon = null; panelBattery = null; panelBatteryDetail = null; panelSound = null;
        panelEventTime = null; panelEventTitle = null; panelEventCountdown = null;
        panelTorch = null; panelDnd = null;
        lastTorchVisual = null; lastDndVisual = null;
        panelTorchCard = null; panelDndCard = null;
        panelTorchLabel = null; panelDndLabel = null;
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        float density = ctx.getResources().getDisplayMetrics().density;
        int byWidth = Math.round(screenW * Math.max(40f, Math.min(91f,
                Prefs.floatValue(prefs, "panelWidthPct", 91f))) / 100f);
        // Contained scale: the scene is HEIGHT_RATIO x width tall,
        // so in landscape (or on a square foldable) the width
        // setting alone would overflow the screen height and make
        // giant planets. Cap the scene width so its height fits
        // between a 36dp top reserve and a 28dp bottom reserve
        // (the margins showOrbitalPanel positions it with). In
        // portrait the height cap is far above the width setting,
        // so portrait geometry is unchanged. The avatar seated on
        // the orb and the gear at its south pole both lie inside
        // the scene bounds, so containing the scene contains them.
        int byHeight = Math.round((screenH - 64f * density)
                / OrbitalBriefView.HEIGHT_RATIO);
        orbitalW = Math.max(1, Math.min(byWidth, byHeight));
        orbitalLeft = (screenW - orbitalW) / 2;
        layoutOrbitalWindows();
        refreshOrbitalItems();
    }

    /** Place -> item id, -1 empty. Explicit slots (1.8.1). */
    private int[] orbitalSlotIds(SharedPreferences prefs) {
        return orbitalSlots(prefs);
    }

    private String lastOrbitalSignature = null;

    private void refreshOrbitalItems() {
        if (orbitalBgView == null) return;
        int[] slots = orbitalSlotIds(prefs);
        boolean[] slotShow = orbitalSlotShow(prefs);
        BoardItems.Source source = boardSource();
        java.util.List<BoardItems.Item> items = new java.util.ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            items.add(slots[i] >= 0 && slotShow[i]
                    ? BoardItems.item(slots[i], source, true) : null);
        }
        float brightness = 0.5f;
        try {
            brightness = Math.max(0f, Math.min(1f,
                    (Settings.System.getInt(ctx.getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS, 128) - 1) / 254f));
        } catch (Exception ignored) {}
        int weatherCode = Prefs.intValue(prefs, "weatherCode", 3);
        boolean weatherDay = Prefs.boolValue(prefs, "weatherDay", true);
        int ringer = ringView != null ? ringView.ringerMode
                : AudioManager.RINGER_MODE_NORMAL;
        float opacity = Math.max(0f, Math.min(1f,
                Prefs.floatValue(prefs, "briefAlpha", 95f) / 100f));
        boolean showBrightness =
                Prefs.boolValue(prefs, "briefBrightnessSlider", true);
        // Signature guard (1.9.6): pushing items into 10 windows
        // invalidated every one of them each second, even when
        // only the clock seconds moved (not shown in Orbital).
        StringBuilder sig = new StringBuilder();
        for (BoardItems.Item item : items) {
            if (item == null) { sig.append("-;"); continue; }
            sig.append(item.id).append('|').append(item.value)
                    .append('|').append(item.label).append('|')
                    .append(item.detail).append('|').append(item.active)
                    .append('|').append(item.batteryPct).append(';');
        }
        sig.append(accent).append('|').append(weatherCode).append('|')
                .append(weatherDay).append('|').append(ringer)
                .append('|').append(opacity).append('|')
                .append(showBrightness).append('|')
                .append(Math.round(brightness * 200f)).append('|')
                .append(orbitalShown);
        String signature = sig.toString();
        if (signature.equals(lastOrbitalSignature)) return;
        lastOrbitalSignature = signature;
        for (OrbitalBriefView view : orbitalViews) {
            view.setItems(items);
            view.setAccent(accent);
            view.setWeather(weatherCode, weatherDay);
            view.setRingerMode(ringer);
            view.setOpacity(opacity);
            view.setShowBrightness(showBrightness);
            view.setBrightness(brightness);
        }
        orbitalBgView.setItems(items);
        orbitalBgView.setAccent(accent);
        orbitalBgView.setWeather(weatherCode, weatherDay);
        orbitalBgView.setRingerMode(ringer);
        orbitalBgView.setOpacity(opacity);
        orbitalBgView.setShowBrightness(showBrightness);
        orbitalBgView.setBrightness(brightness);
        // Empty places have no window at all; the orb window stays
        // when empty only for its brightness arc.
        if (orbitalShown) {
            boolean slider = Prefs.boolValue(prefs, "briefBrightnessSlider", true);
            for (int place = 0; place < orbitalViews.size(); place++) {
                boolean filled = place < slots.length && slots[place] >= 0
                        && slotShow[place];
                orbitalViews.get(place).setVisibility(
                        filled || (place == 0 && slider)
                                ? View.VISIBLE : View.GONE);
            }
        }
    }

    /** Item that leaves for another app: the Board closes first
     *  (1.9.4), in both presentations. In-place toggles (sound,
     *  torch, Do Not Disturb) and the Favorites sub-menu keep the
     *  Board open so their feedback stays visible. */
    private void openFromBoard(Runnable launch) {
        hidePanel();
        launch.run();
    }

    private void onOrbitalItem(int id) {
        switch (id) {
            case 0: openFromBoard(() -> openClock(ctx)); break;
            case 5: onWeatherClick(true); break;
            case 6: openFromBoard(() -> openCalendar(ctx)); break;
            case 1: openFromBoard(() -> openBatterySettings(ctx)); break;
            case 2: cycleRingerMode(ctx, () -> hidePanel()); refresh(); refreshOrbitalItems(); break;
            case 4: openFromBoard(() -> openCalendar(ctx)); break;
            case 8: {
                int[] slots = orbitalSlotIds(
                        prefs);
                int place = -1;
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == 8) place = i;
                }
                favPillView = place >= 0 && place < orbitalViews.size()
                        ? orbitalViews.get(place) : orbitalBgView;
                toggleFavorites();
                break;
            }
            case 9: toggleTorch(); refreshOrbitalItems(); break;
            case 10: toggleDnd(() -> hidePanel()); refreshOrbitalItems(); break;
            default: break;
        }
    }

    /** Keeps the torch / Do Not Disturb cards in sync with the real state:
     *  background, label and icon. Called on Board open, every second
     *  while it is open, and from the torch callback. */
    private void refreshToggleVisuals() {
        refreshToggleVisuals(true);
    }

    private void refreshToggleVisuals(boolean orbitalToo) {
        // orbitalToo=false from updatePanel, which already
        // refreshed Orbital: it used to run twice every second.
        if (orbitalToo && orbitalShown && panelVisible) {
            refreshOrbitalItems();
        }
        float density = ctx.getResources().getDisplayMetrics().density;
        int teal = accent;
        int muted = Color.rgb(165, 175, 188);
        // Card background (new drawable) + label only when the
        // state or accent actually changed (1.9.6), not 1x/s.
        boolean accentMoved = accent != lastToggleAccent;
        if (panelTorchCard != null
                && (accentMoved || lastTorchVisual == null
                        || lastTorchVisual != torchOn)) {
            lastTorchVisual = torchOn;
            panelTorchCard.setBackground(BoardItems.cardBackground(torchOn, accent, density, false));
            if (panelTorchLabel != null) {
                BoardItems.Source src = new BoardItems.Source();
                src.torchOn = torchOn;
                BoardItems.Item item = BoardItems.item(9, src, false);
                setTextIfChanged(panelTorchLabel,
                        BoardItems.toggleLabelText(item, panelTorchSlot));
                panelTorchLabel.setTextColor(panelTorchSlot == 0
                        ? (torchOn ? teal : muted) : Color.WHITE);
            }
            if (panelTorch != null) panelTorch.invalidate();
        }
        if (panelDndCard != null) {
            boolean on = dndOn();
            if (accentMoved || lastDndVisual == null
                    || lastDndVisual != on) {
                lastDndVisual = on;
                panelDndCard.setBackground(BoardItems.cardBackground(on, accent, density, false));
                if (panelDndLabel != null) {
                    BoardItems.Source src = new BoardItems.Source();
                    src.dndOn = on;
                    BoardItems.Item item = BoardItems.item(10, src, false);
                    setTextIfChanged(panelDndLabel,
                            BoardItems.toggleLabelText(item, panelDndSlot));
                    panelDndLabel.setTextColor(panelDndSlot == 0
                            ? (on ? teal : muted) : Color.WHITE);
                }
                if (panelDnd != null) panelDnd.invalidate();
            }
        }
        lastToggleAccent = accent;
    }

    private void registerTorchCallback() {
        try {
            cameraManager = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cameraManager == null) return;
            String fallback = null;
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash == null || !flash) continue;
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    torchCameraId = id;
                    break;
                }
                if (fallback == null) fallback = id;
            }
            if (torchCameraId == null) torchCameraId = fallback;
            if (torchCameraId != null) {
                cameraManager.registerTorchCallback(torchCallback, handler);
                torchCallbackRegistered = true;
            }
        } catch (CameraAccessException | RuntimeException e) {
            torchCallbackRegistered = false;
            if (e instanceof RuntimeException) {
                recordFailure(L.t("callback torche"), (RuntimeException) e);
            }
        }
    }

    private void toggleTorch() {
        if (cameraManager == null || torchCameraId == null) {
            Toast.makeText(ctx, L.t("Lampe torche indisponible"), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            cameraManager.setTorchMode(torchCameraId, !torchOn);
            torchOn = !torchOn;
        } catch (CameraAccessException | RuntimeException e) {
            Toast.makeText(ctx, L.t("Lampe torche indisponible"), Toast.LENGTH_SHORT).show();
        }
        refreshToggleVisuals();
    }

    private boolean dndOn() {
        // Cached from the interruption-filter broadcast (1.9.6);
        // seeded at start and after every toggle below.
        return cachedDnd;
    }

    private void toggleDnd(Runnable onExternalLaunch) {
        if (notificationManager == null) {
            notificationManager = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        }
        NotificationManager nm = notificationManager;
        if (nm == null) return;
        if (!nm.isNotificationPolicyAccessGranted()) {
            Toast.makeText(ctx, L.t("Autorise l’accès Ne pas déranger"), Toast.LENGTH_LONG).show();
            if (onExternalLaunch != null) onExternalLaunch.run();
            if (onExternalLaunch != null) onExternalLaunch.run();
            try {
                ctx.startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return;
        }
        try {
            nm.setInterruptionFilter(dndOn()
                    ? NotificationManager.INTERRUPTION_FILTER_ALL
                    : NotificationManager.INTERRUPTION_FILTER_NONE);
        } catch (SecurityException e) {
            try {
                ctx.startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return;
        }
        // Optimistic cache flip for instant feedback; the
        // broadcast + delayed seed reconcile with reality.
        cachedDnd = !cachedDnd;
        refresh();
        refreshToggleVisuals();
        handler.postDelayed(() -> {
            seedEventState();
            refresh();
            refreshToggleVisuals();
        }, 350);
    }

    /** Heritage card via the shared BoardItems builder; this host
     *  keeps the click actions and the live view refs updatePanel
     *  and refreshToggleVisuals write to. */
    private View buildBriefItem(int id, int slot, float density,
                                BoardItems.Source source) {
        BoardItems.Item item = BoardItems.item(id, source, false);
        BoardItems.CardParams params = new BoardItems.CardParams();
        params.miniature = false;
        params.scale = briefScale;
        params.density = density;
        params.accent = accent;
        params.host = new BoardItems.Host() {
            @Override public View iconView(BoardItems.Item it) {
                return boardIconView(it);
            }
            @Override public void pressFeedback(View card) {
                RingController.this.pressFeedback(card);
            }
            @Override public View.OnClickListener clickListener(
                    BoardItems.Item it) {
                switch (it.id) {
                    case 0: return v -> openFromBoard(() -> openClock(ctx));
                    case 5: return v -> onWeatherClick(true);
                    case 6: case 4: return v -> openFromBoard(() -> openCalendar(ctx));
                    case 1: return v -> openFromBoard(() -> openBatterySettings(ctx));
                    case 2: return v -> { cycleRingerMode(ctx, () -> hidePanel()); refresh(); };
                    case 8: return v -> toggleFavorites();
                    case 9: return v -> toggleTorch();
                    case 10: return v -> toggleDnd(() -> hidePanel());
                    default: return null;
                }
            }
        };
        BoardItems.CardResult built =
                BoardItems.buildHeritageCard(ctx, item, slot, params);
        if (built.time != null) panelTime = built.time;
        if (built.seconds != null) panelSeconds = built.seconds;
        if (built.date != null) panelDate = built.date;
        if (built.dateValue != null) panelDateValue = built.dateValue;
        if (built.dateFull != null) panelDateFull = built.dateFull;
        if (built.weatherTemp != null) panelWeatherTemp = built.weatherTemp;
        if (built.weatherLabel != null) panelWeatherLabel = built.weatherLabel;
        if (built.weatherCity != null) panelWeatherCity = built.weatherCity;
        if (id == 5) panelWeatherIcon = built.icon;
        if (built.eventTime != null) panelEventTime = built.eventTime;
        if (built.eventTitle != null) panelEventTitle = built.eventTitle;
        if (built.eventCountdown != null) {
            panelEventCountdown = built.eventCountdown;
        }
        if (id == 1) panelBattery = built.icon;
        if (built.batteryDetail != null) {
            panelBatteryDetail = built.batteryDetail;
        }
        if (id == 2) panelSound = built.icon;
        if (id == 8) favPillView = built.card;
        if (id == 9) {
            panelTorchCard = built.card;
            panelTorchSlot = slot;
            panelTorch = built.icon;
            panelTorchLabel = built.toggleLabel;
        }
        if (id == 10) {
            panelDndCard = built.card;
            panelDndSlot = slot;
            panelDnd = built.icon;
            panelDndLabel = built.toggleLabel;
        }
        if (id == 9 || id == 10) refreshToggleVisuals();
        return built.card;
    }


    private void toggleFavorites() {
        if (favVisible) { hideFavorites(); return; }
        showFavorites();
    }

    private void hideFavorites() {
        favVisible = false;
        if (favPanel != null) favPanel.setVisibility(View.GONE);
        if (favPillView != null) favPillView.setAlpha(1f);
    }

    private void showFavorites() {
        if (favPanel == null) return;
        float density = ctx.getResources().getDisplayMetrics().density;
        favPanel.setBackground(briefBackground(prefs, density));
        String csv = Prefs.stringValue(prefs, "favoriteApps", "");
        favPanel.removeAllViews();
        if (csv.isEmpty()) {
            TextView empty = briefText(13, false, Color.rgb(165, 175, 188));
            empty.setText(L.t("Choisis tes favorites dans les réglages"));
            favPanel.addView(empty);
        } else {
            for (String pkg : csv.split(",")) {
                try {
                    android.content.pm.ApplicationInfo info =
                            ctx.getPackageManager().getApplicationInfo(pkg, 0);
                    LinearLayout cell = new LinearLayout(ctx);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setPadding(Math.round(8*density), 0, Math.round(8*density), 0);
                    android.widget.ImageView icon = new android.widget.ImageView(ctx);
                    icon.setImageDrawable(ctx.getPackageManager().getApplicationIcon(info));
                    int iconSize = Math.round(46 * briefScale * density);
                    cell.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
                    TextView name = briefText(11, false, Color.WHITE);
                    name.setTextSize(11 * briefScale);
                    name.setText(String.valueOf(ctx.getPackageManager().getApplicationLabel(info)));
                    name.setGravity(Gravity.CENTER);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setMaxWidth(Math.round(64 * briefScale * density));
                    cell.addView(name);
                    cell.setOnClickListener(v -> {
                        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                        hidePanel();
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try { ctx.startActivity(launch); } catch (Exception ignored) {}
                        }
                    });
                    pressFeedback(cell);
                    favPanel.addView(cell);
                } catch (Exception ignored) {}
            }
        }
        int screenHeight = ctx.getResources().getDisplayMetrics().heightPixels;
        favPanel.measure(android.view.View.MeasureSpec.makeMeasureSpec(0,
                        android.view.View.MeasureSpec.UNSPECIFIED),
                android.view.View.MeasureSpec.makeMeasureSpec(0,
                        android.view.View.MeasureSpec.UNSPECIFIED));
        int anchorTop = orbitalShown ? orbitalTop : panelParams.y;
        int anchorBottom = orbitalShown
                ? orbitalTop + Math.round(orbitalW * OrbitalBriefView.HEIGHT_RATIO)
                : panelParams.y + panel.getHeight();
        int below = anchorBottom + Math.round(8 * density);
        int above = anchorTop - favPanel.getMeasuredHeight() - Math.round(8 * density);
        favParams.y = below + favPanel.getMeasuredHeight() <= screenHeight ? below : Math.max(0, above);
        // Favorites sub-menu in front of the Board windows, in both
        // presentations; a failed re-add is retried in background
        // and must not leave favVisible=true on an invisible panel.
        if (!readdWindow("favoris Board", favPanel, favParams)
                || !updateWindow(favPanel, favParams)) {
            favVisible = false;
            favPanel.setVisibility(View.GONE);
            if (favPillView != null) favPillView.setAlpha(1f);
            return;
        }
        favVisible = true;
        if (favPillView != null) favPillView.setAlpha(0.65f);
        favPanel.setVisibility(View.VISIBLE);
        favPanel.setAlpha(0f);
        favPanel.setScaleX(0.85f);
        favPanel.setScaleY(0.85f);
        favPanel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(animDuration(220)).setInterpolator(animInterpolator()).start();
    }

    /** Orbital B opening: separate planet windows fade/scale in,
     *  filament background propagates once. A transparent scrim
     *  sits BEHIND the planets (1.8.1, Vincent's request): tapping
     *  outside closes, like Heritage, when closeOutside allows it;
     *  planets, filament infos, avatar and gear stay above it.
     *  Critical windows are restacked first; if one cannot attach,
     *  the Board stays closed and the retry runs in background. */
    private void showOrbitalPanel() {
        float density = ctx.getResources().getDisplayMetrics().density;
        hideFavorites();
        if (panel != null) panel.setVisibility(View.GONE);
        if (!restackBoardWindows(true)) {
            panelVisible = false;
            orbitalShown = false;
            hideOrbitalWindows(false);
            hideAvatar(false);
            hideBriefGear(false);
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        panelVisible = true;
        orbitalShown = true;
        if (ringView != null) ringView.startRingSpin();
        applyBriefScale(prefs);
        buildOrbitalSlots(prefs);
        accentTilesApplied = accent;
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = ctx.getResources().getDisplayMetrics().heightPixels;
        int height = Math.round(orbitalW * OrbitalBriefView.HEIGHT_RATIO);
        float cy = Prefs.floatValue(prefs, "geoCy", 28 * density);
        float r = Prefs.floatValue(prefs, "geoR", 17 * density);
        // Landscape: the cutout sits mid side-edge, so geoCy is
        // near mid-height and cannot anchor the scene top; anchor
        // to a fixed top margin instead and let briefPositionPct
        // interpolate toward the bottom margin as in portrait.
        // The contained scene height (buildOrbitalSlots) leaves
        // room for both margins, avatar and gear inside the scene.
        int topY = screenWidth > screenHeight
                ? Math.round(24 * density)
                : Math.round(cy + r + 2 * density);
        float positionPct = Prefs.floatValue(prefs, "briefPositionPct", 100f);
        int bottomY = Math.max(topY, screenHeight - height - Math.round(28 * density));
        orbitalTop = Math.round(bottomY + (topY - bottomY) * positionPct / 100f);
        int maxY = screenHeight - height - Math.round(10 * density);
        if (orbitalTop > maxY) orbitalTop = Math.max(Math.round(36 * density), maxY);
        if (!layoutOrbitalWindows()) {
            panelVisible = false;
            orbitalShown = false;
            hideOrbitalWindows(false);
            hideAvatar(false);
            hideBriefGear(false);
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        refreshOrbitalItems();
        panelOpenedAtMs = System.currentTimeMillis();
        if (scrim != null) {
            scrim.setVisibility(Prefs.boolValue(prefs, "closeOutside", true)
                    ? View.VISIBLE : View.GONE);
        }
        if (orbitalBgView != null) {
            orbitalBgView.animate().cancel();
            orbitalBgView.setVisibility(View.VISIBLE);
            orbitalBgView.setAlpha(0f);
            orbitalBgView.animate().alpha(1f)
                    .setDuration(animDuration(320)).start();
            orbitalBgView.startPropagation(animDuration(2400));
        }
        int[] slots = orbitalSlotIds(prefs);
        boolean[] slotShow = orbitalSlotShow(prefs);
        boolean slider = Prefs.boolValue(prefs, "briefBrightnessSlider", true);
        for (int place = 0; place < orbitalViews.size(); place++) {
            OrbitalBriefView view = orbitalViews.get(place);
            boolean filled = place < slots.length && slots[place] >= 0
                    && slotShow[place];
            if (!filled && !(place == 0 && slider)) {
                view.setVisibility(View.GONE); continue;
            }
            view.animate().cancel();
            view.setVisibility(View.VISIBLE);
            view.setAlpha(0f);
            view.setScaleX(0.82f);
            view.setScaleY(0.82f);
            view.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(animDuration(320))
                    .setInterpolator(animInterpolator()).start();
        }
        showAvatar();
        showBriefGear();
        lastEventFetch = 0;
        maybeFetchNextEvent(prefs);
        updatePanel();
    }

    boolean isBoardVisible() {
        return panelVisible;
    }

    boolean isFavoritesVisible() {
        return favVisible && panelVisible;
    }

    /** Quick Settings tile actions (1.9.8). Action 0 (show/hide
     *  the Monocle) stays a plain "enabled" toggle in the tile
     *  service, exactly as before; this handles 1 = open/close
     *  the Board and 2 = show the favorite apps. Opening the
     *  Board also re-enables MonOrb if it was cut, otherwise the
     *  1 s refresh would hide the panel again at once. A Board
     *  disabled in settings stays disabled: the tile reports it
     *  instead of silently flipping the user's setting. */
    boolean performQsTileAction(int action) {
        if (stopped || panel == null) return false;
        if (action == 1) {
            if (panelVisible) {
                hidePanel();
                return true;
            }
            if (!Prefs.boolValue(prefs, "briefEnabled", true)) {
                return false;
            }
            ensureEnabledForBoard();
            togglePanel();
            return panelVisible;
        }
        if (action == 2) {
            if (favVisible && panelVisible) {
                hideFavorites();
                return true;
            }
            if (!Prefs.boolValue(prefs, "briefEnabled", true)) {
                return false;
            }
            ensureEnabledForBoard();
            if (!panelVisible) {
                togglePanel();
                if (!panelVisible) return false;
                // Let the panel lay out once so the favorites
                // anchor on its real height, not on 0.
                handler.post(() -> {
                    if (!stopped && panelVisible && !favVisible) {
                        showFavorites();
                    }
                });
            } else {
                showFavorites();
            }
            return true;
        }
        return false;
    }

    private void ensureEnabledForBoard() {
        if (!Prefs.boolValue(prefs, "enabled", false)) {
            prefs.edit().putBoolean("enabled", true).apply();
            // Snapshot the new value now: cachedEnabled must be
            // true before the panel opens, or the next refresh
            // would treat the Board as belonging to a cut MonOrb.
            settingsDirty = true;
            refresh();
        }
    }

    public void togglePanel() {
        if (panel == null) return;
        if (panelVisible) { hidePanel(); return; }
        panelWindowPackage = lastWindowPackage;
        panelWindowClass = lastWindowClass;
        panelOpenedAtMs = System.currentTimeMillis();
        // Board disabled in settings: tapping the Monocle does
        // nothing. The brightness drag (handled before this tap)
        // and the item touch zones are unaffected.
        if (!Prefs.boolValue(prefs, "briefEnabled", true)) return;
        if (orbitalStyle(prefs)) {
            showOrbitalPanel();
            return;
        }
        hideFavorites();
        hideOrbitalWindows(false);
        if (!restackBoardWindows(false)) {
            panelVisible = false;
            orbitalShown = false;
            panel.setVisibility(View.GONE);
            hideAvatar(false);
            hideBriefGear(false);
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        panelVisible = true;
        orbitalShown = false;
        if (ringView != null) ringView.startRingSpin();
        applyBriefScale(prefs);
        buildBriefSlots(prefs);
        accentTilesApplied = accent;
        float density = ctx.getResources().getDisplayMetrics().density;
        float cy = Prefs.floatValue(prefs, "geoCy", 28 * density);
        float r = Prefs.floatValue(prefs, "geoR", 17 * density);
        float positionPct = Prefs.floatValue(prefs, "briefPositionPct", 100f);
        float widthPct = Prefs.floatValue(prefs, "panelWidthPct", 91f);
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = ctx.getResources().getDisplayMetrics().heightPixels;
        int panelW = Math.round(screenWidth * widthPct / 100f);
        int topY = Math.round(cy + r + 2 * density);
        // Orb active: shift the Board down by its visible height
        // so it does not overlap the Monocle at position 100 %.
        if (Prefs.boolValue(prefs, "avatarShow", true)) {
            topY += OrbAvatarView.windowHeight(
                    avatarWidthPx(prefs, panelW), density);
        }
        panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(
                        panelW, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0,
                        android.view.View.MeasureSpec.UNSPECIFIED));
        int bottomY = Math.max(topY, screenHeight - panel.getMeasuredHeight()
                - Math.round(28 * density));
        panelParams.y = Math.round(bottomY + (topY - bottomY) * positionPct / 100f);
        // Tall Board: never run past the bottom edge.
        int maxY = screenHeight - panel.getMeasuredHeight() - Math.round(10 * density);
        if (panelParams.y > maxY) panelParams.y = Math.max(Math.round(36 * density), maxY);
        if (ringView != null) ringView.invalidate();
        panel.setBackground(scrollingStyle(prefs) ? null : briefBackground(prefs, density));
        int briefPad = Math.round(Prefs.floatValue(prefs, "briefMargin", 14f)
                * briefChromeFactor() * density);
        if (scrollingStyle(prefs)) panel.setPadding(0,0,0,0); else panel.setPadding(briefPad, briefPad, briefPad, briefPad);
        panelParams.width = panelW;
        if (!updateWindow(panel, panelParams)) {
            panelVisible = false;
            panel.setVisibility(View.GONE);
            hideAvatar(false);
            hideBriefGear(false);
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        showAvatar();
        showBriefGear();
        // Re-seat the gear once the panel has its real laid-out
        // height, so a resize never leaves it stranded (1.7.13).
        panel.post(() -> {
            if (panelVisible && !orbitalShown) layoutBriefGear(prefs);
        });
        panel.setVisibility(View.VISIBLE);
        panelOpenedAtMs = System.currentTimeMillis();
        // Droplet: the panel grows out of the capsule, pivoting at
        // the edge nearest its configured position.
        panel.post(() -> {
            panel.setPivotX(panel.getWidth() / 2f);
            panel.setPivotY(positionPct >= 50f ? 0 : panel.getHeight());
        });
        panel.setAlpha(0f);
        panel.setScaleX(0.32f);
        panel.setScaleY(0.18f);
        panel.setTranslationY(0);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(animDuration(320))
                .setInterpolator(animInterpolator()).start();
        lastEventFetch = 0;
        maybeFetchNextEvent(prefs);
        updatePanel();
        if (briefSliderRow != null) {
            briefSliderRow.setVisibility(
                    Prefs.boolValue(prefs, "briefBrightnessSlider", true)
                            ? View.VISIBLE : View.GONE);
        }
        if (briefBrightness != null) {
            try {
                briefBrightness.setProgress(Math.max(0,
                        Settings.System.getInt(ctx.getContentResolver(),
                                Settings.System.SCREEN_BRIGHTNESS, 128) - 1));
            } catch (Exception ignored) {}
        }
        if (scrim != null) {
            boolean closeOutside = Prefs.boolValue(prefs, "closeOutside", true);
            scrim.setVisibility(closeOutside ? View.VISIBLE : View.GONE);
        }
    }

    /** Rotation / fold / density change: Monocle geometry is
     *  invalidated, and an open Board is rebuilt from scratch at
     *  the new metrics (panel/planets/avatar/gear/favorites)
     *  instead of keeping portrait coordinates. Closing first
     *  without animation avoids orphan windows and stale pivots. */
    public void onConfigurationChanged(
            android.content.res.Configuration config) {
        geometryDirty = true;
        statusBarDirty = true;
        handler.post(() -> {
            if (stopped) return;
            boolean wasVisible = panelVisible;
            boolean wasFavorites = favVisible;
            hideFavorites();
            refresh();
            if (!wasVisible || !panelVisible) return;
            panelVisible = false;
            orbitalShown = false;
            if (panel != null) {
                panel.animate().cancel();
                panel.setVisibility(View.GONE);
            }
            hideOrbitalWindows(false);
            hideAvatar(false);
            hideBriefGear(false);
            if (scrim != null) scrim.setVisibility(View.GONE);
            togglePanel();
            if (wasFavorites && panelVisible) {
                handler.post(this::showFavorites);
            }
        });
    }


    private long lastEventFetch = 0;

    /** Next appointment from the phone calendar (Samsung/Google synced),
     *  read-only. Rafraîchi à l'allumage écran et à l'ouverture du
     *  Board seulement (1.8.11, décision Vincent), jamais écran
     *  éteint ; garde 60 s contre les doubles appels. */
    private void maybeFetchNextEvent(SharedPreferences prefs) {
        if (!screenInteractive()) return;
        long now = System.currentTimeMillis();
        if (now - lastEventFetch < 60000) return;
        lastEventFetch = now;
        if (ctx.checkSelfPermission("android.permission.READ_CALENDAR")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putString("eventTitle", "")
                    .putString("eventDiag", L.t("autorisation calendrier non accordée")).apply();
            return;
        }
        new Thread(() -> {
            String title = "";
            long begin = 0;
            boolean allDay = false;
            try {
                android.net.Uri uri = android.provider.CalendarContract.Instances.CONTENT_URI;
                android.net.Uri.Builder builder = uri.buildUpon();
                android.content.ContentUris.appendId(builder, now);
                android.content.ContentUris.appendId(builder, now + 7L * 24 * 3600 * 1000);
                java.util.Set<String> off = Prefs.stringSetValue(prefs, "calendarsOff",
                        java.util.Collections.emptySet());
                String selection = null;
                String[] selectionArgs = null;
                if (!off.isEmpty()) {
                    StringBuilder marks = new StringBuilder();
                    selectionArgs = off.toArray(new String[0]);
                    for (int i = 0; i < selectionArgs.length; i++) {
                        if (i > 0) marks.append(",");
                        marks.append("?");
                    }
                    selection = android.provider.CalendarContract.Instances.CALENDAR_ID
                            + " NOT IN (" + marks + ")";
                }
                try (android.database.Cursor cursor = ctx.getContentResolver().query(
                        builder.build(),
                        new String[]{android.provider.CalendarContract.Instances.TITLE,
                                android.provider.CalendarContract.Instances.BEGIN,
                                android.provider.CalendarContract.Instances.ALL_DAY},
                        selection, selectionArgs,
                        android.provider.CalendarContract.Instances.BEGIN + " ASC")) {
                    // Instances returns every event overlapping the window,
                    // including one already in progress (begin <= now).
                    // "Next" means strictly in the future: skip those.
                    if (cursor != null) {
                        while (cursor.moveToNext()) {
                            long candidate = cursor.getLong(1);
                            if (candidate > now) {
                                title = cursor.getString(0) == null ? "" : cursor.getString(0);
                                begin = candidate;
                                allDay = cursor.getInt(2) == 1;
                                break;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                prefs.edit().putString("eventDiag", L.t("calendrier : ") + e.getMessage()).apply();
            }
            prefs.edit().putString("eventTitle", title)
                    .putLong("eventBegin", begin)
                    .putBoolean("eventAllDay", allDay)
                    .putString("eventDiag", title.isEmpty() ? L.t("aucun rendez-vous sous 7 jours") : title)
                    .apply();
            handler.post(() -> updatePanel());
        }).start();
    }

    /** Weather click (1.0.1): same behaviour in the Board and in
     *  the Monocle (Board disabled or not) — open the weather app,
     *  or cycle the saved cities in place (Board stays open so the
     *  city name under the item is visible; toast names it). */
    private void onWeatherClick(boolean fromBoard) {
        if (WeatherCities.cycleOnClick(prefs)) {
            WeatherCities.cycle(ctx, prefs);
            weatherCheckForced = true;
            refresh();
            if (fromBoard) { updatePanel(); refreshOrbitalItems(); }
        } else if (fromBoard) {
            openFromBoard(() -> openWeatherApp(ctx));
        } else {
            openWeatherApp(ctx);
        }
    }

    static void openWeatherApp(Context context) {
        String[] packages = {"com.sec.android.daemonapp", "com.google.android.apps.weather",
                "com.samsung.android.weather"};
        for (String pkg : packages) {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { context.startActivity(launch); return; } catch (Exception ignored) {}
            }
        }
        try {
            Intent search = new Intent(Intent.ACTION_WEB_SEARCH);
            search.putExtra(android.app.SearchManager.QUERY, L.t("météo"));
            search.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(search);
        } catch (Exception ignored) {}
    }

    private volatile boolean weatherFetching = false;
    private void maybeFetchWeather(SharedPreferences prefs) {
        long intervalMin = Prefs.intValue(prefs, "weatherIntervalMin", 60);
        if (intervalMin == 120) { // 2 h option removed in 1.4.2
            intervalMin = 60;
            prefs.edit().putInt("weatherIntervalMin", 60).apply();
        }
        long updated = Prefs.longValue(prefs, "weatherUpdated", 0);
        if (weatherFetching) return;
        if (System.currentTimeMillis() - updated < intervalMin * 60000L) return;
        weatherFetching = true;
        new Thread(() -> {
            try {
                float lat = Prefs.floatValue(prefs, "weatherLat", 48.8566f);
                float lon = Prefs.floatValue(prefs, "weatherLon", 2.3522f);
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                        + "&longitude=" + lon
                        + "&current=temperature_2m,weather_code,is_day&timezone=auto";
                java.net.HttpURLConnection conn =
                        (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                org.json.JSONObject current =
                        new org.json.JSONObject(sb.toString()).getJSONObject("current");
                double temp = current.getDouble("temperature_2m");
                int code = current.getInt("weather_code");
                int isDay = current.optInt("is_day", 1);
                prefs.edit()
                        .putString("weatherTemp", Math.round(temp) + "°")
                        .putInt("weatherCode", code)
                        .putBoolean("weatherDay", isDay == 1)
                        .putLong("weatherUpdated", System.currentTimeMillis())
                        .apply();
                handler.post(this::refresh);
            } catch (Exception ignored) {
                // Keep last known value; retry next interval check after a minute.
                prefs.edit().putLong("weatherUpdated",
                        System.currentTimeMillis()
                                - Prefs.intValue(prefs, "weatherIntervalMin", 60) * 60000L
                                + 60000L).apply();
            } finally {
                weatherFetching = false;
            }
        }).start();
    }

    // --- Orb avatar resting on the Board (C2 Épuré) ---

    private int avatarWidthPx(SharedPreferences prefs, int panelWidthPx) {
        float density = ctx.getResources().getDisplayMetrics().density;
        float sizePct = Math.max(60f, Math.min(140f, Prefs.floatValue(prefs, "avatarSize", 100f)));
        int width = Math.round(panelWidthPx * 0.34f * sizePct / 100f);
        // Absolute cap across orientations: the panel is 91% of a
        // much wider screen in landscape, which made the avatar
        // giant against the short height. Cap it at the width it
        // would have on a panel sized from the short side (the
        // portrait size on this device). In portrait the cap
        // equals the proportional width, so portrait is unchanged;
        // the 48dp floor and 168dp ceiling still apply.
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int shortSide = Math.min(screenW, screenH);
        float panelFrac = screenW > 0
                ? panelWidthPx / (float) screenW : 0.91f;
        int cap = Math.round(shortSide * panelFrac * 0.34f
                * sizePct / 100f);
        return Math.max(Math.round(48 * density),
                Math.min(Math.round(168 * density),
                        Math.min(width, cap)));
    }

    /** Orbital avatar width: proportioned to the orb (diameter
     *  0.38 x scene width), about half of it, scaled by the same
     *  avatarSize setting around that base (1.8.1: the Heritage
     *  width was nearly the whole orb). */
    private int orbitalAvatarWidthPx(SharedPreferences prefs) {
        float sizePct = Math.max(60f, Math.min(140f, Prefs.floatValue(prefs, "avatarSize", 100f)));
        int width = Math.round(orbitalW * 0.20f * sizePct / 100f);
        // Same absolute cap as Heritage, short-side based: never
        // wider than the portrait-proportioned avatar on this
        // device, whatever the scene width. The contained scene
        // (buildOrbitalSlots) already keeps it below the cap in
        // landscape; the cap is the guarantee if geometry changes.
        // In portrait orbitalW <= 91% of the short side, so the
        // cap never binds and portrait is unchanged.
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int cap = Math.round(Math.min(screenW, screenH) * 0.91f
                * 0.20f * sizePct / 100f);
        return Math.max(1, Math.min(Math.round(orbitalW * 0.27f),
                Math.min(width, cap)));
    }

    /** Gear centre on the Heritage bottom edge, or at the Orbital
     *  orb south pole. No setting: always shown with the Board.
     *  Returns false if the gear window is detached. */
    private boolean layoutBriefGear(SharedPreferences prefs) {
        if (briefGear == null || briefGearParams == null
                || panelParams == null) return false;
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int panelW = panelParams.width > 0 ? panelParams.width
                : Math.round(screenWidth * Prefs.floatValue(prefs, "panelWidthPct", 91f) / 100f);
        int panelLeft = (screenWidth - panelW) / 2;
        int centreX, centreY;
        if (scrollingStyle(prefs)) {
            // Gear at the centre of the Défilant system (1.2.6):
            // ellipse centre inside the panel, mirrored with
            // the main-planet side.
            int panelH = panel != null && panel.getMeasuredHeight() > 0
                    ? panel.getMeasuredHeight()
                    : panel != null ? panel.getHeight() : 0;
            float cxFrac = scrollingView != null
                    ? scrollingView.centreXFrac()
                    : (Prefs.boolValue(prefs, "scrollingMirror", false)
                            ? 0.40f : 0.60f);
            centreX = panelLeft + Math.round(panelW * cxFrac);
            centreY = panelParams.y + Math.round(panelH * 0.50f);
        } else if (orbitalStyle(prefs) && orbitalW > 0) {
            // Gear at the orb's south pole, straddling it, no option.
            centreX = orbitalLeft + orbitalW / 2;
            centreY = orbitalTop + Math.round(
                    OrbitalBriefView.centreY(0, orbitalW)
                            + OrbitalBriefView.orbRadius(orbitalW));
        } else {
            // Gear centred on the Board bottom edge (1.7.10), no
            // dependency on the avatar position.
            centreX = panelLeft + panelW / 2;
            // Fresh measured height first: getHeight() still holds the
            // previous size on the first opening after a resize (1.7.13).
            int panelH = panel != null && panel.getMeasuredHeight() > 0
                    ? panel.getMeasuredHeight()
                    : panel != null ? panel.getHeight() : 0;
            centreY = panelParams.y + panelH;
        }
        briefGearParams.x = centreX - briefGearParams.width / 2;
        briefGearParams.y = centreY - briefGearParams.height / 2;
        return updateWindow(briefGear, briefGearParams);
    }

    private void showBriefGear() {
        if (briefGear == null) return;
        if (!layoutBriefGear(prefs)) {
            briefGear.setVisibility(View.GONE);
            return;
        }
        if (briefGearIcon != null) briefGearIcon.invalidate();
        briefGear.setVisibility(View.VISIBLE);
        briefGear.setAlpha(0f);
        briefGear.setScaleX(0.6f);
        briefGear.setScaleY(0.6f);
        briefGear.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(animDuration(320))
                .setInterpolator(animInterpolator()).start();
    }

    private void hideBriefGear(boolean animate) {
        if (briefGear == null) return;
        if (!animate || briefGear.getVisibility() != View.VISIBLE) {
            briefGear.animate().cancel();
            briefGear.setVisibility(View.GONE);
            return;
        }
        briefGear.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f)
                .setDuration(animDuration(240))
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> briefGear.setVisibility(View.GONE)).start();
    }

    private boolean layoutAvatar(SharedPreferences prefs) {
        if (avatarView == null || avatarParams == null
                || panelParams == null) return false;
        float density = ctx.getResources().getDisplayMetrics().density;
        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        int panelW = panelParams.width > 0 ? panelParams.width
                : Math.round(screenWidth * Prefs.floatValue(prefs, "panelWidthPct", 91f) / 100f);
        boolean orbital = orbitalStyle(prefs) && orbitalW > 0;
        int width = orbital ? orbitalAvatarWidthPx(prefs)
                : avatarWidthPx(prefs, panelW);
        int windowH = OrbAvatarView.windowHeight(width, density);
        int panelLeft = (screenWidth - panelW) / 2;
        int pos = Prefs.intValue(prefs, "avatarPos", 2); // 0 left, 1 centre, 2 right
        float centreFrac = pos == 0 ? 0.19f : pos == 1 ? 0.5f : 0.81f;
        int windowW = OrbAvatarView.windowWidth(width, density);
        avatarParams.width = windowW;
        avatarParams.height = windowH;
        if (orbital) {
            // Floating above the central orb's top (1.9.6),
            // centred whatever the Heritage position setting says,
            // under the top filament. The window carries the float
            // gap below its shadow, so bottom-on-planet-top leaves
            // the orb hovering with its levitation margin.
            float orbR = OrbitalBriefView.orbRadius(orbitalW);
            int planetTop = orbitalTop + Math.round(
                    OrbitalBriefView.centreY(0, orbitalW) - orbR);
            avatarParams.x = orbitalLeft + orbitalW / 2 - windowW / 2;
            avatarParams.y = planetTop - windowH;
        } else {
            avatarParams.x = Math.round(panelLeft + panelW * centreFrac - windowW / 2f);
            avatarParams.y = panelParams.y - windowH;
        }
        boolean attached = updateWindow(avatarView, avatarParams);
        avatarView.setPivotX(windowW / 2f);
        avatarView.setPivotY(windowH);
        return attached;
    }

    /** Orbital: orb seated IN FRONT of the planet and clickable.
     *  Heritage: panel edge masks the orbit's lowest arc (behind).
     *  Overlay z-order follows add order, so re-add to reorder. */
    private void reorderAvatarWindow(boolean front) {
        if (avatarView == null || avatarFront == front) return;
        boolean attached;
        if (front) {
            attached = readdWindow("avatar", avatarView, avatarParams);
        } else {
            attached = readdWindow("Board Heritage", panel, panelParams);
            if (briefGear != null) {
                attached &= readdWindow("engrenage Board", briefGear,
                        briefGearParams);
            }
            if (favPanel != null) {
                attached &= readdWindow("favoris Board", favPanel, favParams);
            }
        }
        if (attached) avatarFront = front;
    }

    private void showAvatar() {
        if (avatarView == null) return;
        if (!Prefs.boolValue(prefs, "avatarShow", true)) {
            avatarView.setVisibility(View.GONE);
            return;
        }
        reorderAvatarWindow(orbitalStyle(prefs));
        avatarView.setAccent(accent);
        if (!layoutAvatar(prefs)) {
            avatarView.setVisibility(View.GONE);
            stopAvatarAnimation();
            return;
        }
        avatarView.setVisibility(View.VISIBLE);
        avatarView.setAlpha(0f);
        avatarView.setScaleX(0.6f);
        avatarView.setScaleY(0.6f);
        avatarView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(animDuration(320))
                .setInterpolator(animInterpolator()).start();
        if (Prefs.boolValue(prefs, "avatarAnim", true)) startAvatarAnimation();
        else stopAvatarAnimation();
    }

    private void hideAvatar(boolean animate) {
        if (avatarView == null) return;
        stopAvatarAnimation();
        if (!animate || avatarView.getVisibility() != View.VISIBLE) {
            avatarView.animate().cancel();
            avatarView.setVisibility(View.GONE);
            return;
        }
        avatarView.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f)
                .setDuration(animDuration(240))
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> avatarView.setVisibility(View.GONE)).start();
    }

    private void applyAvatarTransform() {
        if (avatarView == null) return;
        // Floating above the Board edge: anti-burn-in drift plus
        // the levitation drift (always <= 0, it never touches
        // down) and the click pulse scale move the orb.
        avatarView.setTranslationY(burnDy);
        float density = ctx.getResources().getDisplayMetrics().density;
        avatarView.setLevitation(avatarLevitationPx, 2.2f * density);
        avatarView.setTranslationX(burnDx);
        avatarView.setRotation(0f);
        avatarView.setScaleX(avatarPulseScale);
        avatarView.setScaleY(avatarPulseScale);
    }

    /** Orbit point loop (C2): handler-cadenced at the 30/45/60 fps
     *  fluidity setting, timed on the Monocle animation and
     *  propagation speeds, started only when the Board shows
     *  the orb and
     *  stopped on every hide/stop path — zero cost Board closed.
     *  Phase is kept across openings so the point resumes where
     *  it parked instead of jumping. */
    private final Runnable avatarOrbitTick = new Runnable() {
        @Override public void run() {
            if (!avatarOrbitRunning || avatarView == null || !panelVisible
                    || avatarView.getVisibility() != View.VISIBLE) {
                avatarOrbitRunning = false;
                return;
            }
            long now = System.currentTimeMillis();
            long dt = avatarOrbitLastMs > 0
                    ? Math.min(250, now - avatarOrbitLastMs) : 0;
            avatarOrbitLastMs = now;
            // Same clock as the Monocle: precursor travel
            // (points behind the orb -> opposite ends), then
            // propagation wave at monocleAnimMs, then rest
            // until the wave-frequency period. Accelerating
            // the Monocle accelerates the orb, and vice versa.
            int waveMs = Math.max(200, Math.round(
                    Prefs.floatValue(prefs, "monocleAnimMs", 1200f)));
            int precursor = RingView.precursorMs(waveMs);
            int periodMs = Math.round(Prefs.floatValue(
                    prefs, "pulsePeriodSec", 5.2f) * 1000f);
            long cycle = RingView.monocleCycleMs(waveMs, precursor,
                    periodMs);
            if (Prefs.boolValue(prefs, "monocleAnim", true)) {
                avatarCycleMs += dt;
            }
            long pos = cycle > 0 ? avatarCycleMs % cycle : 0;
            float travel, wave, alpha;
            if (pos < precursor) {
                float q = precursor > 0 ? pos / (float) precursor : 1f;
                travel = q * q * (3f - 2f * q); // smoothstep
                wave = -1f;
                alpha = Math.min(1f, q * 5f); // born behind, fade in
            } else if (pos < precursor + waveMs) {
                travel = 1f;
                wave = (pos - precursor) / (float) waveMs;
                alpha = Math.max(0f, 1f - wave * 3f);
            } else {
                travel = 1f;
                wave = -1f;
                alpha = 0f; // rest, like the Monocle
            }
            avatarView.setOrbCycle(travel, wave, alpha);
            // Levitation on the same cadence: ~3.4 s period,
            // 2.2 dp amplitude, always above the resting gap.
            avatarLevitationMs += dt;
            float density = ctx.getResources()
                    .getDisplayMetrics().density;
            double levPhase = 2.0 * Math.PI
                    * (avatarLevitationMs % 3400L) / 3400.0;
            avatarLevitationPx = (float) (-2.2f * density
                    * (0.5 + 0.5 * Math.sin(levPhase)));
            applyAvatarTransform();
long frameMs = Prefs.animFrameMs(prefs);
            handler.postDelayed(this, frameMs);
        }
    };

    private void startAvatarAnimation() {
        stopAvatarAnimation();
        if (avatarView == null
                || avatarView.getVisibility() != View.VISIBLE) return;
        avatarOrbitRunning = true;
        avatarOrbitLastMs = 0;
        handler.post(avatarOrbitTick);
    }

    private void stopAvatarAnimation() {
        avatarOrbitRunning = false;
        handler.removeCallbacks(avatarOrbitTick);
        avatarLevitationPx = 0f;
        avatarPulseScale = 1f;
        avatarPulsing = false;
        if (avatarView != null) {
            avatarView.setFlare(0f);
            applyAvatarTransform();
        }
    }

    /** Click feedback without a character: the orb swells a
     *  touch around its resting pivot and the iris flares, then
     *  settles. The orbit point keeps travelling underneath. */
    private void avatarPulse() {
        if (avatarPulsing || avatarView == null) return;
        avatarPulsing = true;
        android.animation.ValueAnimator pulse =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(animDuration(520));
        pulse.setInterpolator(new android.view.animation.LinearInterpolator());
        pulse.addUpdateListener(anim -> {
            float v = (Float) anim.getAnimatedValue();
            float wave = (float) Math.sin(v * Math.PI);
            avatarPulseScale = 1f + 0.055f * wave;
            if (avatarView != null) avatarView.setFlare(wave);
            applyAvatarTransform();
        });
        pulse.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                avatarPulsing = false;
                avatarPulseScale = 1f;
                if (avatarView != null) avatarView.setFlare(0f);
                applyAvatarTransform();
            }
        });
        pulse.start();
    }

    private void onAvatarClick() {
        OrbAvatarView.migrateClickAction(ctx, prefs);
        int action = Prefs.intValue(prefs, "avatarClick", 0);
        if (action == 1) { // app of choice
            String pkg = Prefs.stringValue(prefs, "avatarApp", "");
            Intent launch = pkg == null || pkg.isEmpty() ? null : launchIntent(ctx, pkg);
            if (launch == null) {
                Toast.makeText(ctx, L.t("Appli choisie introuvable — choisis-en une dans Orbe"),
                        Toast.LENGTH_LONG).show();
                avatarPulse();
            } else {
                hidePanel();
                try {
                    ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    Toast.makeText(ctx, L.t("Appli choisie introuvable"), Toast.LENGTH_SHORT).show();
                }
            }
        } else if (action == 2) { // animation only
            avatarPulse();
        } else if (action == 3) { // none: consume, Board stays open
        } else { // phone assistant
            try {
                ctx.startActivity(new Intent(Intent.ACTION_ASSIST)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                hidePanel();
            } catch (Exception e) {
                Toast.makeText(ctx, L.t("Assistant introuvable"), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void hidePanel() {
        hideFavorites();
        if (!panelVisible && !orbitalShown
                && (panel == null || panel.getVisibility() != View.VISIBLE)) {
            panelVisible = false;
            hideAvatar(false);
            hideBriefGear(false);
            ringView.invalidate();
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        panelVisible = false;
        if (ringView != null) ringView.startRingSpinReverse();
        if (orbitalShown) {
            hideOrbitalWindows(true);
            hideAvatar(true);
            hideBriefGear(true);
            if (scrim != null) scrim.setVisibility(View.GONE);
            return;
        }
        hideAvatar(true);
        hideBriefGear(true);
        if (scrim != null) scrim.setVisibility(View.GONE);
        if (panel != null) {
            panel.setPivotX(panel.getWidth() / 2f);
            panel.setPivotY(0);
            panel.animate().alpha(0f).scaleX(0.32f).scaleY(0.18f)
                    .setDuration(animDuration(240))
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> panel.setVisibility(View.GONE)).start();
        }
    }

    static void cycleRingerMode(Context context) {
        cycleRingerMode(context, null);
    }

    /** onExternalLaunch runs only when the cycle must leave for
     *  the system settings (silent mode without policy access):
     *  from the Board that closes it, like any app departure;
     *  the toggle itself keeps the Board open. */
    static void cycleRingerMode(Context context, Runnable onExternalLaunch) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (audio == null) return;
        int current = audio.getRingerMode();
        int next = current == AudioManager.RINGER_MODE_NORMAL ? AudioManager.RINGER_MODE_VIBRATE
                : current == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT
                : AudioManager.RINGER_MODE_NORMAL;
        boolean needsPolicy = next == AudioManager.RINGER_MODE_SILENT
                || current == AudioManager.RINGER_MODE_SILENT;
        if (needsPolicy && nm != null && !nm.isNotificationPolicyAccessGranted()) {
            Toast.makeText(context, L.t("Autorise l’accès Ne pas déranger pour le mode muet"), Toast.LENGTH_LONG).show();
            if (onExternalLaunch != null) onExternalLaunch.run();
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { context.startActivity(intent); } catch (Exception ignored) {}
            return;
        }
        try {
            audio.setRingerMode(next);
            String label = next == AudioManager.RINGER_MODE_NORMAL ? L.t("Sonnerie")
                    : next == AudioManager.RINGER_MODE_VIBRATE ? L.t("Vibreur") : L.t("Muet");
            Toast.makeText(context, label, Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            Toast.makeText(context, L.t("Android refuse ce changement sans autorisation"), Toast.LENGTH_LONG).show();
        }
    }

    static void openCalendar(Context context) {
        try {
            android.net.Uri uri = android.provider.CalendarContract.CONTENT_URI.buildUpon()
                    .appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build();
            context.startActivity(new Intent(Intent.ACTION_VIEW, uri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                context.startActivity(new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_CALENDAR)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
        }
    }

    static void openClock(Context context) {
        // Samsung Clock does not always handle ACTION_SHOW_ALARMS, so try the
        // intent first, then known clock packages, then set-alarm.
        Intent[] candidates = new Intent[]{
                new Intent(AlarmClock.ACTION_SHOW_ALARMS),
                launchIntent(context, "com.sec.android.app.clockpackage"),
                launchIntent(context, "com.google.android.deskclock"),
                new Intent(AlarmClock.ACTION_SET_ALARM),
        };
        for (Intent intent : candidates) {
            if (intent == null) continue;
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception ignored) {}
        }
        Toast.makeText(context, L.t("Application horloge introuvable"), Toast.LENGTH_SHORT).show();
    }

    private static Intent launchIntent(Context context, String pkg) {
        try {
            return context.getPackageManager().getLaunchIntentForPackage(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    static void openBatterySettings(Context context) {
        String[] actions = {
                Intent.ACTION_POWER_USAGE_SUMMARY,
                Settings.ACTION_BATTERY_SAVER_SETTINGS,
                Settings.ACTION_SETTINGS
        };
        for (String action : actions) {
            try {
                context.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception ignored) {}
        }
    }

    static int wifiLevelFromRssi(int rssi) {
        if (rssi == Integer.MIN_VALUE || rssi <= -100) return 0;
        if (rssi >= -50) return 4;
        if (rssi >= -60) return 3;
        if (rssi >= -70) return 2;
        if (rssi >= -82) return 1;
        return 0;
    }

    static int cellularLevelFromDbm(int dbm) {
        if (dbm == Integer.MIN_VALUE || dbm <= -140) return 0;
        if (dbm >= -80) return 4;
        if (dbm >= -90) return 3;
        if (dbm >= -100) return 2;
        if (dbm >= -112) return 1;
        return 0;
    }
}
