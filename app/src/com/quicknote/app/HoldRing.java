package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** A grey ring that fills with red, clockwise from the top, while a button is held. */
final class HoldRing extends View {
    private static final long SHOW_AFTER_MS = 150; // a quick tap should not flash it

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float stroke;
    private long startedAt;
    private long duration;

    HoldRing(Context context) {
        super(context);
        stroke = 14 * getResources().getDisplayMetrics().density;
        paint.setStrokeWidth(stroke);
        setVisibility(INVISIBLE);
    }

    void start(long durationMs) {
        startedAt = SystemClock.uptimeMillis();
        duration = durationMs;
        setVisibility(VISIBLE);
        invalidate();
    }

    void stop() {
        setVisibility(INVISIBLE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        if (elapsed >= SHOW_AFTER_MS) {
            float c = getWidth() / 2f;
            float r = c - stroke / 2;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xCC1E1E1E);
            canvas.drawCircle(c, c, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xFF7A7A7A);
            canvas.drawCircle(c, c, r, paint);
            paint.setColor(0xFFE53935);
            float sweep = 360f * Math.min(1, elapsed / (float) duration);
            canvas.drawArc(c - r, c - r, c + r, c + r, -90, sweep, false, paint);
        }
        postInvalidateOnAnimation();
    }
}
