package com.vincent.cameraring;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** MonOrb orb avatar (C2 Épuré, 1.9.5): no character, just the
 *  dark orb, the title monocle's iris-ring at its centre, the
 *  lightened signature double-orbit arcs on both sides and one
 *  fine elliptical orbit in perspective. Two luminous points
 *  travel that orbit in opposite directions (1.9.8, Monocle
 *  principle): they are born behind the orb, travel right and
 *  left to opposite ends, then leave as a wave toward the arcs. The controller
 *  owns the cadence (30/45/60 fps setting) and stops it with
 *  the Board. Shared by the Board overlay and the settings
 *  preview (static there, points parked on the orbit). */
public class OrbAvatarView extends View {
    // Visible height above the Board edge, as a fraction of width.
    // The composition (arcs + inclined orbit) is wider than tall.
    private static final float VISIBLE_RATIO = 0.88f;
    // Transparent margins so the orbit, its point and the soft
    // shadow never clip against the window edges.
    static final float TOP_INSET_DP = 5f;
    static final float SIDE_INSET_DP = 7f;
    // Levitation gap (1.9.6, Vincent): the orb floats a few dp
    // above the Board edge / central orb instead of resting on
    // it; the controller adds a slow up/down drift inside this
    // margin, so it never touches down.
    static final float FLOAT_GAP_DP = 5f;

    /** One-time migration to the 1.6.0 click actions, kept intact:
     *  old 0 Ouvrir Muse -> 1 Appli au choix pre-filled with Muse
     *  when present, else 0 Appli d'assistant; old 1 assistant -> 0;
     *  animation (2) and none (3) keep their numbers. The 1.6.0
     *  character choice is cleaned up; position, size, animation
     *  and chosen app are untouched. */
    static void migrateClickAction(Context ctx, SharedPreferences prefs) {
        SharedPreferences.Editor edit = null;
        if (prefs.contains("avatarCharacter")) {
            edit = prefs.edit().remove("avatarCharacter");
        }
        if (!Prefs.boolValue(prefs, "avatarClickV16", false)) {
            if (edit == null) edit = prefs.edit();
            edit.putBoolean("avatarClickV16", true);
            if (prefs.contains("avatarClick")) {
                int old = Prefs.intValue(prefs, "avatarClick", 0);
                if (old == 0) {
                    boolean musePresent = false;
                    try {
                        musePresent = ctx.getPackageManager()
                                .getLaunchIntentForPackage("com.facebook.aura") != null;
                    } catch (Exception ignored) {}
                    if (musePresent) {
                        edit.putInt("avatarClick", 1).putString("avatarApp", "com.facebook.aura");
                    } else {
                        edit.putInt("avatarClick", 0);
                    }
                } else if (old == 1) {
                    edit.putInt("avatarClick", 0);
                }
            }
        }
        if (edit != null) edit.apply();
    }

    static int topInsetPx(float density) {
        return Math.round(TOP_INSET_DP * density);
    }

    static int sideInsetPx(float density) {
        return Math.round(SIDE_INSET_DP * density);
    }

    /** Full window width: side margins + avatar width. */
    static int windowWidth(int avatarWidthPx, float density) {
        return avatarWidthPx + 2 * sideInsetPx(density);
    }

    /** Full window height: headroom + visible part + float gap.
     *  The gap sits below the contact shadow, so placing the
     *  window bottom on the Board edge leaves the orb hovering. */
    static int windowHeight(int widthPx, float density) {
        return visibleHeight(widthPx) + topInsetPx(density)
                + Math.round(FLOAT_GAP_DP * density);
    }

    /** Height visible above the Board edge for a given avatar width (px). */
    static int visibleHeight(int widthPx) {
        return Math.round(widthPx * VISIBLE_RATIO);
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path orbitPath = new Path();
    private final RectF tmpRect = new RectF();
    private final RectF irisBox = new RectF();
    // Cached orb gradient (conso 1.9.6): rebuilt only when the
    // geometry changes, not allocated every animation frame.
    private RadialGradient orbGradient;
    private float gradientCx = Float.NaN, gradientCy = Float.NaN;
    private float gradientR = Float.NaN;
    private int accent = Accent.DEFAULT;
    private boolean accentSet = false;

    void setAccent(int color) {
        if (!accentSet || color != accent) {
            accent = color;
            accentSet = true;
            invalidate();
        }
    }
    // Monocle-principle cycle (Vincent, 21 déc.): the two points
    // are born behind the orb (back centre of the orbit), one
    // travels right, the other left along the drawn orbit, and
    // when they reach opposite ends (right/left extremes) they
    // leave as a wave toward the signature arcs, which light
    // up slightly. travel 0..1 = back centre -> extremes;
    // wave 0..1 = propagation to the arcs, -1 at rest.
    private float travel = 0.55f;
    private float wave = -1f;
    private float pointAlpha = 1f;
    // Levitation offset in px, <= 0 (up). Applied to the orb
    // composition only, never to the ground shadow: the shadow
    // stays on the Board edge and shrinks/lightens as the orb
    // rises, grows/darkens as it comes back down (Vincent).
    private float levitationPx = 0f;
    private float levitationMaxPx = 1f;

    void setLevitation(float px, float maxPx) {
        float v = Math.min(0f, px);
        float m = Math.max(1f, maxPx);
        if (Math.abs(v - levitationPx) > 0.05f
                || Math.abs(m - levitationMaxPx) > 0.05f) {
            levitationPx = v;
            levitationMaxPx = m;
            invalidate();
        }
    }
    // Click feedback: 0 idle, 1 full flare (iris glow + point halo).
    private float flare = 0f;

    public OrbAvatarView(Context ctx) {
        super(ctx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        // Hardware layer (conso 1.9.6): the contact shadow is a
        // plain oval, no Paint shadow layer, so nothing forces
        // software rendering of the whole orb every frame.
        setContentDescription(L.t("Orbe MonOrb"));
    }

    /** Cycle update from the controller's cadenced loop, timed
     *  on the Monocle's own speeds (precursor travel + wave
     *  propagation + rest). One invalidate per frame. */
    void setOrbCycle(float travel, float wave, float pointAlpha) {
        float t = Math.max(0f, Math.min(1f, travel));
        float a = Math.max(0f, Math.min(1f, pointAlpha));
        if (Math.abs(t - this.travel) > 0.0005f
                || Math.abs(wave - this.wave) > 0.0005f
                || Math.abs(a - this.pointAlpha) > 0.01f) {
            this.travel = t;
            this.wave = wave;
            this.pointAlpha = a;
            invalidate();
        }
    }

    void setFlare(float value) {
        float v = Math.max(0f, Math.min(1f, value));
        if (Math.abs(v - flare) > 0.01f) {
            flare = v;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        float inset = topInsetPx(density);
        float side = sideInsetPx(density);
        float rw = Math.max(1f, w - 2 * side); // composition width
        float cx = w / 2f;
        float cy = inset + 0.455f * rw + levitationPx; // orb centre
        float edgeY = inset + visibleHeight(Math.round(rw));
        if (!accentSet) {
            accent = Accent.color(Prefs.get(getContext()));
            accentSet = true;
        }

        // Ground shadow: fixed on the Board edge (it does NOT
        // follow the levitation), smaller and lighter when the
        // orb is high, larger and denser when it descends.
        float lift = Math.max(0f, Math.min(1f,
                -levitationPx / levitationMaxPx));
        float shadowHalfW = (0.30f - 0.075f * lift) * rw;
        float shadowHalfH = (0.034f - 0.010f * lift) * rw;
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.clearShadowLayer();
        fill.setColor(Color.argb(Math.round(78 - 38 * lift), 0, 0, 0));
        tmpRect.set(cx - shadowHalfW, edgeY - shadowHalfH,
                cx + shadowHalfW, edgeY + shadowHalfH * 0.35f);
        canvas.drawOval(tmpRect, fill);

        // Elliptical orbit geometry (perspective, inclined -16°).
        float orbitRx = 0.465f * rw;
        float orbitRy = 0.155f * rw;
        double tilt = Math.toRadians(-16.0);
        double cosT = Math.cos(tilt);
        double sinT = Math.sin(tilt);

        // Back half of the orbit, behind the orb, plus each point
        // when it travels that half (then partly occluded). The
        // two points run in opposite directions from behind
        // the orb toward the opposite ends.
        drawOrbitHalf(canvas, cx, cy, orbitRx, orbitRy, cosT, sinT,
                true, accent, density);
        // Born behind the orb (phase 0.75 = back centre), A
        // travels right to phase 1.0, B left to phase 0.5:
        // opposite ends of the orbit, facing the arcs.
        float phaseA = 0.75f + 0.25f * travel;
        float phaseB = 0.75f - 0.25f * travel;
        boolean pointAFront = Math.sin(phaseA * 2 * Math.PI) >= 0;
        boolean pointBFront = Math.sin(phaseB * 2 * Math.PI) >= 0;
        // Halos always behind the orb (1.9.6): drawn in front,
        // their translucent accent washed the dark side of the
        // orb lighter as a satellite passed. The solid cores
        // still travel in front on the front half.
        drawOrbitPointHalo(canvas, cx, cy, orbitRx, orbitRy,
                cosT, sinT, accent, rw, phaseA);
        drawOrbitPointHalo(canvas, cx, cy, orbitRx, orbitRy,
                cosT, sinT, accent, rw, phaseB);
        if (!pointAFront) {
            drawOrbitPointCore(canvas, cx, cy, orbitRx, orbitRy,
                    cosT, sinT, accent, rw, phaseA);
        }
        if (!pointBFront) {
            drawOrbitPointCore(canvas, cx, cy, orbitRx, orbitRy,
                    cosT, sinT, accent, rw, phaseB);
        }

        // Signature double-orbit arcs, lightened (C2): inner orbit
        // 2 segments over 124°, outer 3 over 140°, 9° between
        // segments of the same orbit, fine thread behind each —
        // the title monocle's geometry, softened in alpha so the
        // orb stays the subject.
        drawSignatureArcs(canvas, cx, cy, rw, true, accent, wave);
        drawSignatureArcs(canvas, cx, cy, rw, false, accent, wave);
        if (wave >= 0f) {
            drawEquatorWave(canvas, cx, cy, rw, accent, wave);
        }

        // Dark orb, contrasted (Vincent, 21 déc.): deep gradient
        // with a defined rim, so it reads on light and dark
        // wallpapers alike instead of melting into them.
        float orbR = 0.285f * rw;
        float gradCx = cx - 0.10f * rw, gradCy = cy - 0.13f * rw;
        float gradR = orbR * 1.55f;
        if (orbGradient == null
                || Math.abs(gradCx - gradientCx) > 0.5f
                || Math.abs(gradCy - gradientCy) > 0.5f
                || Math.abs(gradR - gradientR) > 0.5f) {
            gradientCx = gradCx; gradientCy = gradCy; gradientR = gradR;
            orbGradient = new RadialGradient(gradCx, gradCy, gradR,
                    new int[]{Color.rgb(38, 54, 72), Color.rgb(16, 26, 38),
                            Color.rgb(5, 10, 16)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        }
        // Paint alpha multiplies the shader: the satellite halo
        // just set fill to a translucent accent, so without this
        // reset the whole orb turned grey/translucent whenever
        // the point travelled the front half (Vincent, vidéo).
        fill.setAlpha(255);
        fill.setShader(orbGradient);
        canvas.drawCircle(cx, cy, orbR, fill);
        fill.setShader(null);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(Color.argb(190, 96, 120, 145));
        stroke.setStrokeWidth(Math.max(1f, 0.008f * rw));
        canvas.drawCircle(cx, cy, orbR - stroke.getStrokeWidth() / 2f,
                stroke);

        // Iris-ring from the app title, centred on the orb
        // (recentred 1.9.6, Vincent): accent arc over 300°, the
        // missing 60° in a darkened slate that stays distinct
        // from both the accent and the orb, cyan pupil over a
        // near-black iris disc with its own rim.
        float irisCx = cx;
        float irisCy = cy;
        float irisR = 0.128f * rw;
        fill.setColor(Color.rgb(2, 7, 12));
        canvas.drawCircle(irisCx, irisCy, irisR * 0.86f, fill);
        stroke.setColor(Color.argb(170, 70, 95, 120));
        stroke.setStrokeWidth(Math.max(1f, 0.007f * rw));
        canvas.drawCircle(irisCx, irisCy, irisR * 0.86f, stroke);
        if (flare > 0.01f) {
            fill.setColor(Accent.withAlpha(accent,
                    Math.round(46 * flare)));
            canvas.drawCircle(irisCx, irisCy,
                    irisR * (1.15f + 0.35f * flare), fill);
        }
        irisBox.set(irisCx - irisR, irisCy - irisR,
                irisCx + irisR, irisCy + irisR);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(Math.max(2f, 0.040f * rw));
        stroke.setColor(Color.rgb(52, 72, 94)); // le manque, contrasté
        canvas.drawArc(irisBox, 210, 60, false, stroke);
        stroke.setColor(accent);
        canvas.drawArc(irisBox, -90, 300, false, stroke);
        fill.setColor(Color.rgb(45, 180, 220));
        canvas.drawCircle(irisCx, irisCy, 0.052f * rw, fill);
        fill.setColor(Color.rgb(2, 7, 12));
        canvas.drawCircle(irisCx, irisCy, 0.023f * rw, fill);
        fill.setColor(Color.WHITE);
        canvas.drawCircle(irisCx + 0.030f * rw, irisCy - 0.034f * rw,
                0.015f * rw, fill);

        // Front half of the orbit, over the orb's lower rim, plus
        // each travelling point when it is on this half.
        drawOrbitHalf(canvas, cx, cy, orbitRx, orbitRy, cosT, sinT,
                false, accent, density);
        if (pointAFront) {
            drawOrbitPointCore(canvas, cx, cy, orbitRx, orbitRy,
                    cosT, sinT, accent, rw, phaseA);
        }
        if (pointBFront) {
            drawOrbitPointCore(canvas, cx, cy, orbitRx, orbitRy,
                    cosT, sinT, accent, rw, phaseB);
        }
    }

    /** One half of the inclined ellipse: back (sin < 0, drawn
     *  before the orb) or front (sin >= 0, drawn after it), as a
     *  short polyline — cheap at avatar size, no allocation. */
    private void drawOrbitHalf(Canvas canvas, float cx, float cy,
                               float rx, float ry, double cosT,
                               double sinT, boolean back, int accent,
                               float density) {
        orbitPath.reset();
        int steps = 36;
        for (int i = 0; i <= steps; i++) {
            double a = (back ? Math.PI : 0) + Math.PI * i / steps;
            float x = cx + (float) (rx * Math.cos(a) * cosT
                    - ry * Math.sin(a) * sinT);
            float y = cy + (float) (rx * Math.cos(a) * sinT
                    + ry * Math.sin(a) * cosT);
            if (i == 0) orbitPath.moveTo(x, y);
            else orbitPath.lineTo(x, y);
        }
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(Math.max(1f, 0.9f * density));
        stroke.setColor(Accent.withAlpha(accent, back ? 120 : 185));
        canvas.drawPath(orbitPath, stroke);
    }

    private final float[] pointXY = new float[2];

    private float[] pointXY(float cx, float cy, float rx, float ry,
                            double cosT, double sinT, float phase) {
        double a = phase * 2 * Math.PI;
        pointXY[0] = cx + (float) (rx * Math.cos(a) * cosT
                - ry * Math.sin(a) * sinT);
        pointXY[1] = cy + (float) (rx * Math.cos(a) * sinT
                + ry * Math.sin(a) * cosT);
        return pointXY;
    }

    /** Halo only, always drawn behind the orb so the dark side
     *  never lightens as the satellite passes in front. */
    private void drawOrbitPointHalo(Canvas canvas, float cx, float cy,
                                    float rx, float ry, double cosT,
                                    double sinT, int accent, float rw,
                                    float phase) {
        float[] xy = pointXY(cx, cy, rx, ry, cosT, sinT, phase);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.setColor(Accent.withAlpha(accent,
                Math.round((70 + 90 * flare) * pointAlpha)));
        canvas.drawCircle(xy[0], xy[1],
                (0.030f + 0.018f * flare) * rw, fill);
    }

    /** Solid core + white centre: in front on the front half,
     *  occluded by the orb on the back half. */
    private void drawOrbitPointCore(Canvas canvas, float cx, float cy,
                                    float rx, float ry, double cosT,
                                    double sinT, int accent, float rw,
                                    float phase) {
        float[] xy = pointXY(cx, cy, rx, ry, cosT, sinT, phase);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.setColor(Accent.withAlpha(accent,
                Math.round(255 * pointAlpha)));
        canvas.drawCircle(xy[0], xy[1], 0.017f * rw, fill);
        fill.setColor(Color.argb(Math.round(255 * pointAlpha),
                255, 255, 255));
        canvas.drawCircle(xy[0], xy[1], 0.007f * rw, fill);
    }

    /** Expanding wavefronts from both equator ends toward the
     *  signature arcs: two side arcs growing from the orb rim
     *  out to the outer signature orbit, fading as they arrive,
     *  with a fainter echo behind the main front. Drawn before
     *  the orb, so the dark disc never lightens. */
    private void drawEquatorWave(Canvas canvas, float cx, float cy,
                                 float rw, int accent, float wave) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        for (int echo = 1; echo >= 0; echo--) {
            float p = wave - echo * 0.22f;
            if (p <= 0f || p >= 1f) continue;
            float eased = 1f - (1f - p) * (1f - p);
            float rad = (0.295f + 0.125f * eased) * rw;
            float span = 84f + 44f * eased;
            int alpha = Math.round((echo == 0 ? 205f : 95f)
                    * (1f - p) * Math.min(1f, p * 6f));
            if (alpha <= 0) continue;
            stroke.setStrokeWidth(Math.max(1.2f,
                    (0.020f - 0.008f * p) * rw));
            stroke.setColor(Accent.withAlpha(accent, alpha));
            tmpRect.set(cx - rad, cy - rad, cx + rad, cy + rad);
            canvas.drawArc(tmpRect, -span / 2f, span, false, stroke);
            canvas.drawArc(tmpRect, 180f - span / 2f, span,
                    false, stroke);
        }
    }

    private void drawSignatureArcs(Canvas canvas, float cx, float cy,
                                   float rw, boolean left, int accent,
                                   float wave) {
        float base = left ? 180f : 0f;
        float[] radii = {0.345f * rw, 0.400f * rw};
        int[] counts = {2, 3};
        float[] openings = {124f, 140f};
        float gap = 9f;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        for (int orbit = 0; orbit < 2; orbit++) {
            float rad = radii[orbit];
            tmpRect.set(cx - rad, cy - rad, cx + rad, cy + rad);
            RectF oval = tmpRect;
            // Fine orbit thread behind the segments, very light.
            stroke.setStrokeWidth(Math.max(1f, 0.006f * rw));
            stroke.setColor(Accent.withAlpha(accent, 70));
            canvas.drawArc(oval, base - openings[orbit] / 2f,
                    openings[orbit], false, stroke);
            float span = (openings[orbit] - (counts[orbit] - 1) * gap)
                    / counts[orbit];
            stroke.setStrokeWidth(Math.max(1.5f, 0.017f * rw));
            // The equator wave lights the arcs as it reaches
            // them (second half of its travel), then settles.
            int baseAlpha = orbit == 0 ? 165 : 130;
            if (wave > 0.45f) {
                float glow = (float) Math.sin(
                        Math.PI * (wave - 0.45f) / 0.55f);
                baseAlpha += Math.round(75f * glow);
            }
            stroke.setColor(Accent.withAlpha(accent,
                    Math.min(255, baseAlpha)));
            for (int i = 0; i < counts[orbit]; i++) {
                float start = base - openings[orbit] / 2f
                        + i * (span + gap);
                canvas.drawArc(oval, start, span, false, stroke);
            }
        }
    }
}
