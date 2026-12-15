package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/** Transparent rectangle that gestures are drawn in. */
final class GesturePad extends View {
    interface Listener {
        /** gesture is null when the drawn shape is not a known one. */
        void onGesture(Gesture gesture);
    }

    private final Listener listener;
    private final StrokeRecognizer recognizer;
    private final float density;
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trail = new Path();
    private float downX;
    private float downY;
    private boolean tracking;
    private boolean moved;

    GesturePad(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        recognizer = new StrokeRecognizer(density);
        setContentDescription("Gesture area");
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(density);
        border.setColor(0x40FFFFFF);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeWidth(4 * density);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        trailPaint.setStrokeJoin(Paint.Join.ROUND);
        trailPaint.setColor(0xFFFFC94D);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = 14 * density;
        float half = density / 2;
        canvas.drawRoundRect(half, half, getWidth() - half, getHeight() - half, r, r, border);
        canvas.drawPath(trail, trailPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                moved = false;
                downX = e.getX();
                downY = e.getY();
                recognizer.start(downX, downY);
                trail.rewind();
                trail.moveTo(downX, downY);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (tracking) addPoints(e);
                return true;
            case MotionEvent.ACTION_UP:
                if (!tracking) return true;
                addPoints(e);
                reset();
                if (moved) listener.onGesture(Gesture.fromStrokes(recognizer.finish()));
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                reset();
                return true;
            default:
                return true;
        }
    }

    private void addPoints(MotionEvent e) {
        for (int i = 0; i < e.getHistorySize(); i++) add(e.getHistoricalX(i), e.getHistoricalY(i));
        add(e.getX(), e.getY());
        invalidate();
    }

    private void add(float x, float y) {
        recognizer.move(x, y);
        trail.lineTo(x, y);
        if (Math.hypot(x - downX, y - downY) > 16 * density) moved = true;
    }

    private void reset() {
        tracking = false;
        trail.rewind();
        invalidate();
    }
}
