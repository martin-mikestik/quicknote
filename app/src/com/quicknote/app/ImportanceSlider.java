package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Collections;

/** Vertical 1-10 slider: 1 at the top, drag down for more. */
final class ImportanceSlider extends View {
    static final int MIN = 1;
    static final int MAX = 10;

    interface Listener {
        void onImportance(int value);
    }

    private final Listener listener;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private int value = MIN;

    ImportanceSlider(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(16 * density);
        paint.setFakeBoldText(true);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Importance");
    }

    int getValue() {
        return value;
    }

    /** Sets the value without notifying the listener. */
    void setValue(int newValue) {
        value = Math.max(MIN, Math.min(MAX, newValue));
        invalidate();
    }

    private float pad() {
        return 20 * density;
    }

    private float yOf(int v) {
        return pad() + (getHeight() - 2 * pad()) * (v - MIN) / (MAX - MIN);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // Keep the system's edge-swipe "back" from stealing drags.
        bounds.set(0, 0, r - l, b - t);
        setSystemGestureExclusionRects(Collections.singletonList(bounds));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = getWidth() / 2f;
        float y = yOf(value);
        paint.setStrokeWidth(6 * density);
        paint.setColor(0xFF5A5A5A);
        canvas.drawLine(x, yOf(MIN), x, yOf(MAX), paint);
        paint.setColor(0xFFFFC94D);
        canvas.drawLine(x, yOf(MIN), x, y, paint);
        canvas.drawCircle(x, y, 18 * density, paint);
        paint.setColor(0xFF1E1E1E);
        canvas.drawText(Integer.toString(value), x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE) return true;
        float span = Math.max(1, getHeight() - 2 * pad());
        int next = MIN + Math.round((e.getY() - pad()) / span * (MAX - MIN));
        next = Math.max(MIN, Math.min(MAX, next));
        if (next != value) {
            setValue(next);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            listener.onImportance(next);
        }
        return true;
    }
}
