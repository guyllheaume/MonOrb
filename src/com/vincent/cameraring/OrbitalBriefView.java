package com.vincent.cameraring;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Orbital Board B (1.8.0), from Vincent's sketch: one central orb,
 * avatar seated on top, settings gear at its south pole, 2 satellites
 * on top joined by a vault filament carrying one info at its centre,
 * 4 symmetric satellites below with visual outer filaments and a
 * smiling central filament carrying one info. 9 places in all:
 * 1 orb, 2-3 top satellites, 4-7 bottom satellites (outer right,
 * inner right, inner left, outer left), 8 top filament info,
 * 9 bottom filament info. Fixed symmetrised geometry, proportional
 * to the Board width, angles fixed, diameters bounded by construction.
 *
 * The same scene renderer serves three hosts:
 *  - PLACE_SCENE: the whole scene in one view (settings preview);
 *  - PLACE_BACKGROUND: filaments + propagation mini-arcs only, in a
 *    FLAG_NOT_TOUCHABLE window, purely visual;
 *  - PLACE_0..8: a single planet / filament-info in its own small
 *    overlay window, so touches between planets fall through to the
 *    app below (the old Orbital's invisible rectangle is gone).
 * Window views draw the scene translated by their window origin.
 */
public class OrbitalBriefView extends View {
    public interface Listener {
        void onItem(int id);
        void onBrightness(float fraction);
        /** Tap outside the planet disc / filament pill (window
         *  corners): exterior tap, closes the Board when the
         *  close-outside setting allows it. */
        default void onOutside() {}
    }

    public static final int PLACE_SCENE = -1;
    public static final int PLACE_BACKGROUND = -2;
    public static final int PLACES = 9;

    // Fixed geometry, fractions of the scene width. Scene height is
    // HEIGHT_RATIO x width. Centres of the 9 places, in order.
    public static final float HEIGHT_RATIO = 1.14f;
    private static final float[][] CENTRES = {
            {0.50f, 0.62f}, // 1 orb
            {0.14f, 0.27f}, // 2 top-left satellite
            {0.86f, 0.27f}, // 3 top-right satellite
            {0.88f, 0.62f}, // 4 bottom outer right, aligned with orb
            {0.78f, 0.89f}, // 5 bottom inner right, spread wider
            {0.22f, 0.89f}, // 6 bottom inner left, spread wider
            {0.12f, 0.62f}, // 7 bottom outer left, aligned with orb
            {0.50f, 0.185f}, // 8 top filament info, lowered a touch
            {0.50f, 1.02f}, // 9 bottom filament info
    };
    private static final float ORB_R = 0.19f;
    private static final float SAT_R = 0.105f;
    // Satellites very slightly elliptical (wider than tall); the
    // orb stays round. Content sizing still uses SAT_R.
    private static final float SAT_RX = 1.06f;
    private static final float SAT_RY = 0.94f;
    // Filament-info pills are contained (1.8.1): the bottom one no
    // longer spans the whole gap between the inner satellites, the
    // top one is bounded the same way for coherence.
    private static final float FILIN_W_TOP = 0.30f;
    private static final float FILIN_W_BOTTOM = 0.25f;
    private static final float FILIN_H = 0.082f;

    private static float filinWidth(int place, float w) {
        return (place == 7 ? FILIN_W_TOP : FILIN_W_BOTTOM) * w;
    }

    public static float centreX(int place, float width) {
        return CENTRES[place][0] * width;
    }

    public static float centreY(int place, float width) {
        return CENTRES[place][1] * width;
    }

    public static float orbRadius(float width) { return ORB_R * width; }

    public static float satelliteRadius(float width) { return SAT_R * width; }

    /** Brightness arc radius around the orb (1.9.4): pulled in
     *  from +26dp to +19dp and narrowed to 54°..126° so the arc
     *  ends stay inside the gap between the bottom satellites
     *  instead of passing under them, while the bottom point
     *  still clears the south-pole gear disc (29dp). */
    public static float brightnessRadius(float width, float density) {
        return orbRadius(width) + 19f * density;
    }

    /** Window bounds (scene coordinates) for one place's own overlay
     *  window: planet disc plus a small touch margin; the orb window
     *  also covers the brightness arc below and on the sides. */
    public static RectF placeBounds(int place, float width, float density) {
        float cx = centreX(place, width), cy = centreY(place, width);
        if (place == 0) {
            float arc = brightnessRadius(width, density) + 12f * density;
            return new RectF(cx - arc, cy - orbRadius(width) - 4f * density,
                    cx + arc, cy + arc);
        }
        if (place >= 7) {
            float w = filinWidth(place, width) / 2f + 6f * density;
            float h = FILIN_H * width / 2f + 8f * density;
            return new RectF(cx - w, cy - h, cx + w, cy + h);
        }
        float rx = satelliteRadius(width) * SAT_RX + 4f * density;
        float ry = satelliteRadius(width) * SAT_RY + 4f * density;
        return new RectF(cx - rx, cy - ry, cx + rx, cy + ry);
    }

    private final List<BoardItems.Item> items = new ArrayList<>();
    private Listener listener;
    private boolean interactive = true;
    private boolean showBrightness = true;
    private boolean showNumbers = false;
    private float brightness = 0.5f;
    private float opacity = 1f; // Board opacity setting (briefAlpha)
    private int accent = Accent.DEFAULT;
    private int weatherCode = 3;
    private boolean weatherDay = true;
    private int ringerMode = 2;
    private float propagation = 1f; // 0..1, 1 = settled
    private android.animation.ValueAnimator propagationAnimator;
    private int pressedPlace = -1;
    private boolean draggingBrightness = false;
    private int place = PLACE_SCENE;
    // Reused draw objects (1.9.6): no Paint/Path/RectF allocation
    // per redraw. paint() resets to a clean state each use.
    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path drawPath = new Path();
    private final Path drawPath2 = new Path();
    private final RectF drawRect = new RectF();

    private Paint paint() {
        drawPaint.reset();
        drawPaint.setAntiAlias(true);
        return drawPaint;
    }
    private float sceneWidth = 0f;
    private float originX = 0f, originY = 0f;

    public OrbitalBriefView(Context context) {
        super(context);
        setContentDescription("Board Orbital");
    }

    public void setListener(Listener listener) { this.listener = listener; }
    public void setInteractive(boolean interactive) { this.interactive = interactive; }
    public void setShowBrightness(boolean show) {
        if (showBrightness != show) { showBrightness = show; invalidate(); }
    }
    public void setShowNumbers(boolean show) {
        if (showNumbers != show) { showNumbers = show; invalidate(); }
    }
    public void setBrightness(float fraction) {
        float b = Math.max(0f, Math.min(1f, fraction));
        if (Math.abs(b - brightness) > 0.0005f) {
            brightness = b;
            invalidate();
        }
    }
    public void setAccent(int color) {
        if (accent != color) { accent = color; invalidate(); }
    }
    /** Board opacity applied to the whole Orbital scene (planets,
     *  filament infos, background filaments): internal layer alpha,
     *  so it composes with the window fade animations instead of
     *  fighting them over View alpha. */
    public void setOpacity(float fraction) {
        float o = Math.max(0f, Math.min(1f, fraction));
        if (Math.abs(o - opacity) > 0.001f) { opacity = o; invalidate(); }
    }
    public void setWeather(int code, boolean day) {
        if (weatherCode != code || weatherDay != day) {
            weatherCode = code; weatherDay = day; invalidate();
        }
    }
    public void setRingerMode(int mode) {
        if (ringerMode != mode) { ringerMode = mode; invalidate(); }
    }

    /** Which slice of the scene this view renders, and where its
     *  window sits inside the scene (scene coordinates, px). */
    public void setPlace(int place, float sceneWidthPx, float originXPx, float originYPx) {
        this.place = place;
        this.sceneWidth = sceneWidthPx;
        this.originX = originXPx;
        this.originY = originYPx;
        invalidate();
    }

    public void setItems(List<BoardItems.Item> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        invalidate();
    }

    /** Mini-arcs ripple out from the orb once, then stop. */
    public void startPropagation(long durationMs) {
        stopPropagation();
        propagation = 0f;
        propagationAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        propagationAnimator.setDuration(Math.max(1, durationMs));
        propagationAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        propagationAnimator.addUpdateListener(a -> {
            propagation = (Float) a.getAnimatedValue();
            invalidate();
        });
        propagationAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                propagation = 1f;
                invalidate();
            }
        });
        propagationAnimator.start();
    }

    public void stopPropagation() {
        if (propagationAnimator != null) {
            propagationAnimator.cancel();
            propagationAnimator = null;
        }
        propagation = 1f;
    }

    @Override protected void onDetachedFromWindow() {
        stopPropagation();
        super.onDetachedFromWindow();
    }

    private float width() {
        return sceneWidth > 0 ? sceneWidth : getWidth();
    }

    private BoardItems.Item itemAtPlace(int p) {
        return p >= 0 && p < items.size() ? items.get(p) : null;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = width();
        if (w == 0) return;
        float density = getResources().getDisplayMetrics().density;
        canvas.save();
        if (opacity < 0.999f) {
            canvas.saveLayerAlpha(null, Math.round(255f * opacity));
        }
        canvas.translate(-originX, -originY);
        if (place == PLACE_SCENE || place == PLACE_BACKGROUND) {
            drawFilaments(canvas, w, density);
            drawMiniArcs(canvas, w, density);
        }
        if (place == PLACE_SCENE || place == 0) {
            if (showBrightness) drawBrightnessArc(canvas, w, density);
        }
        if (place == PLACE_SCENE) {
            for (int p = 0; p < PLACES; p++) drawPlace(canvas, p, w, density);
        } else if (place >= 0) {
            drawPlace(canvas, place, w, density);
        }
        canvas.restore();
    }

    private void drawPlace(Canvas canvas, int p, float w, float density) {
        BoardItems.Item item = itemAtPlace(p);
        float cx = centreX(p, w), cy = centreY(p, w);
        if (item == null) {
            // Empty place: nothing drawn, except its number in the
            // settings preview so the empty slot can be located.
            if (showNumbers) drawNumberBadge(canvas, p, cx, cy, w, density);
            return;
        }
        if (p >= 7) {
            drawFilinInfo(canvas, item, p, cx, cy, w, density);
        } else {
            float r = p == 0 ? orbRadius(w) : satelliteRadius(w);
            float scale = pressedPlace == p ? 0.95f : 1f;
            float rx = r * scale * (p == 0 ? 1f : SAT_RX);
            float ry = r * scale * (p == 0 ? 1f : SAT_RY);
            drawRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            RectF body = drawRect;
            Paint paint = paint();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(item.active ? Accent.activeCardBg(accent)
                    : p == 0 ? Color.rgb(20, 30, 42) : Color.rgb(24, 33, 45));
            canvas.drawOval(body, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, density * (p == 0 ? 1.4f : 1f)));
            paint.setColor(item.active || p == 0 ? accent : Color.rgb(70, 88, 108));
            canvas.drawOval(body, paint);
            if (p == 0 && item.id == 1) drawBatteryRing(canvas, item, cx, cy, r, density);
            drawItemContent(canvas, item, cx, cy, r, p == 0, density);
        }
        if (showNumbers) drawNumberBadge(canvas, p, cx, cy, w, density);
    }

    /** Battery orb: progress ring just inside the rim, like the
     *  Monocle ring and the validated mockup. */
    private void drawBatteryRing(Canvas canvas, BoardItems.Item item, float cx, float cy,
                                 float r, float density) {
        int pct = item.batteryPct;
        Paint paint = paint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(2.5f * density, r * 0.055f));
        float rr = r - paint.getStrokeWidth() * 0.9f;
        drawRect.set(cx - rr, cy - rr, cx + rr, cy + rr);
        RectF oval = drawRect;
        paint.setColor(Color.argb(70, 255, 255, 255));
        canvas.drawArc(oval, -90, 360, false, paint);
        paint.setColor(accent);
        canvas.drawArc(oval, -90, Math.max(0, Math.min(100, pct)) * 3.6f, false, paint);
    }

    private void drawNumberBadge(Canvas canvas, int p, float cx, float cy,
                                 float w, float density) {
        float bx, by;
        if (p >= 7) {
            bx = cx - filinWidth(p, w) / 2f;
            by = cy - FILIN_H * w / 2f;
        } else {
            float r = p == 0 ? orbRadius(w) : satelliteRadius(w);
            bx = cx - r * 0.78f;
            by = cy - r * 0.78f;
        }
        float br = Math.max(9f * density, w * 0.028f);
        Paint paint = paint();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(bx, by, br, paint);
        paint.setColor(Accent.onAccent(accent));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setTextSize(br * 1.15f);
        canvas.drawText(String.valueOf(p + 1), bx, by + br * 0.4f, paint);
    }

    /** Curved filament-info pill (Vincent's precision): the pill is
     *  gently bent along the orbit — vault on top, smile below — so
     *  it reads as sitting ON the filament, whose two segments stop
     *  at its mid-height edges without crossing it. */
    private Path filinPillPath(int p, float cx, float cy, float w) {
        float hw = filinWidth(p, w) / 2f;
        float hh = FILIN_H * w / 2f;
        // Bend: centre of the pill pushed along the orbit curvature.
        float bend = hh * 0.55f;
        boolean top = cy < HEIGHT_RATIO * w / 2f;
        float dir = top ? -1f : 1f; // vault centre up, smile centre down
        Path path = drawPath;
        path.reset();
        // Top edge, left -> right, bowed toward dir.
        path.moveTo(cx - hw, cy - hh * 0.72f);
        path.quadTo(cx, cy - hh + dir * bend, cx + hw, cy - hh * 0.72f);
        // Right cap down to mid-height then bottom edge right -> left.
        path.quadTo(cx + hw * 1.04f, cy, cx + hw, cy + hh * 0.72f);
        path.quadTo(cx, cy + hh + dir * bend, cx - hw, cy + hh * 0.72f);
        path.quadTo(cx - hw * 1.04f, cy, cx - hw, cy - hh * 0.72f);
        path.close();
        return path;
    }

    private void drawFilinInfo(Canvas canvas, BoardItems.Item item, int p, float cx, float cy,
                               float w, float density) {
        Paint paint = paint();
        Path pill = filinPillPath(p, cx, cy, w);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(item.active ? Accent.activeCardBg(accent) : Color.rgb(16, 24, 34));
        canvas.drawPath(pill, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, density));
        paint.setColor(item.active ? accent : Color.rgb(70, 88, 108));
        canvas.drawPath(pill, paint);
        // Icon left, value centred-right, shrunk then ellipsised to
        // fit, and clipped to the pill so nothing ever spills out
        // of the curved shape (1.8.1: long RDV text overflowed).
        canvas.save();
        canvas.clipPath(pill);
        float hh = FILIN_H * w / 2f;
        float iconU = hh * 0.52f;
        float textCx = cx + iconU * 0.7f;
        drawIcon(canvas, item, cx - filinWidth(p, w) / 2f + iconU * 1.7f, cy, iconU);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setColor(Color.WHITE);
        String value = BoardItems.filinValue(item);
        float textPx = hh * 0.92f;
        paint.setTextSize(textPx);
        float maxW = filinWidth(p, w) - iconU * 3.4f;
        float tw = paint.measureText(value);
        if (tw > maxW && tw > 0) {
            paint.setTextSize(Math.max(8f * density, textPx * maxW / tw));
        }
        if (paint.measureText(value) > maxW) {
            value = android.text.TextUtils.ellipsize(value, new android.text.TextPaint(paint),
                    maxW, android.text.TextUtils.TruncateAt.END).toString();
        }
        canvas.drawText(value, textCx, cy + paint.getTextSize() * 0.36f, paint);
        canvas.restore();
    }

    /** Filaments: top vault and bottom smile stop at the mid-height
     *  edges of their info pills; outer bottom filaments are visual
     *  only (dashed). Drawn in the non-touchable background window. */
    private void drawFilaments(Canvas canvas, float w, float density) {
        Paint paint = paint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1f, density * 1.1f));
        paint.setColor(Accent.withAlpha(accent, 165));
        float satR = satelliteRadius(w);
        float pillHwTop = filinWidth(7, w) / 2f;
        float pillHwBottom = filinWidth(8, w) / 2f;
        // Top vault: satellite 2 -> pill 8 left edge, pill right edge
        // -> satellite 3. Control points keep the tangent horizontal
        // at the pill mid-height, so the line lands on the orbit.
        if (itemAtPlace(1) != null && itemAtPlace(7) != null) {
            Path left = drawPath;
            left.reset();
            left.moveTo(centreX(1, w) + satR * 0.92f, centreY(1, w) - satR * 0.25f);
            left.quadTo(centreX(7, w) - pillHwTop - w * 0.10f, centreY(7, w),
                    centreX(7, w) - pillHwTop, centreY(7, w));
            canvas.drawPath(left, paint);
        }
        if (itemAtPlace(2) != null && itemAtPlace(7) != null) {
            Path right = drawPath2;
            right.reset();
            right.moveTo(centreX(7, w) + pillHwTop, centreY(7, w));
            right.quadTo(centreX(7, w) + pillHwTop + w * 0.10f, centreY(7, w),
                    centreX(2, w) - satR * 0.92f, centreY(2, w) - satR * 0.25f);
            canvas.drawPath(right, paint);
        }
        // Bottom smile: inner satellite 6 -> pill 9 -> inner 5.
        if (itemAtPlace(5) != null && itemAtPlace(8) != null) {
            Path left = drawPath;
            left.reset();
            left.moveTo(centreX(5, w) + satR * 0.85f, centreY(5, w) + satR * 0.35f);
            left.quadTo(centreX(8, w) - pillHwBottom - w * 0.08f, centreY(8, w),
                    centreX(8, w) - pillHwBottom, centreY(8, w));
            canvas.drawPath(left, paint);
        }
        if (itemAtPlace(4) != null && itemAtPlace(8) != null) {
            Path right = drawPath2;
            right.reset();
            right.moveTo(centreX(8, w) + pillHwBottom, centreY(8, w));
            right.quadTo(centreX(8, w) + pillHwBottom + w * 0.08f, centreY(8, w),
                    centreX(4, w) - satR * 0.85f, centreY(4, w) + satR * 0.35f);
            canvas.drawPath(right, paint);
        }
        // Empty filament place: one simple continuous liaison
        // between the satellites, through the empty place centre.
        if (itemAtPlace(7) == null && itemAtPlace(1) != null && itemAtPlace(2) != null) {
            Path vault = drawPath;
            vault.reset();
            vault.moveTo(centreX(1, w) + satR * 0.92f, centreY(1, w) - satR * 0.25f);
            vault.quadTo(centreX(7, w), centreY(7, w) - w * 0.03f,
                    centreX(2, w) - satR * 0.92f, centreY(2, w) - satR * 0.25f);
            canvas.drawPath(vault, paint);
        }
        if (itemAtPlace(8) == null && itemAtPlace(5) != null && itemAtPlace(4) != null) {
            Path smile = drawPath2;
            smile.reset();
            smile.moveTo(centreX(5, w) + satR * 0.85f, centreY(5, w) + satR * 0.35f);
            smile.quadTo(centreX(8, w), centreY(8, w) + w * 0.03f,
                    centreX(4, w) - satR * 0.85f, centreY(4, w) + satR * 0.35f);
            canvas.drawPath(smile, paint);
        }
        // Outer visual filaments, dashed: 7 -> 6 and 4 -> 5.
        paint.setColor(Accent.withAlpha(accent, 110));
        paint.setPathEffect(new android.graphics.DashPathEffect(
                new float[]{5f * density, 5f * density}, 0));
        if (itemAtPlace(6) != null && itemAtPlace(5) != null) {
            canvas.drawLine(centreX(6, w) + satR * 0.45f, centreY(6, w) + satR * 0.85f,
                    centreX(5, w) - satR * 0.55f, centreY(5, w) - satR * 0.75f, paint);
        }
        if (itemAtPlace(3) != null && itemAtPlace(4) != null) {
            canvas.drawLine(centreX(3, w) - satR * 0.45f, centreY(3, w) + satR * 0.85f,
                    centreX(4, w) + satR * 0.55f, centreY(4, w) - satR * 0.75f, paint);
        }
        paint.setPathEffect(null);
    }

    /** Concentric mini-arcs around the orb: discreet when settled,
     *  rippling outward during the opening propagation. */
    private void drawMiniArcs(Canvas canvas, float w, float density) {
        float cx = centreX(0, w), cy = centreY(0, w);
        float pr = orbRadius(w);
        Paint paint = paint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < 3; k++) {
            float base = pr + w * (0.055f + 0.075f * k);
            float waveAt = 0.18f + 0.3f * k;
            float wave = propagation >= 1f ? 0f
                    : Math.max(0f, 1f - Math.abs(propagation - waveAt) / 0.24f);
            int alpha = Math.round(30 + 130 * wave);
            paint.setColor(Accent.withAlpha(accent, Math.min(185, alpha)));
            paint.setStrokeWidth(Math.max(1f, density * (1.1f - 0.2f * k)));
            float r = base + wave * 6f * density;
            drawRect.set(cx - r, cy - r, cx + r, cy + r);
            RectF oval = drawRect;
            // Two parenthesis arcs, top and bottom left free for the
            // avatar, the gear and the filament infos.
            canvas.drawArc(oval, -58, 116, false, paint);
            canvas.drawArc(oval, 122, 116, false, paint);
        }
    }

    /** Brightness slider as an arc under the orb, sun glyphs at the
     *  ends, thumb riding the arc clear of the south-pole gear. */
    private void drawBrightnessArc(Canvas canvas, float w, float density) {
        float cx = centreX(0, w), cy = centreY(0, w);
        float r = brightnessRadius(w, density);
        Paint paint = paint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(4f * density);
        drawRect.set(cx - r, cy - r, cx + r, cy + r);
            RectF oval = drawRect;
        paint.setColor(Color.rgb(51, 65, 80));
        canvas.drawArc(oval, 54, 72, false, paint);
        float thumbDeg = 126f - brightness * 72f;
        paint.setColor(accent);
        // Filled part = path travelled from the minimum (left, 126°)
        // toward the maximum (right, 54°).
        canvas.drawArc(oval, thumbDeg, Math.max(0f, 126f - thumbDeg), false, paint);
        double rad = Math.toRadians(thumbDeg);
        float tx = cx + (float) Math.cos(rad) * r;
        float ty = cy + (float) Math.sin(rad) * r;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent);
        canvas.drawCircle(tx, ty, 7f * density, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(tx, ty, 4.6f * density, paint);
        BoardItems.IconState sunState = new BoardItems.IconState();
        sunState.accent = accent;
        BoardItems.drawIcon(canvas, new BoardItems.Item(11, "", "", ""),
                cx + (float) Math.cos(Math.toRadians(132)) * r,
                cy + (float) Math.sin(Math.toRadians(132)) * r,
                5f * density, BoardItems.Style.ORBITAL, sunState);
        BoardItems.drawIcon(canvas, new BoardItems.Item(12, "", "", ""),
                cx + (float) Math.cos(Math.toRadians(48)) * r,
                cy + (float) Math.sin(Math.toRadians(48)) * r,
                6.5f * density, BoardItems.Style.ORBITAL, sunState);
    }

    private void drawItemContent(Canvas canvas, BoardItems.Item item, float cx, float cy,
                                 float r, boolean centre, float density) {
        Paint paint = paint();
        paint.setTextAlign(Paint.Align.CENTER);
        float iconR = r * (centre ? 0.20f : 0.24f);
        float iconY = cy - r * (centre ? 0.48f : 0.44f);
        drawIcon(canvas, item, cx, iconY, iconR);
        // Value, shrunk to fit the bubble instead of truncating.
        float valuePx = r * (centre ? 0.46f : 0.42f);
        paint.setFakeBoldText(true);
        paint.setColor(Color.WHITE);
        String value = item.value == null ? "" : item.value;
        paint.setTextSize(valuePx);
        float maxW = r * 1.72f;
        float tw = paint.measureText(value);
        if (tw > maxW && tw > 0) paint.setTextSize(Math.max(8f * density, valuePx * maxW / tw));
        canvas.drawText(value, cx, cy + r * (centre ? 0.18f : 0.22f), paint);
        // Names always shown (BoardItems.SHOW_LABELS, 1.7.14).
        if (BoardItems.SHOW_LABELS && item.label != null && !item.label.isEmpty()) {
            paint.setFakeBoldText(centre);
            paint.setColor(Color.rgb(165, 175, 188));
            float labelPx = r * (centre ? 0.17f : 0.24f);
            paint.setTextSize(labelPx);
            String label = centre ? item.label.toUpperCase(L.locale())
                    : item.label;
            float lw = paint.measureText(label);
            if (lw > maxW && lw > 0) {
                paint.setTextSize(Math.max(7f * density, labelPx * maxW / lw));
            }
            canvas.drawText(label, cx, cy + r * (centre ? 0.48f : 0.62f), paint);
        }
        if (centre && item.detail != null && !item.detail.isEmpty()
                && !item.detail.equals(item.label)) {
            paint.setFakeBoldText(false);
            paint.setColor(accent);
            float detailPx = r * 0.16f;
            paint.setTextSize(detailPx);
            float dw = paint.measureText(item.detail);
            if (dw > maxW && dw > 0) {
                paint.setTextSize(Math.max(7f * density, detailPx * maxW / dw));
            }
            canvas.drawText(item.detail, cx, cy + r * 0.72f, paint);
        }
    }

    /** Planet/filament icon: shared BoardItems drawing, Orbital
     *  geometry, live state from this view's fields. */
    private void drawIcon(Canvas canvas, BoardItems.Item item, float cx,
                          float cy, float u) {
        BoardItems.IconState state = new BoardItems.IconState();
        state.accent = accent;
        state.ringerMode = ringerMode;
        state.weatherDay = weatherDay;
        state.weatherCode = weatherCode;
        state.batteryPct = item.batteryPct;
        state.density = getResources().getDisplayMetrics().density;
        BoardItems.drawIcon(canvas, item, cx, cy, u,
                BoardItems.Style.ORBITAL, state);
    }

    /** Place hit in scene coordinates, or -1. Only this view's own
     *  place is hittable in window mode; the preview scene is inert. */
    private int placeAt(float x, float y) {
        float w = width();
        if (place < 0 || itemAtPlace(place) == null) return -1;
        float cx = centreX(place, w), cy = centreY(place, w);
        if (place >= 7) {
            return Math.abs(x - cx) <= filinWidth(place, w) / 2f + 6f
                    && Math.abs(y - cy) <= FILIN_H * w / 2f + 8f ? place : -1;
        }
        if (place == 0) {
            return Math.hypot(x - cx, y - cy) <= orbRadius(w) ? place : -1;
        }
        float rx = satelliteRadius(w) * SAT_RX * 1.12f;
        float ry = satelliteRadius(w) * SAT_RY * 1.12f;
        double ex = (x - cx) / rx, ey = (y - cy) / ry;
        return ex * ex + ey * ey <= 1.0 ? place : -1;
    }

    private boolean onBrightnessArc(float x, float y) {
        if (!showBrightness || place != 0) return false;
        float density = getResources().getDisplayMetrics().density;
        float w = width();
        float cx = centreX(0, w), cy = centreY(0, w);
        float dist = (float) Math.hypot(x - cx, y - cy);
        float r = brightnessRadius(w, density);
        if (Math.abs(dist - r) > 20f * density) return false;
        double deg = Math.toDegrees(Math.atan2(y - cy, x - cx));
        return deg >= 46 && deg <= 134;
    }

    private float brightnessFromTouch(float x, float y) {
        float w = width();
        double deg = Math.toDegrees(Math.atan2(y - centreY(0, w), x - centreX(0, w)));
        deg = Math.max(54, Math.min(126, deg));
        return (float) ((126 - deg) / 72.0);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!interactive || listener == null || place < 0) return false;
        float x = event.getX() + originX;
        float y = event.getY() + originY;
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                if (onBrightnessArc(x, y)) {
                    draggingBrightness = true;
                    brightness = brightnessFromTouch(x, y);
                    listener.onBrightness(brightness);
                    invalidate();
                    return true;
                }
                pressedPlace = placeAt(x, y);
                invalidate();
                if (pressedPlace < 0) {
                    // Exterior tap in a window corner: same as tapping
                    // the scrim behind the planets.
                    listener.onOutside();
                    return true;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingBrightness) {
                    brightness = brightnessFromTouch(x, y);
                    listener.onBrightness(brightness);
                    invalidate();
                    return true;
                }
                return pressedPlace >= 0;
            case MotionEvent.ACTION_UP:
                if (draggingBrightness) {
                    draggingBrightness = false;
                    return true;
                }
                int hit = placeAt(x, y);
                int pressed = pressedPlace;
                pressedPlace = -1;
                invalidate();
                BoardItems.Item item = itemAtPlace(place);
                if (hit >= 0 && hit == pressed && item != null) listener.onItem(item.id);
                return pressed >= 0;
            case MotionEvent.ACTION_CANCEL:
                draggingBrightness = false;
                pressedPlace = -1;
                invalidate();
                return true;
            default:
                return false;
        }
    }
}
