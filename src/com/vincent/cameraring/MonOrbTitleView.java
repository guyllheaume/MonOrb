package com.vincent.cameraring;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** MonOrb wordmark: the second O is the iris-ring of the app icon,
 *  following the chosen accent colour (1.7.5). The parentheses are
 *  the Monocle's own double orbit (1.8.8, base D2 validée par
 *  Vincent) : inner orbit 2 segments, outer 3, 9 degrees between
 *  segments of the same orbit, fine orbit thread behind, arcs
 *  pulled 20 units (planche v5 scale) closer to the letters than
 *  the first D2 board. */
public class MonOrbTitleView extends View {
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int textColor = Color.WHITE;
    private int accent = Accent.DEFAULT;

    public MonOrbTitleView(Context ctx) {
        super(ctx);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        setContentDescription("MonOrb");
    }

    void setColors(int textColorValue, int accentValue) {
        textColor = textColorValue;
        accent = accentValue;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float density = getResources().getDisplayMetrics().density;
        setMeasuredDimension(MeasureSpec.getSize(widthSpec),
                Math.round(42 * density));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        text.setTextSize(27 * density);
        text.setColor(textColor);
        float wMon = text.measureText("Mon");
        float wRb = text.measureText("rb");
        float r = 13.5f * density;
        // Parenthesis geometry scaled from the validated board
        // (font 120 units -> 27 dp here): outer orbit radius
        // 86 units, centre pulled to 10 units inside the letter
        // edge (D2 at +10, minus the chosen 20). The bulge of the
        // outer orbit sets the side reserve.
        float outerR = 19.4f * density;
        float centreInset = 2.3f * density;
        float reserve = outerR - centreInset + 1.2f * density;
        float textW = wMon + 2 * r + 3 * density + wRb;
        float total = reserve + textW + reserve;
        float x = (getWidth() - total) / 2f + reserve;
        float cy = getHeight() / 2f;
        Paint.FontMetrics fm = text.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        drawDoubleOrbit(canvas, x + centreInset, cy, true, density);
        canvas.drawText("Mon", x, baseline, text);
        float cx = x + wMon + r + 1.5f * density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(4.6f * density);
        paint.setColor(accent);
        canvas.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r),
                -90, 300, false, paint);
        paint.setColor(Color.rgb(120, 135, 150));
        canvas.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r),
                210, 60, false, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(45, 180, 220));
        canvas.drawCircle(cx, cy, 5.6f * density, paint);
        paint.setColor(Color.rgb(13, 18, 24));
        canvas.drawCircle(cx, cy, 2.4f * density, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx + 3.4f * density, cy - 4f * density,
                1.5f * density, paint);
        canvas.drawText("rb", cx + r + 1.5f * density, baseline, text);
        drawDoubleOrbit(canvas, x + textW - centreInset, cy, false, density);
    }

    /** Double-orbit parenthesis, faithful to the Monocle arcs
     *  (RingView.drawSegments): inner orbit 2 segments over
     *  124 degrees, outer 3 over 140 degrees, 9 degrees between
     *  segments of the same orbit, fine orbit thread behind each.
     *  Flat segment ends, as on the validated board, so the
     *  9-degree gaps stay readable at title size. */
    private void drawDoubleOrbit(Canvas canvas, float cx, float cy,
                                 boolean left, float density) {
        float base = left ? 180f : 0f;
        float[] radii = {15.8f * density, 19.4f * density};
        int[] counts = {2, 3};
        float[] openings = {124f, 140f};
        float gap = 9f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setShader(null);
        paint.clearShadowLayer();
        for (int orbit = 0; orbit < 2; orbit++) {
            float rad = radii[orbit];
            RectF oval = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
            // Fine orbit thread, like the Monocle's fil d'orbite.
            paint.setStrokeWidth(0.7f * density);
            paint.setColor(Accent.withAlpha(accent, 90));
            canvas.drawArc(oval, base - openings[orbit] / 2f,
                    openings[orbit], false, paint);
            float span = (openings[orbit] - (counts[orbit] - 1) * gap)
                    / counts[orbit];
            paint.setStrokeWidth(2.3f * density);
            paint.setColor(accent);
            for (int i = 0; i < counts[orbit]; i++) {
                float start = base - openings[orbit] / 2f
                        + i * (span + gap);
                canvas.drawArc(oval, start, span, false, paint);
            }
        }
    }
}
