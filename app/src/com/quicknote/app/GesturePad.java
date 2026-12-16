package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * The gesture field: a transparent rectangle that gestures are drawn in.
 * Configurable gestures fire when the finger lifts. "Up, then down" is hard-wired: it fires
 * at the turn and then adjusts importance until the finger lifts.
 */
final class GesturePad extends View {
    interface Listener {
        /** gesture is null when the drawn shape is not a known one. */
        void onGesture(Trigger gesture);

        int getImportance();

        void onImportance(int value);
    }

    private final Listener listener;
    private final StrokeRecognizer recognizer;
    private final ImportanceDrag drag;
    private final float density;
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trail = new Path();
    private int pointer;
    private float downX;
    private float downY;
    private boolean tracking;
    private boolean moved;
    private boolean adjusting;

    GesturePad(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        recognizer = new StrokeRecognizer(density);
        drag = new ImportanceDrag(density);
        setContentDescription("Gesture field");
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(density);
        border.setColor(0x40FFFFFF);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeWidth(4 * density);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        trailPaint.setStrokeJoin(Paint.Join.ROUND);
        trailPaint.setColor(0xFFFFC94D);
        number.setColor(0xFFFFC94D);
        number.setTextAlign(Paint.Align.CENTER);
        number.setTextSize(72 * density);
        number.setFakeBoldText(true);
    }

    void setTypeface(Typeface face) {
        number.setTypeface(face);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = 14 * density;
        float half = density / 2;
        canvas.drawRoundRect(half, half, getWidth() - half, getHeight() - half, r, r, border);
        if (adjusting) {
            canvas.drawText(Integer.toString(listener.getImportance()), getWidth() / 2f,
                    16 * density - number.ascent(), number);
        } else {
            canvas.drawPath(trail, trailPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pointer = e.getPointerId(0);
                tracking = true;
                moved = false;
                adjusting = false;
                downX = e.getX();
                downY = e.getY();
                recognizer.start(downX, downY);
                trail.rewind();
                trail.moveTo(downX, downY);
                break;
            case MotionEvent.ACTION_MOVE:
                addPoints(e);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!adjusting) reset(); // importance stays locked until its own finger lifts
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(e.getActionIndex()) == pointer) reset();
                break;
            case MotionEvent.ACTION_UP:
                addPoints(e);
                boolean fire = tracking && moved && !adjusting;
                reset();
                if (fire) listener.onGesture(Trigger.fromStrokes(recognizer.finish()));
                break;
            case MotionEvent.ACTION_CANCEL:
                reset();
                break;
            default:
                break;
        }
        return true;
    }

    private void addPoints(MotionEvent e) {
        int index = e.findPointerIndex(pointer);
        if (!tracking || index < 0) return;
        for (int i = 0; i < e.getHistorySize(); i++) {
            add(e.getHistoricalX(index, i), e.getHistoricalY(index, i));
        }
        add(e.getX(index), e.getY(index));
        invalidate();
    }

    private void add(float x, float y) {
        if (adjusting) {
            int value = drag.move(y);
            if (value != listener.getImportance()) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                listener.onImportance(value);
            }
            return;
        }
        recognizer.move(x, y);
        trail.lineTo(x, y);
        if (Math.hypot(x - downX, y - downY) > 16 * density) moved = true;
        if (recognizer.isUpThenDown()) {
            adjusting = true;
            drag.start(listener.getImportance(), y);
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        }
    }

    private void reset() {
        tracking = false;
        adjusting = false;
        trail.rewind();
        invalidate();
    }
}
