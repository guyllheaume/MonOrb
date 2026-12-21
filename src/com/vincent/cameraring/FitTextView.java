package com.vincent.cameraring;

import android.content.Context;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/**
 * Text that shrinks to fit the width its card actually gives it instead
 * of truncating. Shared by the real Board and the settings miniature:
 * the two copies were identical, so this is the single implementation.
 */
final class FitTextView extends TextView {
    private float maxTextPx = 0f;

    FitTextView(Context context) {
        super(context);
    }

    void setMaxTextSp(float sp) {
        maxTextPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sp,
                getResources().getDisplayMetrics());
        setTextSize(sp);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        CharSequence text = getText();
        int mode = View.MeasureSpec.getMode(widthSpec);
        if (maxTextPx > 0 && text != null && text.length() > 0
                && mode != View.MeasureSpec.UNSPECIFIED) {
            int avail = View.MeasureSpec.getSize(widthSpec)
                    - getPaddingLeft() - getPaddingRight();
            if (avail > 0) {
                Paint paint = getPaint();
                paint.setTextSize(maxTextPx);
                float width = paint.measureText(text.toString());
                float minPx = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP, 4.5f,
                        getResources().getDisplayMetrics());
                paint.setTextSize(width > avail
                        ? Math.max(minPx, maxTextPx * avail / width)
                        : maxTextPx);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
