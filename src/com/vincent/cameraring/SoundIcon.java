package com.vincent.cameraring;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Shared sound-mode icon, family A chosen by Vincent: clean white flat
 * speaker, accent sound waves (ring), accent zigzags (vibrate),
 * accent diagonal slash (mute). Used identically in the Monocle, the
 * Board and the settings previews so the three states always match.
 *
 * The caller supplies the paint (the Monocle passes its halo-configured
 * paint; the shadow layer is preserved). {@code half} is half the icon's
 * width in pixels; the drawing spans roughly [-half, +half] horizontally.
 * Mode follows AudioManager: 0 silent, 1 vibrate, 2 normal.
 */
final class SoundIcon {
    private SoundIcon() {}



    static void draw(Canvas canvas, float cx, float cy, float half, int mode,
                     Paint paint, int accent) {
        float s = half;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        // Speaker body, flat white, shifted left to leave room for the
        // state marks on the right.
        Path speaker = new Path();
        speaker.moveTo(cx - 0.95f * s, cy - 0.34f * s);
        speaker.lineTo(cx - 0.45f * s, cy - 0.34f * s);
        speaker.lineTo(cx + 0.05f * s, cy - 0.88f * s);
        speaker.lineTo(cx + 0.05f * s, cy + 0.88f * s);
        speaker.lineTo(cx - 0.45f * s, cy + 0.34f * s);
        speaker.lineTo(cx - 0.95f * s, cy + 0.34f * s);
        speaker.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawPath(speaker, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(accent);
        if (mode == 2) {
            // Ring: two accent sound waves.
            paint.setStrokeWidth(0.20f * s);
            canvas.drawArc(new RectF(cx + 0.02f * s, cy - 0.48f * s,
                    cx + 0.72f * s, cy + 0.48f * s), -55, 110, false, paint);
            canvas.drawArc(new RectF(cx + 0.18f * s, cy - 0.78f * s,
                    cx + 1.05f * s, cy + 0.78f * s), -55, 110, false, paint);
        } else if (mode == 1) {
            // Vibrate: two accent zigzags.
            paint.setStrokeWidth(0.18f * s);
            for (float zx : new float[]{0.38f, 0.74f}) {
                Path zig = new Path();
                zig.moveTo(cx + (zx - 0.13f) * s, cy - 0.62f * s);
                zig.lineTo(cx + (zx + 0.13f) * s, cy - 0.31f * s);
                zig.lineTo(cx + (zx - 0.13f) * s, cy);
                zig.lineTo(cx + (zx + 0.13f) * s, cy + 0.31f * s);
                zig.lineTo(cx + (zx - 0.13f) * s, cy + 0.62f * s);
                canvas.drawPath(zig, paint);
            }
        } else {
            // Mute: one accent diagonal slash across the speaker.
            paint.setStrokeWidth(0.22f * s);
            canvas.drawLine(cx - 0.95f * s, cy + 0.82f * s,
                    cx + 0.82f * s, cy - 0.82f * s, paint);
        }
    }
}
