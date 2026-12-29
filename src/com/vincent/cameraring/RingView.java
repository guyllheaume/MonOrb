package com.vincent.cameraring;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Matrix;
import android.graphics.SweepGradient;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class RingView extends View {
    public int battery = 82;
    public boolean charging = false;
    private long spinStartMs = 0;
    private int spinDirection = 1;
    void startRingSpin() { spinDirection = 1; spinStartMs = System.currentTimeMillis(); invalidate(); }
    void startRingSpinReverse() { spinDirection = -1; spinStartMs = System.currentTimeMillis(); invalidate(); }
    public String hudText = null;
    public long hudUntil = 0;
    public float hudFraction = 0f; // 0..1, contour du toast luminosité
    public int wifiLevel = 3;      // 0..4
    public int cellularLevel = 3;  // 0..4
    public int ringerMode = 2;     // AudioManager: 0 silent, 1 vibrate, 2 normal
    public boolean airplane = false;
    public boolean dnd = false;

    public boolean showPercent = true;
    public boolean showTime = true;
    public boolean showWifi = true;
    public boolean showCellular = true;
    public boolean showSound = true;
    public boolean showMode = true;
    public boolean showWeekday = true;
    public boolean weekdayRight = false;
    // Order from the centre outward (lower = closer), per element:
    // 0 wifi, 1 cellular, 2 time, 3 battery, 4 date, 5 weekday,
    // 6 sound, 7 mode, 8 weather
    public int[] elementOrder = {0, 1, 2, 3, 4, 5, 6, 7, 8};
    // Per-item side choice: true = right of the camera, false = left.
    public boolean wifiRight = false;
    public boolean cellularRight = true;
    public boolean timeRight = false;
    public boolean batteryRight = true;
    public boolean soundRight = false;
    public boolean modeRight = true;
    public boolean showDate = true;
    public boolean dateRight = false;
    public boolean showWeather = true;
    public boolean weatherRight = true;
    public String weatherTemp = "--°";
    public int weatherCode = 3;
    public boolean weatherDay = true;
    public int dateColor = Accent.DEFAULT;
    public boolean dateFrame = true; // cadre de date oui/non (P2)
    public int accent = Accent.DEFAULT;
    // Stick-to-camera (1.5.2): counter-rotation of the whole capsule
    // drawing around the cutout centre, 0 in portrait / when disabled.
    public float stickRotationDeg = 0f;

    public float centerX = -1;
    public float centerY = -1;
    public float radiusDp = 21f;
    public float thicknessDp = 3.2f;
    public boolean preview = false;
    public boolean showIsland = true;
    public boolean waistOn = true; // taille de guêpe (1.7.12)
    public boolean symmetricMonocle = false;
    public float haloIntensity = 0f;
    public boolean itemOutline = false; // contour noir (1.1.1) // 0..1, bg off only (1.1.0) // fond symétrique (1.7.23)
    public boolean showRing = true; // anneau batterie item (1.7.12)
    // Sens de vidage de l'anneau (1.2.8) : 0 = horaire (l'extrémité
    // libre avance dans le sens des aiguilles quand la batterie
    // baisse, arc rempli à contresens depuis le sommet),
    // 1 = anti-horaire (comportement historique, défaut : arc
    // rempli dans le sens horaire depuis le sommet),
    // 2 = distribué des deux côtés (moitié de chaque côté).
    public int ringDrainDirection = 1;
    // Affichage des arcs (1.2.13, option A validée) : 0 = segmenté
    // (historique, défaut), 1 = continu, un arc par signal,
    // longueur remplie selon la réception + dégradé progressif.
    // Option B (dégradé seul, arc toujours plein) gardée en tête,
    // non implémentée.
    public int arcStyle = 0;
    public boolean monocleAnim = true; // onde de propagation (1.7.19)
    public boolean ringAnim = true; // animations anneau batterie (1.7.20)
    public int animFps = 60; // fluidité 30/45/60 fps (1.9.6)
    public int monocleAnimMs = 1200; // duree onde propagation
    public int ringAnimMs = 2400; // duree de la pulsation de charge
    // Fréquence des pulsations (1.8.11) : période totale du cycle
    // points + onde + repos, en ms. Défaut 5 200 = cycle actuel
    // (précurseur ~660 + onde 1 200 + repos 3 300 ≈ 5 160).
    public int pulsePeriodMs = 5200;
    private android.os.PowerManager powerManager;
    private long scheduledWakeAtMs = 0;
    public int islandAlpha = 165; // 0-255
    public float islandCorner = 76f;
    // Espacement (modèle corrigé 1.8.9, retour Vincent) : le
    // curseur % choisit l'encombrement — 0 % éléments très serrés
    // pour limiter la place prise, 100 % beaucoup d'espace pour
    // aérer sur toute la largeur. Ce n'est PAS une répartition
    // forcée dans un halo fixe. Symétrie décochée : chaque côté
    // suit ses items + cet espacement, indépendamment. Symétrie
    // cochée : le côté le plus occupé dicte la largeur, le côté
    // plus vide répartit le surplus équitablement entre ses
    // espacements pour occuper la même largeur.
    public float itemSpacingPct = 40f;
    // Marge minimale des arcs (intérieur comme extérieur) : les
    // arcs ne collent jamais à l'anneau ni entre eux, quel que
    // soit l'espacement choisi — en 1.8.8 l'arc intérieur
    // devenait invisible, écrasé contre l'anneau.
    static final float MIN_ARC_GAP_DP = 3f;
    /** Écart entre éléments en dp pour un curseur % donné. */
    static float spacingGapDp(float pct) {
        return Math.max(0f, Math.min(100f, pct)) * 0.12f;
    }
    public float edgeMargin = 8.5f; // dp between last item and capsule edge
    public float haloPct = 70f; // max halo strength, 0-100 %
    public float ringReliefPct = 40f; // ring/arc relief (1.6.6), 0-100 %
    public boolean batteryGradient = true;
    // 1.3.5 (Vincent) : false = toutes les couleurs du dégradé
    // réparties sur l'anneau/arc continu ; true = seule la
    // couleur interpolée de l'état actuel, sur tout l'anneau/arc.
    public boolean gradientCurrentStateOnly = false;
    public boolean wifiGradient = true;
    public boolean cellularGradient = true;
    public int batteryLow = Color.rgb(248,113,113), batteryMid = Color.rgb(251,191,36), batteryHigh = Color.rgb(74,222,128);
    public int wifiLow = Color.rgb(248,113,113), wifiMid = Color.rgb(251,191,36), wifiHigh = Color.rgb(125,211,252);
    public int cellularLow = Color.rgb(248,113,113), cellularMid = Color.rgb(251,191,36), cellularHigh = Color.rgb(167,243,208);

    // Effective halo, recomputed each draw: full strength when the capsule
    // background is transparent, fading to 40 % of the slider value when it
    // is opaque (strength = haloPct/100 * (1 - 0.6 * capsuleOpacity)).
    // Date formats reused across draws (audit 2026-12-17): creating
    // three SimpleDateFormats per onDraw, 1x/s permanent and 30x/s
    // while charging, was pure allocation churn. Main thread only.
    private final SimpleDateFormat fmtTime =
            new SimpleDateFormat("HH:mm", L.locale());
    private final SimpleDateFormat fmtDay =
            new SimpleDateFormat("d", L.locale());
    private SimpleDateFormat fmtWeekday =
            new SimpleDateFormat("EEE", L.locale());
    private String fmtLanguage = L.locale().getLanguage();
    private float haloRadiusPx = 0;
    private int haloAlpha = 0;
    private int inactiveAlpha = 65;

    private void applyHalo(Paint p) {
        if (itemOutline && (!showIsland || islandAlpha == 0)) {
            p.clearShadowLayer(); // contour net, aucun ombrage (1.1.4)
        } else if (haloAlpha <= 0) p.clearShadowLayer();
        else p.setShadowLayer(haloRadiusPx, 0, dp(0.3f),
                Color.argb(haloAlpha, 0, 0, 0));
    }

    // Ring/arcs get a slightly stronger halo: their gradient colours are
    // mid-tones that wash out on light backgrounds (Vincent, 1.2.9).
    private float capsuleOpacity = 0f;

    private void applyRingHalo(Paint p) {
        if (haloAlpha <= 0) { p.clearShadowLayer(); return; }
        int alpha = Math.min(255, haloAlpha + Math.round(45 * (1f - capsuleOpacity)));
        p.setShadowLayer(haloRadiusPx + dp(0.8f) * (1f - capsuleOpacity), 0, dp(0.3f),
                Color.argb(alpha, 0, 0, 0));
    }

    /** Relief scale (1.9.1, Vincent): the slider now reaches the
     *  old hypothetical 150 % at 100 %. Every relief ingredient —
     *  shadow alpha, rim alpha, and past the old maximum the shadow
     *  blur/offset and rim width — is driven by this 0..1.5 scale,
     *  for the battery ring and the Wi-Fi/cellular arcs alike. */
    private float reliefScale() {
        return Math.max(0f, Math.min(100f, ringReliefPct)) * 1.5f / 100f;
    }

    // Battery ring relief: narrow, precise shadow. Alpha follows
    // the 1.5x scale (saturating at opaque black from ~67 %);
    // beyond the old 100 % point, blur and downward offset keep
    // growing modestly so 100 % genuinely reads stronger than the
    // old maximum instead of merely hitting the alpha ceiling.
    // The readability halo never feeds this shadow.
    private void applyBatteryRelief(Paint p) {
        if (!showIsland || islandAlpha == 0) { p.clearShadowLayer(); return; }
        float relief = reliefScale();
        if (relief <= 0) { p.clearShadowLayer(); return; }
        int alpha = Math.round(255f
                * (float) Math.pow(Math.min(1f, relief), 0.8));
        float beyond = Math.max(0f, relief - 1f); // 0 at old 100 %, .5 at new 100 %
        p.setShadowLayer(dp(1.5f * (1f + 0.5f * beyond)), 0,
                dp(0.9f * (1f + 0.5f * beyond)),
                Color.argb(alpha, 0, 0, 0));
    }

    // Relief des arcs, variante B (1.8.12, choix Vincent) :
    // exactement la même ombre étroite que l'anneau batterie,
    // sans le halo de lisibilité. En 1.8.11 le halo, plus fort
    // et plus large, masquait le curseur et bavait sur l'onde
    // à son arrivée. Le liseré clair renforcé de drawSegments
    // fait ressortir un arc sombre sur fond sombre ; à relief
    // 0, les arcs n'ont donc plus d'ombre du tout.
    private void applyArcRelief(Paint p) {
        applyBatteryRelief(p);
    }

    // 1.3.3 : paramètres d'ombre du relief partagés anneau/arcs,
    // pour la silhouette décalée des arcs.
    private int reliefShadowAlpha(float relief) {
        return Math.round(255f
                * (float) Math.pow(Math.min(1f, relief), 0.8));
    }

    private float reliefShadowOffsetDp(float relief) {
        float beyond = Math.max(0f, relief - 1f);
        return 0.9f * (1f + 0.5f * beyond);
    }

    // 1.3.4 (Vincent) : le liseré blanc épais recouvrait l'arc
    // et délavai\u0300t la couleur (bleu vif quasi blanc à 100 %).
    // Liseré fin, hors de l'arc comme celui de l'anneau, alpha
    // plafonné bas et teinté dans la couleur de l'arc/anneau
    // éclaircie, jamais blanc pur : la saturation survit, le
    // relief se lit à l'ombre + ce filet teinté.
    private int reliefHighlightColor(int base, float relief,
            float alphaPerRelief, int alphaCap) {
        int tinted = blend(luminous(base), Color.WHITE, 0.45f);
        int alpha = Math.min(alphaCap,
                Math.round(alphaPerRelief * relief));
        return Color.argb(alpha, Color.red(tinted),
                Color.green(tinted), Color.blue(tinted));
    }

    // Render-time vividness for ring/arc colours: saturation up, value
    // pulled into a vivid band. Stored user colours are untouched; the
    // gradient just reads deeper on white without going neon on black
    // (amber/green defaults were too pale on light backgrounds).
    // Vivid colours cached (1.9.6): HSV conversion ran for every
    // segment/ring on every animation frame; colours change only
    // when the user edits them. Bounded, main thread only.
    private static final java.util.Map<Integer, Integer> VIVID_CACHE =
            new java.util.HashMap<>();
    private static final float[] HSV_TMP = new float[3];

    static int vivid(int color) {
        Integer cached = VIVID_CACHE.get(color);
        if (cached != null) return cached;
        int result = vividUncached(color);
        if (VIVID_CACHE.size() > 64) VIVID_CACHE.clear();
        VIVID_CACHE.put(color, result);
        return result;
    }

    private static int vividUncached(int color) {
        float[] hsv = HSV_TMP;
        Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.08f) return color; // greys/white stay as chosen
        hsv[1] = Math.min(1f, hsv[1] * 1.35f + 0.06f);
        hsv[2] = Math.max(0.72f, Math.min(0.94f, hsv[2] * 1.04f));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    // Luminance anneau/arcs (1.3.0, Vincent) : le dégradé se
    // voyait mal, couleurs trop atténuées. Rendu plus lumineux
    // que vivid() (qui reste pour la date) : saturation et
    // valeur relevées, plancher haut. Couleurs stockées intactes.
    private static final java.util.Map<Integer, Integer> LUMINOUS_CACHE =
            new java.util.HashMap<>();
    static int luminous(int color) {
        Integer cached = LUMINOUS_CACHE.get(color);
        if (cached != null) return cached;
        float[] hsv = HSV_TMP;
        Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.08f) {
            hsv[2] = Math.max(0.78f, Math.min(1f, hsv[2] * 1.18f));
        } else {
            hsv[1] = Math.min(1f, hsv[1] * 1.5f + 0.10f);
            hsv[2] = Math.max(0.88f, Math.min(1f, hsv[2] * 1.12f));
        }
        int result = Color.HSVToColor(Color.alpha(color), hsv);
        if (LUMINOUS_CACHE.size() > 64) LUMINOUS_CACHE.clear();
        LUMINOUS_CACHE.put(color, result);
        return result;
    }

    // Épaisseurs d'arcs (1.3.0, Vincent) : l'arc continu suit
    // l'épaisseur de l'anneau (plafond pour ne pas écraser
    // l'espace vital au curseur max), le segmenté réagit plus
    // qu'avant (0,60x au lieu de 0,45x). La géométrie réservée
    // (rayon, boîte, courbure) est calculée à l'épaisseur de
    // référence et ne bouge pas avec le curseur : le trait
    // grandit symétriquement autour du rayon fixe, dans
    // l'espace vital réservé, où que soit l'arc sur le Monocle.
    static final float ARC_REF_THICKNESS_DP = 3.2f;
    float segmentedStrokeDp() {
        return Math.max(1.4f, Math.min(3.2f, thicknessDp * 0.60f));
    }
    float continuousStrokeDp() {
        return Math.max(1.8f, Math.min(4.6f, thicknessDp));
    }
    float reservedArcStrokeDp() {
        return arcStyle == 1 ? ARC_REF_THICKNESS_DP
                : Math.max(1.4f, ARC_REF_THICKNESS_DP * 0.60f);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Reused draw geometry (1.9.6): no Path/RectF/array allocation
    // per animation frame. Main thread only.
    private final Path islandPath = new Path();
    private final Path wavePath = new Path();
    private final Path tmpPath = new Path();
    private final Path tmpPath2 = new Path();
    private final RectF tmpRect = new RectF();
    private final RectF ringOval = new RectF();
    private final RectF innerOval = new RectF();
    private final RectF outerOval = new RectF();
    private final RectF rimInner = new RectF();
    private final RectF rimOuter = new RectF();
    private final boolean[] shownArr = new boolean[9];
    private final boolean[] rightArr = new boolean[9];
    private final float[] widthsArr = new float[9];
    private final float[] centersArr = new float[9];
    private final float[] boxInnerArr = new float[9];
    private final float[] boxOuterArr = new float[9];
    private final boolean[] fixedArr = new boolean[9];
    private final float[] cursorArr = new float[2];
    @SuppressWarnings("unchecked")
    private final java.util.List<Integer>[] idsPerSideArr =
            new java.util.List[2];
    private String islandSignature = null;
    private SweepGradient batteryGradientShader;
    private SweepGradient batteryGradientShaderMirror;
    private String gradientSignature = null;
    private final Matrix gradientMatrix = new Matrix();
    // Labels cached per minute (time/date/weekday) and per
    // battery state: formatting ran on every frame before.
    private long labelMinute = -1;
    private String cachedTimeLabel = "", cachedDateLabel = "";
    private String cachedWeekdayLabel = "", cachedBatteryLabel = "";
    private int cachedBatteryLabelPct = -1;
    private boolean cachedBatteryLabelCharging = false;
    // Capsule dirty rect for animation frames: the overlay window
    // is full-screen, but only the capsule strip needs repainting
    // between ticker seconds (stick rotation/HUD force full).
    private final android.graphics.Rect capsuleDirty =
            new android.graphics.Rect();
    private boolean capsuleDirtyValid = false;

    public RingView(Context context) {
        super(context);
        setWillNotDraw(false);
    }


    /** Draw the filled battery arc(s) for the chosen drain
     *  direction (1.2.8). Anti-horaire (1, historical): from the
     *  top, clockwise. Horaire (0): from the top, counter-
     *  clockwise, so the free end travels clockwise as the level
     *  falls. Distribué (2): half the sweep each side of the top.
     *  Gradient (1.2.12, Vincent) inverted: full colour at the
     *  top extremities where the ring is eaten first, low colour
     *  at the bottom anchor / last remaining arc. One symmetric
     *  shader serves every mode. */
    private void drawBatteryArcs(Canvas canvas, RectF oval,
                                 float sweep, Paint paint,
                                 boolean useGradient) {
        if (sweep <= 0) return;
        int mode = Math.max(0, Math.min(2, ringDrainDirection));
        if (mode == 1) {
            if (useGradient && batteryGradient && !gradientCurrentStateOnly) {
                paint.setShader(batteryGradientShader);
            }
            canvas.drawArc(oval, -90, sweep, false, paint);
        } else if (mode == 0) {
            if (useGradient && batteryGradient && !gradientCurrentStateOnly) {
                paint.setShader(batteryGradientShader);
            }
            canvas.drawArc(oval, -90, -sweep, false, paint);
        } else {
            if (useGradient && batteryGradient && !gradientCurrentStateOnly) {
                paint.setShader(batteryGradientShader);
            }
            // 1.2.11 (Vincent) : l'anneau se vide par le HAUT.
            // Distribué ancré en bas : trou symétrique au sommet,
            // extrémités descendant des deux côtés quand ça baisse.
            canvas.drawArc(oval, 90f - sweep / 2f, sweep / 2f, false, paint);
            if (useGradient && batteryGradient && !gradientCurrentStateOnly) {
                paint.setShader(batteryGradientShader);
            }
            canvas.drawArc(oval, 90f, sweep / 2f, false, paint);
        }
        if (useGradient) paint.setShader(null);
    }

    /** Precursor origins (1.2.10, idée de base Vincent) : TWO
     *  luminous points, born at EACH extremity of the filled
     *  battery arc, in every drain mode. Simple modes: the fixed
     *  top end and the free end. Distributed: the two free ends.
     *  Each point travels a tour along the ring (the long way
     *  round, at least half a turn) to the OPPOSITE equator: the
     *  more easterly extremity sends its point to the west
     *  equator point, the other to the east one, so the wave then
     *  leaves on both sides. Travel uses one shared eased clock
     *  (angle = origin + travel * ease), so each point's angular
     *  speed is proportional to its own travel distance and both
     *  arrive at their equator at exactly the same moment. */
    private int precursorOrigins(float sweep, float[] origin,
                                 float[] target) {
        int mode = Math.max(0, Math.min(2, ringDrainDirection));
        float a, b;
        if (mode == 2) {
            a = 90f - sweep / 2f;
            b = 90f + sweep / 2f;
        } else {
            a = -90f;
            b = mode == 1 ? -90f + sweep : -90f - sweep;
        }
        // Normalise both extremities to [-180, 180).
        a = ((a + 180f) % 360f + 360f) % 360f - 180f;
        b = ((b + 180f) % 360f + 360f) % 360f - 180f;
        // More easterly extremity (larger cos) -> west equator,
        // the other -> east equator. Ties (0 % / 100 %, ends
        // together) keep a eastbound, b westbound, opposite tours.
        boolean aEast = Math.cos(Math.toRadians(a))
                >= Math.cos(Math.toRadians(b));
        origin[0] = a;
        origin[1] = b;
        target[0] = longWayTarget(a, aEast ? 180f : 0f);
        target[1] = longWayTarget(b, aEast ? 0f : 180f);
        return 2;
    }

    /** Continuous target angle for an equator point (0 = east,
     *  180 = west) reached from origin by the LONG way round the
     *  ring: travel magnitude in [180, 360], a real tour, never
     *  the short descent. Direction is whichever way round is
     *  longer; exactly opposite (180 either way) goes clockwise
     *  for east, counter-clockwise for west, keeping the two
     *  points counter-rotating in the symmetric cases. */
    private static float longWayTarget(float origin, float equator) {
        float cw = ((equator - origin) % 360f + 360f) % 360f;
        if (cw == 0f) cw = 360f;
        float ccw = cw - 360f;
        if (cw > 180f) return origin + cw;
        if (cw < 180f) return origin + ccw;
        return origin + (equator == 0f ? 180f : -180f);
    }

    /** Precursor (1.8.6, idée Vincent, reprise 1.2.9) : deux
     *  points lumineux naissent de chaque extrémité de l'anneau
     *  batterie, parcourent chacun un tour jusqu'à l'équateur
     *  opposé, vitesse proportionnelle à la distance pour arriver
     *  au même moment, partent vers les arcs
     *  en petits points, puis se transforment en onde de
     *  propagation. Durée proportionnelle à celle de l'onde, bornée. */
    static int precursorMs(int monocleAnimMs) {
        return Math.max(350, Math.min(900,
                Math.round(Math.max(200, monocleAnimMs) * 0.55f)));
    }

    /** Shared clock: precursor points, then propagation wave, then
     *  rest. The charging pulse peaks as the wave leaves. The
     *  "Fréquence des ondes" slider sets the total period
     *  (2,5–60 s): it stretches/shrinks the rest, never the wave
     *  itself; a minimum 300 ms rest survives even if the wave
     *  speed alone exceeds the chosen period. */
    static long monocleCycleMs(int monocleAnimMs, int precursorMs,
                               int pulsePeriodMs) {
        long active = precursorMs + Math.max(200, monocleAnimMs);
        return Math.max(active + 300L,
                Math.max(2500, Math.min(60000, pulsePeriodMs)));
    }

    long frameDelayMs() {
        return animFps == 30 ? 33L : animFps == 45 ? 22L : 16L;
    }

    /** Migration, une seule fois : l'ancien espacement en dp
     *  (0-20, défaut 4) donne le curseur % de départ à dp x 10
     *  (défaut 4 dp -> 40 % -> écart 4,8 dp, proche de l'ancien). */
    static void migrateItemSpacing(android.content.SharedPreferences prefs) {
        if (prefs.contains("itemSpacingPct")
                && prefs.contains("itemSpacingBaseDp")) return;
        float oldDp = Math.max(0f, Math.min(20f,
                Prefs.floatValue(prefs, "itemSpacing", 4f)));
        android.content.SharedPreferences.Editor e = prefs.edit();
        if (!prefs.contains("itemSpacingBaseDp")) {
            e.putFloat("itemSpacingBaseDp", oldDp);
        }
        if (!prefs.contains("itemSpacingPct")) {
            e.putFloat("itemSpacingPct",
                    Math.max(0f, Math.min(100f, oldDp * 10f)));
        }
        e.apply();
    }

    static float itemSpacingPct(android.content.SharedPreferences prefs) {
        migrateItemSpacing(prefs);
        return Math.max(0f, Math.min(100f,
                Prefs.floatValue(prefs, "itemSpacingPct", 40f)));
    }


    /** Charging pulse envelope, 0..1, phase-locked so it rises
     *  during the points' travel and peaks when the wave leaves
     *  (precursorMs into the cycle), then resorbs. */
    static float chargingPulse(long nowMs, int monocleAnimMs,
                               int ringAnimMs, int precursorMs,
                               int pulsePeriodMs) {
        long period = monocleCycleMs(monocleAnimMs, precursorMs,
                pulsePeriodMs);
        long pulseMs = Math.max(200, Math.min(ringAnimMs, period));
        long lead = Math.min(250, Math.round(pulseMs * 0.12f));
        long phase = Math.floorMod(nowMs - (precursorMs - lead), period);
        if (phase >= pulseMs) return 0f;
        float q = phase / (float) pulseMs;
        float rise = Math.min(1f, q / 0.12f);
        rise = rise * rise * (3f - 2f * rise); // smoothstep
        float decay = (float) Math.pow(Math.max(0f, (1f - q) / 0.88f), 1.6);
        return Math.min(1f, rise * decay);
    }

    static boolean chargingPulseActive(long nowMs, int monocleAnimMs,
                                       int ringAnimMs, int precursorMs,
                                       int pulsePeriodMs) {
        long period = monocleCycleMs(monocleAnimMs, precursorMs,
                pulsePeriodMs);
        long pulseMs = Math.max(200, Math.min(ringAnimMs, period));
        long lead = Math.min(250, Math.round(pulseMs * 0.12f));
        return Math.floorMod(nowMs - (precursorMs - lead), period) < pulseMs;
    }

    private boolean screenInteractive() {
        if (preview) return true;
        try {
            if (powerManager == null) {
                powerManager = (android.os.PowerManager)
                        getContext().getSystemService(Context.POWER_SERVICE);
            }
            return powerManager == null || powerManager.isInteractive();
        } catch (Exception ignored) {
            return true;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long nowMs = System.currentTimeMillis();
        boolean frame = false; // single ~60 fps chain, see end of onDraw
        boolean stickRotated = !preview && stickRotationDeg != 0f
                && centerX >= 0 && centerY >= 0;
        // Anti-burn-in: imperceptible drift of the whole Monocle
        // drawing (infos + halo), ~2 px horizontal / 1.4 px
        // vertical amplitude on a 4-minute Lissajous cycle,
        // applied on redraws that already happen (1 s ticker /
        // animation frames): zero extra frame.
        boolean drifted = !preview; // anti-marquage toujours actif, sans option (1.8.6)
        if (stickRotated || drifted) {
            canvas.save();
            if (stickRotated) canvas.rotate(stickRotationDeg, centerX, centerY);
            if (drifted) {
                double phase = 2.0 * Math.PI * (nowMs % 240000L) / 240000.0;
                canvas.translate((float) (2.0 * Math.sin(phase)),
                        (float) (1.4 * Math.cos(phase)));
            }
        }
        float cx = centerX >= 0 ? centerX : getWidth() / 2f;
        float cy = centerY >= 0 ? centerY : dp(54);
        if (preview) {
            cx = getWidth() / 2f;
            cy = getHeight() / 2f;
            // fake camera hole
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.BLACK);
            canvas.drawCircle(cx, cy, dp(13), paint);
            paint.setColor(Color.rgb(35, 55, 70));
            canvas.drawCircle(cx - dp(3), cy - dp(3), dp(4.5f), paint);
        }
        float r = dp(radiusDp);
        capsuleOpacity = showIsland ? Math.max(0, Math.min(255, islandAlpha)) / 255f : 0f;
        float haloStrength = Math.max(0, Math.min(100, haloPct)) / 100f
                * (1f - 0.6f * capsuleOpacity);
        haloRadiusPx = dp(1.2f + 2.8f * haloStrength);
        haloAlpha = haloStrength <= 0.01f ? 0
                : Math.min(235, Math.round(80 + 190 * haloStrength));
        // Inactive segments / ghost ring: lifted when the background is weak
        // so they stay perceptible on light backgrounds.
        inactiveAlpha = Math.round(65 + 55 * (1f - capsuleOpacity)
                * Math.max(0, Math.min(100, haloPct)) / 100f);

        // Dynamic layout: time/battery sit at the same gap from their arc,
        // icons outside them; capsule wraps whatever is enabled.
        textPaint.setTextSize(dp(12));
        textPaint.setFakeBoldText(true);
        long minute = nowMs / 60000L;
        if (!fmtLanguage.equals(L.locale().getLanguage())) {
            fmtLanguage = L.locale().getLanguage();
            fmtWeekday = new SimpleDateFormat("EEE", L.locale());
            labelMinute = -1;
        }
        if (minute != labelMinute) {
            labelMinute = minute;
            Date date = new Date(nowMs);
            cachedTimeLabel = fmtTime.format(date);
            cachedDateLabel = fmtDay.format(date);
            cachedWeekdayLabel = fmtWeekday.format(date);
        }
        String timeLabel = cachedTimeLabel;
        if (battery != cachedBatteryLabelPct
                || charging != cachedBatteryLabelCharging) {
            cachedBatteryLabelPct = battery;
            cachedBatteryLabelCharging = charging;
            cachedBatteryLabel = battery + "%" + (charging ? " ⚡" : "");
        }
        String batteryLabel = cachedBatteryLabel;
        float spacing = dp(spacingGapDp(itemSpacingPct));
        float textGap = dp(5) + spacing;
        float timeW = textPaint.measureText(timeLabel);
        float batteryW = textPaint.measureText(batteryLabel);
        String dateLabel = cachedDateLabel;
        float dateW = textPaint.measureText(dateLabel) + dp(11);
        // Each item chooses its side and its order from the centre outward.
        String weekdayLabel = cachedWeekdayLabel;
        float weekdayW = textPaint.measureText(weekdayLabel);
        float weatherW = textPaint.measureText(weatherTemp) + dp(22);
        boolean[] shown = shownArr;
        shown[0] = showWifi; shown[1] = showCellular; shown[2] = showTime;
        shown[3] = showPercent; shown[4] = showDate; shown[5] = showWeekday;
        shown[6] = showSound; shown[7] = showMode; shown[8] = showWeather;
        boolean[] rightSide = rightArr;
        rightSide[0] = wifiRight; rightSide[1] = cellularRight;
        rightSide[2] = timeRight; rightSide[3] = batteryRight;
        rightSide[4] = dateRight; rightSide[5] = weekdayRight;
        rightSide[6] = soundRight; rightSide[7] = modeRight;
        rightSide[8] = weatherRight;
        float[] widths = widthsArr;
        widths[0] = 0; widths[1] = 0; widths[2] = timeW;
        widths[3] = batteryW; widths[4] = dateW; widths[5] = weekdayW;
        widths[6] = dp(25); widths[7] = dp(25); widths[8] = weatherW;
        float[] centers = centersArr;
        java.util.Arrays.fill(centers, 0f);
        // Rayon des arcs FIXE (1.8.10) : anneau caméra + marge
        // minimale, jamais fonction de l'espacement. En 1.8.9
        // arcGap = max(espacement, marge) faisait grandir les
        // arcs avec le curseur (à 69 % : écart 8,3 dp au lieu
        // de 3). L'espacement ne déplace que les éléments
        // textuels/icônes et la largeur du halo. drawSegments
        // scales radii by 0.92 and puts the inner orbit 3.4dp
        // inside the outer one.
        // Géométrie réservée fixe (1.3.0) : rayon/courbure/boîte
        // calculés à l'épaisseur de référence, jamais fonction
        // du curseur d'épaisseur. Épaissir ne grandit plus les
        // arcs ni ne déplace les voisins ; le trait grandit
        // symétriquement autour du rayon fixe.
        float arcStroke = dp(reservedArcStrokeDp());
        float arcGap = dp(MIN_ARC_GAP_DP);
        float arcBaseR = (r + dp(ARC_REF_THICKNESS_DP) / 2f + arcGap
                + dp(Math.max(1.4f, ARC_REF_THICKNESS_DP * 0.60f)) / 2f
                + dp(3.4f)) / 0.92f;
        float wifiArcR = arcBaseR, cellularArcR = arcBaseR;
        float wifiArcShift = 0, cellularArcShift = 0;
        float[] cursor = cursorArr;
        cursor[0] = r + dp(2.5f); cursor[1] = r + dp(2.5f);
        // Boîtes des éléments le long de l'axe (distance au centre),
        // pour la répartition de l'espace libre ci-dessous.
        float[] boxInner = boxInnerArr;
        float[] boxOuter = boxOuterArr;
        boolean[] fixedItem = fixedArr;
        java.util.Arrays.fill(fixedItem, false);
        java.util.List<Integer>[] idsPerSide = idsPerSideArr;
        for (int side = 0; side < 2; side++) {
            boolean right = side == 1;
            float sign = right ? 1 : -1;
            // element ids on this side, sorted by order
            java.util.List<Integer> ids = idsPerSide[side];
            if (ids == null) {
                ids = new java.util.ArrayList<>();
                idsPerSide[side] = ids;
            } else {
                ids.clear();
            }
            for (int id = 0; id < 9; id++) if (shown[id] && rightSide[id] == right) ids.add(id);
            ids.sort((a, b) -> Integer.compare(elementOrder[a], elementOrder[b]));
            idsPerSide[side] = ids;
            int arcsOnSide = 0;
            for (int id : ids) if (id < 2) arcsOnSide++;
            int arcIndex = 0;
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                if (id < 2) {
                    // Arc size never grows with its place: outer arc capped at
                    // capsule height, inner arc smaller when both share a side.
                    // Emboîtés : Wi-Fi dedans, réseau dehors, avec la
                    // même marge minimale entre les deux arcs qu'entre
                    // l'arc intérieur et l'anneau.
                    float radius = arcsOnSide == 2 && id != 0
                            ? arcBaseR + (arcStroke + arcGap) / 0.92f
                            : arcBaseR;
                    // The arc follows its place inside an invisible bounding box:
                    // its innermost curve ends (top/bottom tips) stay inside the
                    // slot, so it never overlaps the neighbouring item.
                    // Nested arcs are always concentric on the camera,
                    // wherever they sit in the order: a shifted centre
                    // made one swallow the other (1.7.16).
                    boolean concentric = i == 0 || arcsOnSide == 2;
                    float cosTip = 0.812f; // cos(35.6 deg), arc tip angle
                    // Bounding box rule: the arc occupies a rectangle from its
                    // innermost tips to its outermost bulge (mid-height). The
                    // gap to neighbours is measured from that rectangle, the
                    // same textGap as between any two items — the roundness
                    // never eats into the spacing.
                    float halfStroke = arcStroke / 2f; // réservé, fixe
                    float shift = concentric ? 0
                            : Math.max(0, cursor[side] + textGap + halfStroke
                                    - radius * cosTip);
                    if (concentric) {
                        cursor[side] = Math.max(cursor[side], radius + halfStroke);
                    } else {
                        cursor[side] = shift + radius + halfStroke;
                    }
                    arcIndex++;
                    if (id == 0) { wifiArcR = radius; wifiArcShift = shift; }
                    else { cellularArcR = radius; cellularArcShift = shift; }
                    centers[id] = cx + sign * radius;
                    // Boîte visuelle de l'arc : pointes internes ->
                    // renflement externe. Concentrique = fixe, il
                    // ne peut pas quitter le centre caméra.
                    boxInner[id] = shift + radius * cosTip - halfStroke;
                    boxOuter[id] = shift + radius + halfStroke;
                    fixedItem[id] = concentric;
                } else if (id < 6 || id == 8) {
                    boxInner[id] = cursor[side] + textGap;
                    centers[id] = cx + sign * (boxInner[id] + widths[id] / 2f);
                    cursor[side] += textGap + widths[id];
                    boxOuter[id] = cursor[side];
                } else {
                    boxInner[id] = cursor[side];
                    centers[id] = cx + sign * (cursor[side] + dp(17));
                    cursor[side] += dp(25) + spacing;
                    boxOuter[id] = cursor[side];
                }
            }
        }
        // Symétrie cochée (1.8.9) : le côté le plus occupé dicte
        // la largeur ; le côté plus vide répartit le surplus
        // équitablement entre ses espacements (écarts entre
        // éléments successifs) pour occuper la même largeur. Les
        // arcs concentriques restent fixes sur la caméra : le
        // surplus va dans les écarts après eux. Décaler vers
        // l'extérieur ne peut qu'augmenter les marges des arcs.
        // Symétrie décochée : rien à faire, chaque côté a déjà sa
        // largeur propre, items + espacement choisi.
        if (symmetricMonocle) {
            float targetExtent = Math.max(cursor[0], cursor[1]);
            for (int side = 0; side < 2; side++) {
                float extra = targetExtent - cursor[side];
                java.util.List<Integer> ids = idsPerSide[side];
                if (extra <= 0f || ids.isEmpty()) continue;
                float sign = side == 1 ? 1f : -1f;
                // Écarts éligibles : avant chaque élément mobile
                // qui n'est pas le premier de la liste, plus le cas
                // d'un élément mobile unique (décalé du surplus).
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
                        centers[id] += sign * shift;
                        boxInner[id] += shift;
                        boxOuter[id] += shift;
                        if (id == 0) wifiArcShift += shift;
                        else if (id == 1) cellularArcShift += shift;
                    }
                }
                cursor[side] = targetExtent;
            }
        }
        float timeCx = centers[2], batteryCx = centers[3], dateCx = centers[4];
        float weekdayCx = centers[5], soundCx = centers[6], modeCx = centers[7];
        float leftExtent = cx - cursor[0];
        float rightExtent = cx + cursor[1];
        if (symmetricMonocle) {
            // Symmetric Monocle (1.7.23): background and wave take
            // the longer side on both sides of the camera centre,
            // whatever the item imbalance; waist pinch unchanged.
            float half = Math.max(cursor[0], cursor[1]);
            leftExtent = cx - half;
            rightExtent = cx + half;
        }

        // Capsule strip for dirty-rect animation frames.
        capsuleDirty.set(
                (int) Math.floor(leftExtent - dp(edgeMargin + 10f)),
                (int) Math.floor(cy - r - dp(14f)),
                (int) Math.ceil(rightExtent + dp(edgeMargin + 10f)),
                (int) Math.ceil(cy + r + dp(14f)));
        capsuleDirtyValid = !stickRotated && !preview;
        if (showIsland && islandAlpha > 0) {
            float height = (r + dp(2.5f)) * 2; // flush with the battery ring itself
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.clearShadowLayer();
            paint.setColor(Color.argb(Math.max(0, Math.min(255, islandAlpha)), 8, 10, 14));
            // Waist (1.7.11): background pinches gently top/bottom at
            // the centre so the battery ring protrudes and stands out,
            // keeping presence behind it; lobes keep rounded ends.
            float islL = leftExtent - dp(edgeMargin);
            float islR = rightExtent + dp(edgeMargin);
            float corner = height / 2f * Math.max(0, Math.min(100, islandCorner)) / 100f;
            // Capsule outline cached by geometry (1.9.6): the
            // 144-point waist path only rebuilds when the layout
            // actually moves, not on every animation frame.
            String islSig = islL + "|" + islR + "|" + cx + "|" + cy
                    + "|" + height + "|" + corner + "|" + waistOn;
            android.graphics.Path islPath = islandPath;
            if (!islSig.equals(islandSignature)) {
                islandSignature = islSig;
                islPath.reset();
                int steps = 72;
                for (int i = 0; i <= steps; i++) {
                    float x = islL + (islR - islL) * i / steps;
                    float half = waistHalf(x, cx, islL, islR,
                            height / 2f, corner);
                    if (i == 0) islPath.moveTo(x, cy - half);
                    else islPath.lineTo(x, cy - half);
                }
                for (int i = steps; i >= 0; i--) {
                    float x = islL + (islR - islL) * i / steps;
                    float half = waistHalf(x, cx, islL, islR,
                            height / 2f, corner);
                    islPath.lineTo(x, cy + half);
                }
                islPath.close();
            }
            canvas.drawPath(islPath, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(0.7f));
            paint.setColor(Color.argb(Math.max(0, Math.min(90, islandAlpha)), 255, 255, 255));
            canvas.drawPath(islPath, paint);
        }
        // Propagation wave (1.7.19): every ~4.5 s a soft accent wave
        // leaves the inner ring, crosses the outer arcs and fades out
        // to the last visible item on each side, then resorbs. ~60 fps
        // during the active wave, nothing between cycles. Same clock
        // as the charging pulse below: ring first, then propagation.
        int precursor = (monocleAnim && showRing) ? precursorMs(monocleAnimMs) : 0;
        long cyclePos = Math.floorMod(nowMs,
                monocleCycleMs(monocleAnimMs, precursor, pulsePeriodMs));
        if (monocleAnim) {
            long cycle = cyclePos - precursor;
            if (cycle >= 0 && cycle < Math.max(200, monocleAnimMs)) {
                float p = cycle / (float) Math.max(200, monocleAnimMs);
                float ease = 1f - (1f - p) * (1f - p);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setShader(null);
                paint.clearShadowLayer();
                // Onde légèrement accentuée (1.8.11), surtout accent
                // foncé : alpha relevé et couleur éclaircie selon la
                // luminance, lisible sur le fond sombre de la capsule.
                float waveLum = Accent.luminance(accent);
                float darkBoost = waveLum >= 0.30f ? 0f
                        : Math.min(1f, (0.30f - waveLum) / 0.30f);
                int waveColor = Accent.blend(accent, Color.WHITE,
                        0.08f + 0.30f * darkBoost);
                for (int i = 2; i >= 0; i--) {
                    float k = Math.max(0f, ease - i * 0.06f);
                    float hl = r + ((cx - leftExtent) - r) * k;
                    float hr = r + ((rightExtent - cx) - r) * k;
                    float hh = r + dp(2.5f) * k;
                    paint.setStrokeWidth(dp(1.6f - i * 0.4f));
                    int waveAlpha = Math.round((1f - p)
                            * (165 - i * 45 + 60 * darkBoost));
                    paint.setColor(Accent.withAlpha(waveColor,
                            Math.min(255, waveAlpha)));
                    // Same waist pinch as the island background
                    // (1.7.22): the wave hugs the pinched outline
                    // instead of floating in the void top/bottom.
                    float wl2 = cx - hl, wr2 = cx + hr;
                    float wCorner = hh * Math.max(0, Math.min(100, islandCorner)) / 100f;
                    android.graphics.Path wPath = wavePath;
                    wPath.reset();
                    int wSteps = 72;
                    for (int j = 0; j <= wSteps; j++) {
                        float x = wl2 + (wr2 - wl2) * j / wSteps;
                        float half = waistHalf(x, cx, wl2, wr2, hh, wCorner);
                        if (j == 0) wPath.moveTo(x, cy - half);
                        else wPath.lineTo(x, cy - half);
                    }
                    for (int j = wSteps; j >= 0; j--) {
                        float x = wl2 + (wr2 - wl2) * j / wSteps;
                        float half = waistHalf(x, cx, wl2, wr2, hh, wCorner);
                        wPath.lineTo(x, cy + half);
                    }
                    wPath.close();
                    canvas.drawPath(wPath, paint);
                }
                frame = true;
            }
        }
        float stroke = dp(thicknessDp);

        // Side arcs first (wifi left, cellular right), concentric and slightly larger.
        boolean nestedArcs = showWifi && showCellular && wifiRight == cellularRight;
        if (showWifi) drawSegments(canvas, cx + (wifiRight ? wifiArcShift : -wifiArcShift), cy, wifiArcR, !wifiRight, wifiLevel, wifiLow, wifiMid, wifiHigh, wifiGradient, nestedArcs);
        if (showCellular) drawSegments(canvas, cx + (cellularRight ? cellularArcShift : -cellularArcShift), cy, cellularArcR, !cellularRight, cellularLevel, cellularLow, cellularMid, cellularHigh, cellularGradient, nestedArcs);

        // Battery ring: faint full circle + coloured arc from the top, clockwise.
        // Relief rim: fine light line just outside the ring's outer
        // edge, drawn first so the ring overlaps its inner half.
        // 1.9.1 scale: alpha 42 at the 40 % default, 105 at 100 %
        // (the old hypothetical 150 %), rim slightly wider past
        // the old maximum. Radius of the ring itself is unchanged.
        if (showRing) {
        float relief = reliefScale();
        if (relief > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStrokeWidth(dp(0.8f
                    * (1f + 0.25f * Math.max(0f, relief - 1f))));
            paint.setShader(null);
            paint.clearShadowLayer();
            paint.setColor(reliefHighlightColor(batteryHigh, relief, 45f, 70));
            canvas.drawCircle(cx, cy, r + stroke / 2f + dp(0.55f), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(stroke);
        paint.setColor(Color.argb(inactiveAlpha + 5, 255, 255, 255));
        applyBatteryRelief(paint);
        canvas.drawCircle(cx, cy, r, paint);

        if (batteryGradient && gradientCurrentStateOnly) {
            paint.setShader(null);
            paint.setColor(luminous(blend3(batteryLow, batteryMid,
                    batteryHigh,
                    Math.max(0, Math.min(100, battery)) / 100f)));
        } else if (batteryGradient) {
            String gradSig = cx + "|" + cy + "|" + batteryLow + "|"
                    + batteryMid + "|" + batteryHigh;
            if (!gradSig.equals(gradientSignature)
                    || batteryGradientShader == null) {
                gradientSignature = gradSig;
                // 1.2.12 (Vincent): gradient inverted. The ring
                // empties from the top, so full colour sits at the
                // top extremities (eaten first) and low colour at
                // the bottom anchor (last remaining). Symmetric
                // ramp top -> bottom -> top, same in every drain
                // mode (Horaire / Anti-horaire / Distribué).
                batteryGradientShader = new SweepGradient(cx, cy,
                        new int[]{luminous(batteryHigh), luminous(batteryMid),
                                luminous(batteryLow), luminous(batteryMid),
                                luminous(batteryHigh)},
                        new float[]{0f, 0.3f, 0.5f, 0.7f, 1f});
                gradientMatrix.reset();
                gradientMatrix.postRotate(-90, cx, cy);
                batteryGradientShader.setLocalMatrix(gradientMatrix);
                batteryGradientShaderMirror = batteryGradientShader;
            }
        } else {
            paint.setShader(null);
            paint.setColor(luminous(batteryHigh));
        }
        applyBatteryRelief(paint);
        ringOval.set(cx - r, cy - r, cx + r, cy + r);
        RectF oval = ringOval;
        float sweep = Math.max(0, Math.min(100, battery)) * 3.6f;
        drawBatteryArcs(canvas, oval, sweep, paint, true);
        paint.setShader(null);
        if (itemOutline && (!showIsland || islandAlpha == 0) && sweep > 0) {
            paint.setColor(Color.rgb(5, 8, 12));
            paint.setStrokeWidth(dp(0.7f));
            float ro = stroke / 2f + dp(0.35f);
            drawBatteryArcs(canvas, new android.graphics.RectF(cx - r - ro, cy - r - ro, cx + r + ro, cy + r + ro), sweep, paint, false);
            drawBatteryArcs(canvas, new android.graphics.RectF(cx - r + ro, cy - r + ro, cx + r - ro, cy + r - ro), sweep, paint, false);
            paint.setStrokeWidth(stroke);
        }
        paint.clearShadowLayer();
        // Charging pulse: the whole ring swells in brightness and
        // thickness, phase-locked to the propagation wave above, so
        // one wave visibly leaves the centre (ring, then arcs).
        // Replaces the travelling highlight along the charged arc.
        if (ringAnim && charging && sweep > 0) {
            float pulse = chargingPulse(nowMs, monocleAnimMs, ringAnimMs,
                    precursor, pulsePeriodMs);
            if (chargingPulseActive(nowMs, monocleAnimMs, ringAnimMs,
                    precursor, pulsePeriodMs)) {
                frame = true;
            }
            if (pulse > 0.01f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setShader(null);
                paint.clearShadowLayer();
                // Outer glow, full circle, breathing outward.
                paint.setStrokeWidth(stroke * (1.7f + 0.9f * pulse));
                paint.setColor(Accent.withAlpha(accent,
                        Math.round(95 * pulse)));
                float glowR = r + dp(0.9f) * pulse;
                canvas.drawCircle(cx, cy, glowR, paint);
                // Ghost ring brightens as a whole.
                paint.setStrokeWidth(stroke * (1f + 0.45f * pulse));
                paint.setColor(Color.argb(Math.round(70 * pulse),
                        255, 255, 255));
                canvas.drawCircle(cx, cy, r, paint);
                // Charged arc flashes white, thickest at the peak.
                paint.setStrokeWidth(stroke * (1f + 0.4f * pulse));
                paint.setColor(Accent.withAlpha(Color.WHITE,
                        Math.round(185 * pulse)));
                drawBatteryArcs(canvas, oval, sweep, paint, false);
            }
        }
        // Quick ring tour on Board open (1.7.7), 450 ms.
        long spinElapsed = nowMs - spinStartMs;
        int spinMs = Math.max(150, ringAnimMs * 450 / 2400);
        if (ringAnim && spinStartMs > 0 && spinElapsed < spinMs) {
            float p = spinElapsed / (float) spinMs;
            float ease = 1f - (1f - p) * (1f - p);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(stroke);
            paint.setColor(Accent.withAlpha(accent,
                    Math.round(235 * (1f - p * 0.55f))));
            drawItemArc(canvas, oval, -90 + spinDirection * 360f * ease,
                    spinDirection * 85f, false, paint);
            paint.setColor(Accent.withAlpha(accent,
                    Math.round(150 * (1f - p * 0.55f))));
            drawItemArc(canvas, oval, -90 + spinDirection * (360f * ease - 55f),
                    spinDirection * 50f, false, paint);
            frame = true;
        }

        // Precursor points (1.8.6, origins 1.2.9) : born at EACH
        // extremity of the filled arc, each travels a tour the
        // long way round to the opposite equator point (shared
        // eased clock = speed proportional to distance, both
        // arrive together), then escapes
        // outward to the arcs and dissolves into the wave. Runs
        // whenever the propagation wave is on, charging or not;
        // the charging pulse above adds its glow on the same clock.
        if (monocleAnim && precursor > 0 && cyclePos < precursor) {
            float q = cyclePos / (float) precursor;
            float travelQ = Math.min(1f, q / 0.62f);
            float easeTravel = travelQ * travelQ * (3f - 2f * travelQ);
            float escapeQ = Math.max(0f, (q - 0.62f) / 0.38f);
            float easeEscape = 1f - (1f - escapeQ) * (1f - escapeQ);
            float birth = Math.min(1f, q / 0.15f);
            float dissolve = q > 0.8f ? Math.max(0f, 1f - (q - 0.8f) / 0.2f) : 1f;
            float alphaK = birth * dissolve;
            float arcTargetR = Math.max(r + dp(4f), arcBaseR * 0.92f);
            float dotR = r + (arcTargetR - r) * easeEscape;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setShader(null);
            paint.clearShadowLayer();
            float[] pOrigin = new float[2];
            float[] pTarget = new float[2];
            int pCount = precursorOrigins(sweep, pOrigin, pTarget);
            for (int pi = 0; pi < pCount; pi++) {
                float travel = pTarget[pi] - pOrigin[pi];
                float angle = pOrigin[pi] + travel * easeTravel;
                // Fading trail behind the point while it rides the ring.
                if (escapeQ <= 0f && travelQ > 0.03f
                        && Math.abs(travel) > 1f) {
                    float dir = Math.signum(travel);
                    float trail = Math.min(30f, Math.abs(travel))
                            * Math.min(1f, travelQ * 2f);
                    paint.setStrokeWidth(stroke * 0.85f);
                    paint.setColor(Accent.withAlpha(accent,
                            Math.round(110 * alphaK)));
                    drawItemArc(canvas, oval, angle - dir * trail,
                            dir * trail, false, paint);
                }
                double rad = Math.toRadians(angle);
                float px = cx + (float) Math.cos(rad) * dotR;
                float py = cy + (float) Math.sin(rad) * dotR;
                float dotRadius = dp(2.6f - 1.0f * easeEscape);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Accent.withAlpha(accent,
                        Math.round(90 * alphaK)));
                canvas.drawCircle(px, py, dotRadius * 2.1f, paint);
                paint.setColor(Accent.withAlpha(accent,
                        Math.round(235 * alphaK)));
                canvas.drawCircle(px, py, dotRadius, paint);
                paint.setColor(Color.argb(Math.round(255 * alphaK),
                        255, 255, 255));
                canvas.drawCircle(px, py, dotRadius * 0.45f, paint);
                paint.setStyle(Paint.Style.STROKE);
            }
            frame = true;
        }

        } // showRing

        // Percentage above, time below.
        textPaint.setColor(Color.WHITE);
        if (haloIntensity > 0f && (!showIsland || islandAlpha == 0)) {
            textPaint.clearShadowLayer(); if (false) textPaint.setShadowLayer(dp(3f) * haloIntensity, 0, dp(0.7f),
                    Color.argb(Math.round(220 * haloIntensity), 0, 0, 0));
        } else textPaint.clearShadowLayer();
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        applyHalo(textPaint);
        if (showPercent) {
            drawItemText(canvas, batteryLabel, batteryCx, cy + dp(4.5f), textPaint);
        }
        if (showTime) {
            drawItemText(canvas, timeLabel, timeCx, cy + dp(4.5f), textPaint);
        }
        if (showDate) {
            if (dateFrame) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setShader(null);
                paint.setStrokeWidth(dp(1.2f));
                paint.setColor(vivid(dateColor));
                applyHalo(paint);
                tmpRect.set(dateCx - dateW / 2f, cy - dp(9),
                        dateCx + dateW / 2f, cy + dp(9));
                RectF dateFrame = tmpRect;
                canvas.drawRoundRect(dateFrame, dp(5), dp(5), paint);
                paint.clearShadowLayer();
            }
            drawItemText(canvas, dateLabel, dateCx, cy + dp(4.5f), textPaint);
        }
        paint.clearShadowLayer();

        if (showWeekday) {
            textPaint.setColor(Color.WHITE);
        if (haloIntensity > 0f && (!showIsland || islandAlpha == 0)) {
            textPaint.clearShadowLayer(); if (false) textPaint.setShadowLayer(dp(3f) * haloIntensity, 0, dp(0.7f),
                    Color.argb(Math.round(220 * haloIntensity), 0, 0, 0));
        } else textPaint.clearShadowLayer();
            drawItemText(canvas, weekdayLabel, weekdayCx, cy + dp(4.5f), textPaint);
        }
        if (hudText != null && System.currentTimeMillis() < hudUntil) {
            float hudW = dp(118), hudH = dp(40);
            float hudX = cx - hudW / 2f, hudY = cy + r + dp(20);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setAlpha(255);
            paint.setColor(Color.rgb(13, 18, 24));
            tmpRect.set(hudX, hudY, hudX + hudW, hudY + hudH);
            canvas.drawRoundRect(tmpRect, hudH / 2f, hudH / 2f, paint);
            // Contour proportionnel à la valeur (1.8.6) : 0 % aucun
            // contour, 50 % moitié du périmètre, 100 % contour plein.
            float frac = Math.max(0f, Math.min(1f, hudFraction));
            if (frac > 0.001f) {
                Path hudPath = tmpPath;
                hudPath.reset();
                tmpRect.set(hudX, hudY, hudX + hudW, hudY + hudH);
                hudPath.addRoundRect(tmpRect,
                        hudH / 2f, hudH / 2f, Path.Direction.CW);
                android.graphics.PathMeasure measure =
                        new android.graphics.PathMeasure(hudPath, false);
                Path segment = tmpPath2;
                segment.reset();
                measure.getSegment(0f, measure.getLength() * frac,
                        segment, true);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(dp(2));
                paint.setColor(accent);
                canvas.drawPath(segment, paint);
            }
            textPaint.setColor(Color.WHITE);
        if (haloIntensity > 0f && (!showIsland || islandAlpha == 0)) {
            textPaint.clearShadowLayer(); if (false) textPaint.setShadowLayer(dp(3f) * haloIntensity, 0, dp(0.7f),
                    Color.argb(Math.round(220 * haloIntensity), 0, 0, 0));
        } else textPaint.clearShadowLayer();
            textPaint.setAlpha(255);
            textPaint.setTextSize(dp(16));
            textPaint.setTextAlign(Paint.Align.LEFT);
            // Flat accent sun (1.7.23), same family as the Board
            // slider suns, replacing the old ☀ glyph.
            float textW = textPaint.measureText(hudText);
            float sunR = dp(9), gap = dp(8);
            float groupX = cx - (sunR * 2 + gap + textW) / 2f;
            float sunCx = groupX + sunR, sunCy = hudY + hudH / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(dp(2.2f));
            paint.setColor(accent);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                canvas.drawLine(sunCx + (float) Math.cos(a) * dp(6.2f),
                        sunCy + (float) Math.sin(a) * dp(6.2f),
                        sunCx + (float) Math.cos(a) * dp(9f),
                        sunCy + (float) Math.sin(a) * dp(9f), paint);
            }
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(sunCx, sunCy, dp(4.2f), paint);
            drawItemText(canvas, hudText, groupX + sunR * 2 + gap,
                    hudY + hudH / 2f + dp(6), textPaint);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }
        if (showWeather) {
            float wx = centers[8];
            textPaint.setColor(Color.WHITE);
        if (haloIntensity > 0f && (!showIsland || islandAlpha == 0)) {
            textPaint.clearShadowLayer(); if (false) textPaint.setShadowLayer(dp(3f) * haloIntensity, 0, dp(0.7f),
                    Color.argb(Math.round(220 * haloIntensity), 0, 0, 0));
        } else textPaint.clearShadowLayer();
            textPaint.setTextAlign(Paint.Align.RIGHT);
            drawItemText(canvas, weatherTemp, wx + dp(2), cy + dp(4.5f), textPaint);
            drawWeatherIcon(canvas, wx + dp(11), cy, weatherCode, weatherDay);
            textPaint.clearShadowLayer();
        }
        if (showSound) drawSoundIcon(canvas, soundCx, cy);
        if (showMode) {
            if (airplane) drawPlaneIcon(canvas, modeCx, cy);
            else if (dnd) drawMoonIcon(canvas, modeCx, cy);
        }
        if (stickRotated || drifted) canvas.restore();
        // One shared ~60 fps chain while any Monocle animation is
        // active; between cycles a single wake-up is scheduled for
        // the next departure (pulse lead / wave start) so the peak
        // is never missed waiting for the 1 s ticker. Screen off:
        // nothing is scheduled, the ticker drops to 1x/min and the
        // screen-on receiver refreshes (audit economy preserved).
        if (screenInteractive()) {
            if (frame) {
                // Dirty-rect frame (1.9.6): repaint only the
                // capsule strip of the full-screen overlay.
                boolean hudActive = hudText != null
                        && System.currentTimeMillis() < hudUntil;
                if (capsuleDirtyValid && !hudActive) {
                    postInvalidateDelayed(frameDelayMs(),
                            capsuleDirty.left, capsuleDirty.top,
                            capsuleDirty.right, capsuleDirty.bottom);
                } else {
                    postInvalidateDelayed(frameDelayMs());
                }
            } else if (monocleAnim || (showRing && ringAnim && charging)) {
                long period = monocleCycleMs(monocleAnimMs, precursor,
                        pulsePeriodMs);
                long pulseMs = Math.max(200, Math.min(ringAnimMs, period));
                long lead = (showRing && ringAnim && charging)
                        ? Math.min(250, Math.round(pulseMs * 0.12f)) : 0;
                // Next departure: cycle start (points) when the wave
                // is on, else the pulse lead before the wave point.
                long depart = monocleAnim ? 0 : precursor - lead;
                long phase = Math.floorMod(nowMs - depart, period);
                long delay = period - phase + 8;
                long wakeAt = nowMs + delay;
                if (delay > frameDelayMs() && scheduledWakeAtMs != wakeAt) {
                    scheduledWakeAtMs = wakeAt;
                    postInvalidateDelayed(delay);
                }
            }
        }
    }

    private static final float[] RAIN_DX = {-4, 1, 6};

    public void drawWeatherIcon(Canvas canvas, float cx, float cy, int code, boolean day) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        applyHalo(paint);
        boolean clear = code == 0 || code == 1;
        boolean partly = code == 2;
        if (clear || partly) {
            float sx = partly ? cx - dp(4) : cx, sy = partly ? cy - dp(4) : cy;
            if (day) {
                paint.setColor(accent);
                canvas.drawCircle(sx, sy, dp(partly ? 4.5f : 6), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                for (int a = 0; a < 360; a += 45) {
                    double rad = Math.toRadians(a);
                    canvas.drawLine(sx + (float) Math.cos(rad) * dp(7.5f),
                            sy + (float) Math.sin(rad) * dp(7.5f),
                            sx + (float) Math.cos(rad) * dp(10),
                            sy + (float) Math.sin(rad) * dp(10), paint);
                }
                paint.setStyle(Paint.Style.FILL);
            } else {
                // True crescent (no dark disc), so it works on light backgrounds.
                paint.setColor(accent);
                Path crescent = tmpPath;
                crescent.reset();
                crescent.addCircle(sx, sy, dp(partly ? 5 : 6.5f), Path.Direction.CW);
                Path cut = tmpPath2;
                cut.reset();
                cut.addCircle(sx + dp(3.5f), sy - dp(2), dp(partly ? 4.2f : 5.5f), Path.Direction.CW);
                crescent.op(cut, Path.Op.DIFFERENCE);
                canvas.drawPath(crescent, paint);
            }
            if (!partly) return;
        }
        // cloud
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Accent.blend(Color.rgb(148, 163, 184), accent, 0.35f));
        float ccx = partly ? cx + dp(2) : cx, ccy = partly ? cy + dp(3) : cy;
        // Single union path so the halo wraps the cloud, not each bump.
        Path cloud = tmpPath;
        cloud.reset();
        Path bump = tmpPath2;
        bump.reset();
        bump.addCircle(ccx - dp(4), ccy + dp(1), dp(4.5f), Path.Direction.CW);
        cloud.op(bump, Path.Op.UNION);
        bump.reset();
        bump.addCircle(ccx + dp(1), ccy - dp(2), dp(5.5f), Path.Direction.CW);
        cloud.op(bump, Path.Op.UNION);
        bump.reset();
        bump.addCircle(ccx + dp(5), ccy + dp(1), dp(4), Path.Direction.CW);
        cloud.op(bump, Path.Op.UNION);
        bump.reset();
        bump.addRect(ccx - dp(7), ccy, ccx + dp(8), ccy + dp(4.5f), Path.Direction.CW);
        cloud.op(bump, Path.Op.UNION);
        canvas.drawPath(cloud, paint);
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(accent);
            for (float dx : RAIN_DX)
                canvas.drawLine(ccx + dp(dx), ccy + dp(7), ccx + dp(dx - 2), ccy + dp(11), paint);
        } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
            paint.setColor(Accent.blend(Color.WHITE, accent, 0.45f));
            for (float dx : RAIN_DX)
                canvas.drawCircle(ccx + dp(dx), ccy + dp(9), dp(1.4f), paint);
        } else if (code >= 95) {
            paint.setColor(accent);
            android.graphics.Path bolt = tmpPath;
            bolt.reset();
            bolt.moveTo(ccx + dp(2), ccy + dp(5));
            bolt.lineTo(ccx - dp(2), ccy + dp(11));
            bolt.lineTo(ccx + dp(1), ccy + dp(11));
            bolt.lineTo(ccx - dp(1), ccy + dp(15));
            bolt.lineTo(ccx + dp(5), ccy + dp(9));
            bolt.lineTo(ccx + dp(2), ccy + dp(9));
            bolt.close();
            canvas.drawPath(bolt, paint);
        } else if (code == 45 || code == 48) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(Accent.blend(Color.rgb(148, 163, 184), accent, 0.45f));
            canvas.drawLine(ccx - dp(6), ccy + dp(8), ccx + dp(7), ccy + dp(8), paint);
            canvas.drawLine(ccx - dp(4), ccy + dp(11.5f), ccx + dp(5), ccy + dp(11.5f), paint);
        }
        paint.clearShadowLayer();
    }

    /** Half-height of the Monocle background at x: full at the lobes,
     *  gently pinched at the centre (waist), rounded at the ends. */
    private float waistHalf(float x, float cx, float left, float right,
                            float halfH, float corner) {
        float t = (x - cx) / dp(40f);
        float dip = waistOn ? dp(5.5f) * (float) Math.exp(-t * t) : 0f;
        float half = halfH - dip;
        float endDist = Math.min(x - left, right - x);
        if (endDist < corner) {
            float k = Math.max(0f, endDist / Math.max(1f, corner));
            half *= (float) Math.sqrt(Math.max(0f, 1f - (1f - k) * (1f - k)));
        }
        return Math.max(dp(1f), half);
    }

    /** Double-orbit arcs (1.7.11): 2 inner segments + 3 outer, on fine
     *  orbit threads, near-touching. Fill order: inner bottom, inner
     *  top, then outer bottom -> middle -> top. Android level 0..4 is
     *  mapped onto the 5 segments proportionally. */
    // Longueur réduite un peu en haut/bas (1.3.0, Vincent) :
    // demi-balayages resserrés, pointes rentrées.
    private static final float[][] SEGS_SINGLE = {
            {1, 150, 30, 9.5f},
            {1, 180, 0, 9.5f},
            {1, 210, 330, 9.5f}};
    private static final float[][] SEGS_DOUBLE = {
            {0, 152, 28, 15.5f},   // inner bottom
            {0, 208, 332, 15.5f},  // inner top
            {1, 150, 30, 9.5f},// outer bottom
            {1, 180, 0, 9.5f}, // outer middle
            {1, 210, 330, 9.5f}}; // outer top

    private void drawSegments(Canvas canvas, float cx, float cy, float r, boolean left, int level, int low, int mid, int high, boolean gradient, boolean single) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float outerR = r * 0.92f; // a touch smaller (1.7.13)
        // Inner arc keeps clear space from the battery ring whatever
        // its thickness (1.7.12): r here is the outer radius, already
        // offset by thickness/2 in the layout.
        float innerR = Math.max(dp(8f), outerR - dp(4.1f)); // +0.4dp écart (1.1.6)
        int lit = Math.round(Math.max(0, Math.min(4, level)) * (single ? 3f : 5f) / 4f);
        if (arcStyle == 1) {
            drawContinuousArc(canvas, cx, cy, outerR, innerR, left,
                    level, low, mid, high, gradient, single);
            return;
        }
        // Orbit threads.
        paint.setStrokeWidth(dp(0.6f));
        paint.setColor(Color.argb(Math.max(70, inactiveAlpha - 10), 255, 255, 255)); // fil d'orbite
        innerOval.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR);
        outerOval.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR);
        if (left) {
            if (!single) drawItemArc(canvas, innerOval, 128, 104, false, paint);
            drawItemArc(canvas, outerOval, 136, 88, false, paint);
        } else {
            if (!single) drawItemArc(canvas, innerOval, -52, 104, false, paint);
            drawItemArc(canvas, outerOval, -44, 88, false, paint);
        }
        // Segments in fill order: {radius is outer?, centre angle left, centre angle right, half-sweep}
        // Nested same-side (1.7.15): single orbit, 3 segments each,
        // Wi-Fi inside, cellular outside, fill bottom -> top.
        float[][] segs = single ? SEGS_SINGLE : SEGS_DOUBLE;
        // 1.3.3 (Vincent) : les arcs ne réagissaient plus au
        // relief. La repasse couleur de la 1.3.2 recouvrait
        // l'ombre et le liseré dessinés avant elle. Ordre
        // correct, comme l'anneau en un seul trait :
        // 1) silhouette d'ombre décalée vers le bas, en un
        //    seul chemin (aucune accumulation entre segments),
        // 2) couleur sans ombre (recouvre la silhouette, le
        //    croissant d'ombre en dessous subsiste),
        // 3) liseré clair APRÈS la couleur, décalé vers
        //    l'extérieur, donc jamais recouvert.
        float arcRelief = (!showIsland || islandAlpha == 0) ? 0f : reliefScale();
        paint.setStrokeWidth(dp(segmentedStrokeDp()));
        if (arcRelief > 0) {
            float off = reliefShadowOffsetDp(arcRelief);
            android.graphics.Path shadow = new android.graphics.Path();
            for (int i = 0; i < segs.length; i++) {
                boolean outer = segs[i][0] > 0.5f;
                float center = left ? segs[i][1] : segs[i][2];
                float halfSweep = segs[i][3] - 0.4f;
                float rr = outer ? outerR : innerR;
                shadow.addArc(new android.graphics.RectF(
                        cx - rr, cy + dp(off) - rr,
                        cx + rr, cy + dp(off) + rr),
                        center - halfSweep, halfSweep * 2f);
            }
            paint.setColor(Color.argb(reliefShadowAlpha(arcRelief), 0, 0, 0));
            applyArcRelief(paint);
            canvas.drawPath(shadow, paint);
            paint.clearShadowLayer();
        }
        for (int i = 0; i < segs.length; i++) {
            boolean outer = segs[i][0] > 0.5f;
            float center = left ? segs[i][1] : segs[i][2];
            float halfSweep = segs[i][3] - 0.4f;
            paint.setColor(i < lit
                    ? luminous(gradient ? blend3(low, mid, high, (i + 1) / (float) segs.length) : high)
                    : Color.argb(inactiveAlpha, 255, 255, 255));
            drawItemArc(canvas, outer ? outerOval : innerOval,
                    center - halfSweep, halfSweep * 2f, false, paint);
        }
        if (arcRelief > 0) {
            // Filet fin juste hors de l'arc, teinté, alpha bas.
            paint.setColor(reliefHighlightColor(high, arcRelief,
                    52f, 80));
            float rim = dp(segmentedStrokeDp()) / 2f + dp(0.55f);
            rimInner.set(cx - innerR - rim, cy - innerR - rim,
                    cx + innerR + rim, cy + innerR + rim);
            rimOuter.set(cx - outerR - rim, cy - outerR - rim,
                    cx + outerR + rim, cy + outerR + rim);
            paint.setStrokeWidth(dp(0.8f
                    * (1f + 0.25f * Math.max(0f, arcRelief - 1f))));
            for (int i = 0; i < segs.length; i++) {
                if (i >= lit) continue;
                boolean outer = segs[i][0] > 0.5f;
                float center = left ? segs[i][1] : segs[i][2];
                drawItemArc(canvas, outer ? rimOuter : rimInner,
                        center - segs[i][3], segs[i][3] * 2f, false, paint);
            }
            paint.setStrokeWidth(dp(segmentedStrokeDp()));
        }
        paint.clearShadowLayer();
    }

    /** Continuous arc (1.2.13, option A): one arc per signal,
     *  filled length = reception level / 4, progressive gradient
     *  low (bottom) -> mid -> high (top) fixed over the full span,
     *  like the battery ring. Track faint over the full span.
     *  Nested same-side keeps each signal on its own orbit radius
     *  (single=true); otherwise the arc sits midway between the
     *  former inner and outer orbits, same footprint. Outline
     *  mode goes through drawItemArc like the segments. */
    private void drawContinuousArc(Canvas canvas, float cx, float cy,
            float outerR, float innerR, boolean left, int level,
            int low, int mid, int high, boolean gradient,
            boolean single) {
        float radius = single ? outerR : (outerR + innerR) / 2f;
        // Span raccourci un peu en haut/bas (1.3.0) : 88 deg
        // au lieu de 96, pointes rentrées de 4 deg par bout.
        float start = left ? 136f : -44f;
        float span = 88f;
        // Fill bottom -> top: left angles grow 132 -> 228,
        // right angles shrink 48 -> -48.
        float bottom = left ? start : start + span;
        float dir = left ? 1f : -1f;
        outerOval.set(cx - radius, cy - radius, cx + radius, cy + radius);
        float strokeW = dp(continuousStrokeDp()); // = anneau
        // Faint track over the full span.
        paint.setStrokeWidth(strokeW);
        paint.clearShadowLayer();
        paint.setColor(Color.argb(Math.min(155, inactiveAlpha + 35),
                255, 255, 255));
        drawItemArc(canvas, outerOval, start, span, false, paint);
        float fraction = Math.max(0, Math.min(4, level)) / 4f;
        if (fraction <= 0f) { paint.clearShadowLayer(); return; }
        // 1.3.3 (Vincent) : même ordre que les segments et
        // l'anneau : silhouette d'ombre en un seul arc décalé,
        // couleur en pas sans ombre, liseré après la couleur.
        float arcRelief = (!showIsland || islandAlpha == 0)
                ? 0f : reliefScale();
        if (arcRelief > 0) {
            float off = dp(reliefShadowOffsetDp(arcRelief));
            paint.setStrokeWidth(strokeW);
            paint.setColor(Color.argb(reliefShadowAlpha(arcRelief), 0, 0, 0));
            applyArcRelief(paint);
            drawItemArc(canvas, new android.graphics.RectF(
                    cx - radius, cy + off - radius,
                    cx + radius, cy + off + radius),
                    bottom, dir * span * fraction, false, paint);
            paint.clearShadowLayer();
        }
        int steps = 40;
        float stepSpan = span / steps;
        paint.setStrokeWidth(strokeW);
        for (int i = 0; i < steps; i++) {
            float t0 = i / (float) steps;
            if (t0 >= fraction) break;
            float t1 = Math.min(fraction, (i + 1) / (float) steps);
            float midT = (t0 + t1) / 2f;
            paint.setColor(luminous(gradient
                    ? blend3(low, mid, high,
                            gradientCurrentStateOnly ? fraction : midT)
                    : high));
            drawItemArc(canvas, outerOval,
                    bottom + dir * span * t0,
                    dir * (span * (t1 - t0) + stepSpan * 0.35f),
                    false, paint);
        }
        if (arcRelief > 0) {
            paint.setColor(reliefHighlightColor(high, arcRelief,
                    52f, 80));
            float rim = strokeW / 2f + dp(0.55f);
            rimOuter.set(cx - radius - rim, cy - radius - rim,
                    cx + radius + rim, cy + radius + rim);
            paint.setStrokeWidth(dp(0.8f
                    * (1f + 0.25f * Math.max(0f, arcRelief - 1f))));
            drawItemArc(canvas, rimOuter, bottom,
                    dir * span * fraction, false, paint);
            paint.setStrokeWidth(strokeW);
        }
        paint.clearShadowLayer();
    }

    static int blend(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.rgb(
            Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
    static int blend3(int low, int mid, int high, float t) {
        return t < 0.5f ? blend(low, mid, t * 2f) : blend(mid, high, (t - 0.5f) * 2f);
    }

    private Paint iconPaint() {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(dp(1.9f));
        paint.setColor(Color.WHITE);
        applyHalo(paint);
        return paint;
    }

    private void drawSoundIcon(Canvas canvas, float x, float y) {
        Paint p = iconPaint(); // white + readability halo, shadow kept by helper
        SoundIcon.draw(canvas, x, y, dp(7.2f), ringerMode, p, accent);
        p.clearShadowLayer();
    }

    private void drawPlaneIcon(Canvas canvas, float x, float y) {
        Paint p = iconPaint();
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        float s = dp(8);
        Path path = tmpPath;
        path.reset();
        // aircraft seen from above, nose up
        path.moveTo(x, y - s);
        path.lineTo(x + s * 0.22f, y - s * 0.25f);
        path.lineTo(x + s, y + s * 0.35f);
        path.lineTo(x + s, y + s * 0.62f);
        path.lineTo(x + s * 0.22f, y + s * 0.38f);
        path.lineTo(x + s * 0.22f, y + s * 0.72f);
        path.lineTo(x + s * 0.55f, y + s);
        path.lineTo(x + s * 0.55f, y + s * 1.12f);
        path.lineTo(x, y + s * 0.92f);
        path.lineTo(x - s * 0.55f, y + s * 1.12f);
        path.lineTo(x - s * 0.55f, y + s);
        path.lineTo(x - s * 0.22f, y + s * 0.72f);
        path.lineTo(x - s * 0.22f, y + s * 0.38f);
        path.lineTo(x - s, y + s * 0.62f);
        path.lineTo(x - s, y + s * 0.35f);
        path.lineTo(x - s * 0.22f, y - s * 0.25f);
        path.close();
        canvas.drawPath(path, p);
        p.clearShadowLayer();
    }

    private void drawMoonIcon(Canvas canvas, float x, float y) {
        Paint p = iconPaint();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE); // accent detail: small star, like the Board

        float s = dp(7.5f);
        Path path = tmpPath;
        path.reset();
        path.addCircle(x, y, s, Path.Direction.CW);
        Path cut = tmpPath2;
        cut.reset();
        cut.addCircle(x + s * 0.55f, y - s * 0.35f, s * 0.82f, Path.Direction.CW);
        path.op(cut, Path.Op.DIFFERENCE);
        canvas.drawPath(path, p);
        p.setColor(accent);
        canvas.drawCircle(x + s * 0.72f, y - s * 0.72f, dp(1.8f), p);
        p.clearShadowLayer();
    }

    private void drawItemText(android.graphics.Canvas canvas, String text, float x, float y, Paint paint) {
        if (itemOutline && (!showIsland || islandAlpha == 0)) {
            int saved = paint.getColor();
            Paint.Style style = paint.getStyle();
            float sw = paint.getStrokeWidth();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Color.rgb(5, 8, 12));
            canvas.drawText(text, x, y, paint);
            paint.setStyle(style);
            paint.setStrokeWidth(sw);
            paint.setColor(saved);
        }
        canvas.drawText(text, x, y, paint);
    }

    private void drawItemArc(android.graphics.Canvas canvas, android.graphics.RectF oval,
                             float start, float sweep, boolean center, Paint paint) {
        if (itemOutline && (!showIsland || islandAlpha == 0)
                && paint.getStyle() == Paint.Style.STROKE) {
            int saved = paint.getColor(); float sw = paint.getStrokeWidth();
            android.graphics.Shader shader = paint.getShader();
            paint.setShader(null);
            paint.setColor(Color.rgb(5, 8, 12));
            paint.setStrokeWidth(sw + dp(1.0f));
            canvas.drawArc(oval, start, sweep, center, paint);
            paint.setShader(shader);
            paint.setColor(saved); paint.setStrokeWidth(sw);
            canvas.drawArc(oval, start, sweep, center, paint);
            return;
        }
        canvas.drawArc(oval, start, sweep, center, paint);
    }
}
