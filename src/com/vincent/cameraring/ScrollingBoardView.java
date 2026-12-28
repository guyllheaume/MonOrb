package com.vincent.cameraring;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

/** Défilant Board prototype (1.2.0), Vincent's sketch option A:
 *  one large planet at left foreground with full info, the others
 *  small (icon only) on an inclined elliptical orbit behind it.
 *  Vertical swipe moves along the orbit with grow/shrink animation
 *  and snap; tapping a small planet brings it to the foreground
 *  without launching, tapping the foreground planet launches.
 *  mirrorSide flips the scene horizontally (side choice, later). */
public class ScrollingBoardView extends View {
    public interface Listener { void onItem(int id); default void onBrightness(float f){} }

    private final List<BoardItems.Item> items = new ArrayList<>();
    private Listener listener;
    private int accent = Accent.DEFAULT;
    private int weatherCode = 3;
    private boolean weatherDay = true;
    private int ringerMode = 2;
    private boolean mirrorSide = false;
    private float position = 0f; // fractional index of foreground planet
    private ValueAnimator animator;
    private float downY, downX, lastY;
    private boolean dragging;
    private boolean draggingBrightness;
    private float brightness=0.5f;
    private boolean showBrightness=true;
    private boolean interactive=true;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ScrollingBoardView(Context ctx) { super(ctx); }
    public void setListener(Listener l) { listener = l; }
    public void setAccent(int a) { accent = a; invalidate(); }
    public void setWeather(int code, boolean day) { weatherCode = code; weatherDay = day; }
    public void setRingerMode(int m) { ringerMode = m; }
    public void setMirrorSide(boolean m) { mirrorSide = m; invalidate(); }
    public void setBrightness(float f){brightness=Math.max(0f,Math.min(1f,f));invalidate();}
    public void setShowBrightness(boolean v){showBrightness=v;invalidate();}
    public void setInteractive(boolean v){interactive=v; setClickable(v);}

    public void setItems(List<BoardItems.Item> list) {
        items.clear();
        if (list != null) for (BoardItems.Item it : list) if (it != null) items.add(it);
        
        invalidate();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    // Single ellipse definition (1.2.4): drawn orbit, planet
    // centres and brightness arc all use orbitPoint(), so planets
    // sit exactly on the orbit. Foreground angle puts the main
    // planet at left; neighbours travel the same ellipse.
    private static final double ANG0 = 3.41;
    // 1.2.6: STEP 0.58 -> 0.64 and taller ellipse spread the
    // planets so neighbours no longer overlap at the top
    // (sound/pin in Vincent's screenshot); the empty back arc
    // on the right flank stays free for brightness.
    private static final double STEP = 0.64;
    private static final double ROT = -0.32;
    static final float CENTRE_X = 0.60f;
    static final float CENTRE_Y = 0.50f;
    /** Gear seat: ellipse centre, mirrored with the scene. */
    float centreXFrac() { return mirrorSide ? 1f - CENTRE_X : CENTRE_X; }
    private float[] orbitPoint(double ang, float w, float h) {
        float cx = w * CENTRE_X, cy = h * CENTRE_Y;
        float rx = w * 0.30f, ry = h * 0.44f;
        double ex = Math.cos(ang) * rx, ey = Math.sin(ang) * ry;
        float x = cx + (float) (ex * Math.cos(ROT) - ey * Math.sin(ROT));
        float y = cy + (float) (ex * Math.sin(ROT) + ey * Math.cos(ROT));
        if (mirrorSide) x = w - x;
        return new float[]{x, y};
    }

    // Geometry for planet at signed offset d from foreground (0).
    private float[] geom(float d, float w, float h) {
        float[] pt = orbitPoint(ANG0 + d * STEP, w, h);
        // 1.2.7: raise the furthest-back upper planet a touch.
        // Smooth bump centred on the top of the back arc
        // (offset ~2.6) so scrolling through it stays fluid.
        double bump = Math.exp(-Math.pow((d - 2.6) / 0.9, 2));
        pt[1] -= (float) (Math.min(w, h) * 0.012f * bump);
        float ad = Math.abs(d);
        float t = Math.min(1f, ad);
        float rMain = Math.min(w, h) * 0.237f; // -15% then -7% (1.2.3)
        float rSmall = Math.min(w, h) * 0.078f; // 1.2.6: no overlap
        float r = rMain + (rSmall - rMain) * t;
        float alpha = ad > 4.5f ? 0f : 1f - Math.max(0f, ad - 3.5f) * 0.6f;
        return new float[]{pt[0], pt[1], r, Math.max(0f, Math.min(1f, alpha))};
    }
    private float wrapOffset(int idx) {
        int n = items.size(); if (n == 0) return 0;
        // 1.2.2 crash fix: this was `float d = wrapOffset(idx);`
        // (infinite recursion -> StackOverflowError on Board open,
        // not caught by catch Exception). Offset is index minus
        // the fractional foreground position, wrapped to [-n/2, n/2).
        float d = idx - position;
        d = ((d % n) + n * 1.5f) % n - n / 2f;
        return d;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        try { drawScene(canvas); } catch (Throwable ignored) {}
    }

    private void drawScene(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || items.isEmpty()) return;
        // Orbit thread: accent-tinted ellipse (1.2.4), sampled
        // from orbitPoint() so it passes through planet centres.
        // Depth (1.2.5): orbit thicker/brighter in front (near
        // foreground angle ANG0), thinner/fainter at the far side.
        paint.reset(); paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float[] prev = orbitPoint(0, w, h);
        for (int i = 1; i <= 160; i++) {
            double ang = i / 160f * Math.PI * 2;
            float[] pt = orbitPoint(ang, w, h);
            double closeness = (Math.cos(ang - ANG0) + 1) / 2; // 1 front, 0 far
            paint.setStrokeWidth(dp((float) (0.6 + 2.0 * closeness)));
            paint.setColor(Accent.withAlpha(accent,
                    Math.round((float) (80 + 120 * closeness))));
            canvas.drawLine(prev[0], prev[1], pt[0], pt[1], paint);
            prev = pt;
        }
        // Far planets first, foreground last
        Integer[] order = new Integer[items.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Float.compare(
                Math.abs(wrapOffset(b)), Math.abs(wrapOffset(a))));
        for (int idx : order) {
            float d = wrapOffset(idx);
            if (Math.abs(d) > 4.6f) continue;
            float[] g = geom(d, w, h);
            BoardItems.Item item = items.get(idx);
            boolean front = Math.abs(d) < 0.5f;
            int a = Math.round(255 * g[3]);
            paint.reset(); paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(Math.round(a * 0.92f), 24, 33, 46));
            canvas.drawOval(new android.graphics.RectF(g[0]-g[2]*1.18f, g[1]-g[2]*0.82f, g[0]+g[2]*1.18f, g[1]+g[2]*0.82f), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(front ? dp(2f) : dp(1f));
            paint.setColor(Accent.withAlpha(front ? accent : Color.rgb(120, 140, 165), a));
            canvas.drawOval(new android.graphics.RectF(g[0]-g[2]*1.18f, g[1]-g[2]*0.82f, g[0]+g[2]*1.18f, g[1]+g[2]*0.82f), paint);
            BoardItems.IconState st = new BoardItems.IconState();
            st.accent = accent; st.ringerMode = ringerMode;
            st.weatherCode = weatherCode; st.weatherDay = weatherDay;
            st.batteryPct = item.batteryPct;
            st.density = getResources().getDisplayMetrics().density;
            if (front) {
                BoardItems.drawIcon(canvas, item, g[0], g[1] - g[2] * 0.42f,
                        g[2] * 0.34f, BoardItems.Style.ORBITAL, st);
                text.reset(); text.setAntiAlias(true);
                text.setTextAlign(Paint.Align.CENTER);
                text.setFakeBoldText(true);
                text.setColor(Color.WHITE);
                text.setTextSize(Math.min(dp(24), g[2] * 0.336f));
                String value = item.value == null ? "" : item.value;
                canvas.drawText(value, g[0], g[1] + g[2] * 0.28f, text);
                text.setFakeBoldText(false);
                text.setTextSize(dp(10.5f));
                text.setColor(Color.rgb(175, 190, 208));
                String label = item.label != null && !item.label.isEmpty()
                        ? item.label : item.name;
                canvas.drawText(label == null ? "" : label, g[0], g[1] + g[2] * 0.58f, text);
            } else {
                BoardItems.drawIcon(canvas, item, g[0], g[1],
                        g[2] * 0.62f, BoardItems.Style.ORBITAL, st);
            }
        }
        // Brightness arc last (1.2.4): ends and sun stay visible
        // above back planets.
        if (showBrightness) drawBrightnessArc(canvas, w, h);
    }

    // Back-of-orbit brightness arc (1.2.3): upper-right empty arc.
    private float[] brightPoint(float f,float w,float h){
        // 1.2.7: track raised a touch behind (4.70..5.60 ->
        // 4.55..5.45), length unchanged (0.90 offset span).
        return orbitPoint(ANG0 + (4.55 + f * 0.90) * STEP, w, h);
    }
    private void drawBrightnessArc(Canvas canvas,float w,float h){
        paint.reset(); paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(7f));
        paint.setColor(Color.argb(90,255,255,255));
        android.graphics.Path path=new android.graphics.Path();
        for(int i=0;i<=40;i++){float[] pt=brightPoint(i/40f,w,h); if(i==0)path.moveTo(pt[0],pt[1]);else path.lineTo(pt[0],pt[1]);}
        canvas.drawPath(path,paint);
        paint.setColor(Accent.withAlpha(accent,220));
        android.graphics.Path done=new android.graphics.Path();
        int steps=Math.max(1,Math.round(brightness*40));
        for(int i=0;i<=steps;i++){float[] pt=brightPoint(brightness*i/steps,w,h); if(i==0)done.moveTo(pt[0],pt[1]);else done.lineTo(pt[0],pt[1]);}
        canvas.drawPath(done,paint);
        // Empty / full suns at each end, centred ON the orbit
        // (1.2.7), Heritage sizes: 16dp low / 20dp high boxes,
        // i.e. u = 8dp / 10dp in Heritage style.
        BoardItems.IconState st=new BoardItems.IconState(); st.accent=accent; st.density=getResources().getDisplayMetrics().density;
        float[] sunLow=brightPoint(0f,w,h);
        BoardItems.drawIcon(canvas,new BoardItems.Item(11,"","",""),sunLow[0],sunLow[1],dp(8),BoardItems.Style.HERITAGE,st);
        float[] sunHigh=brightPoint(1f,w,h);
        BoardItems.drawIcon(canvas,new BoardItems.Item(12,"","",""),sunHigh[0],sunHigh[1],dp(10),BoardItems.Style.HERITAGE,st);
        float[] thumb=brightPoint(brightness,w,h);
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
        canvas.drawCircle(thumb[0],thumb[1],dp(8.5f),paint);
        paint.setColor(accent); canvas.drawCircle(thumb[0],thumb[1],dp(5f),paint);
    }
    private float brightnessAt(float x,float y){
        float w=getWidth(),h=getHeight(); float best=1e9f,bestF=brightness;
        for(int i=0;i<=60;i++){float f=i/60f;float[] pt=brightPoint(f,w,h);float d=(float)Math.hypot(x-pt[0],y-pt[1]);if(d<best){best=d;bestF=f;}}
        return best<=dp(26)?bestF:-1f;
    }
    private void animateTo(float target) {
        if (animator != null) animator.cancel();
        final float from = position;
        animator = ValueAnimator.ofFloat(from, target);
        animator.setDuration(320);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            position = (Float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!interactive) return false;
        try {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (animator != null) animator.cancel();
                    downX = e.getX(); downY = e.getY(); lastY = e.getY();
                    dragging = false; draggingBrightness=false;
                    if(showBrightness){
                        float bf=brightnessAt(e.getX(),e.getY());
                        if(bf>=0){draggingBrightness=true;brightness=bf;if(listener!=null)listener.onBrightness(bf);invalidate();}
                    }
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if(draggingBrightness){
                        float bf=brightnessAt(e.getX(),e.getY());
                        if(bf>=0){brightness=bf;if(listener!=null)listener.onBrightness(bf);invalidate();}
                        return true;
                    }
                    float dy = e.getY() - lastY;
                    lastY = e.getY();
                    if (Math.abs(e.getY() - downY) > dp(10)) dragging = true;
                    if (dragging && !items.isEmpty()) {
                        // Swipe up -> next planet, down -> previous.
                        position -= dy / dp(90f);
                        // infinite loop (1.2.1)
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (draggingBrightness) { draggingBrightness=false; return true; }
                    if (!dragging) {
                        handleTap(e.getX(), e.getY());
                    } else {
                        animateTo(Math.round(position));
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    draggingBrightness=false;
                    animateTo(Math.round(position));
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void handleTap(float x, float y) {
        float w = getWidth(), h = getHeight();
        int best = -1; float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < items.size(); i++) {
            float d = wrapOffset(i);
            if (Math.abs(d) > 4.6f) continue;
            float[] g = geom(d, w, h);
            float dist = (float) Math.hypot(x - g[0], y - g[1]);
            if (dist <= Math.max(g[2], dp(24)) && dist < bestDist) {
                bestDist = dist; best = i;
            }
        }
        if (best < 0) return;
        if (Math.abs(wrapOffset(best)) < 0.5f) {
            // Foreground planet: launch / act.
            if (listener != null) listener.onItem(items.get(best).id);
        } else {
            // Small planet: travel to foreground only, no launch.
            animateTo(position + wrapOffset(best));
        }
    }
}
