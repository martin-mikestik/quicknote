package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * Shows how long volume down is still to be held before the note is deleted. Covers the whole
 * screen; the styles other than the ring draw on the text field.
 */
final class HoldRing extends View {
    enum Style {
        RING("Ring"),
        FUSE("Fuse"),
        TIDE("Rising tide"),
        TREMBLE("Tremble");

        final String label;

        Style(String label) {
            this.label = label;
        }
    }

    private static final long SHOW_AFTER_MS = 150; // a quick tap should not flash it
    private static final int RED = 0xFFE53935;

    private final View textField;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Path part = new Path();
    private final float[] point = new float[2];
    private final RectF box = new RectF();
    private Style style = Style.RING;
    private float ringX;
    private float ringY;
    private float ringSize;
    private long startedAt;
    private long duration;
    private boolean holding;

    HoldRing(Context context, View textField) {
        super(context);
        this.textField = textField;
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setVisibility(INVISIBLE);
    }

    /** Where the ring style is drawn: its top left corner and size, in this view's pixels. */
    void setRing(float left, float top, float size) {
        ringX = left;
        ringY = top;
        ringSize = size;
    }

    void start(long durationMs, Style with) {
        style = with;
        startedAt = SystemClock.uptimeMillis();
        duration = durationMs;
        holding = true;
        setVisibility(VISIBLE);
        invalidate();
    }

    void stop() {
        holding = false;
        textField.setTranslationX(0);
        textField.setTranslationY(0);
        setVisibility(INVISIBLE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!holding) return;
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        if (elapsed >= SHOW_AFTER_MS) {
            float p = Math.min(1, elapsed / (float) duration);
            switch (style) {
                case FUSE: drawFuse(canvas, p); break;
                case TIDE: drawTide(canvas, p, elapsed); break;
                case TREMBLE: drawTremble(canvas, p, elapsed); break;
                default: drawRing(canvas, p); break;
            }
        }
        postInvalidateOnAnimation();
    }

    private void fieldBox() {
        box.set(textField.getLeft() + textField.getTranslationX(), textField.getTop() + textField.getTranslationY(),
                textField.getRight() + textField.getTranslationX(), textField.getBottom() + textField.getTranslationY());
    }

    /** A grey ring that fills with red, clockwise from the top. */
    private void drawRing(Canvas canvas, float p) {
        float stroke = 14 * density;
        paint.setStrokeWidth(stroke);
        paint.setShader(null);
        float c = ringSize / 2;
        float r = c - stroke / 2;
        float x = ringX + c;
        float y = ringY + c;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xCC1E1E1E);
        canvas.drawCircle(x, y, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF7A7A7A);
        canvas.drawCircle(x, y, r, paint);
        paint.setColor(RED);
        canvas.drawArc(x - r, y - r, x + r, y + r, -90, 360f * p, false, paint);
    }

    /** A glowing spark burns clockwise around the text field's border from the top middle. */
    private void drawFuse(Canvas canvas, float p) {
        fieldBox();
        float radius = 14 * density;
        float inset = 0.75f * density;
        box.inset(inset, inset);
        path.rewind();
        // start at the top middle, going clockwise
        path.moveTo(box.centerX(), box.top);
        path.lineTo(box.right - radius, box.top);
        path.arcTo(box.right - 2 * radius, box.top, box.right, box.top + 2 * radius, -90, 90, false);
        path.lineTo(box.right, box.bottom - radius);
        path.arcTo(box.right - 2 * radius, box.bottom - 2 * radius, box.right, box.bottom, 0, 90, false);
        path.lineTo(box.left + radius, box.bottom);
        path.arcTo(box.left, box.bottom - 2 * radius, box.left + 2 * radius, box.bottom, 90, 90, false);
        path.lineTo(box.left, box.top + radius);
        path.arcTo(box.left, box.top, box.left + 2 * radius, box.top + 2 * radius, 180, 90, false);
        path.lineTo(box.centerX(), box.top);
        measure.setPath(path, false);
        float length = measure.getLength() * p;
        part.rewind();
        measure.getSegment(0, length, part, true);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        // a soft glow under a bright burnt line
        paint.setStrokeWidth(7 * density);
        paint.setColor(0x55E53935);
        canvas.drawPath(part, paint);
        paint.setStrokeWidth(2.5f * density);
        paint.setColor(RED);
        canvas.drawPath(part, paint);
        if (p < 1 && measure.getPosTan(length, point, null)) {
            float flicker = 1 + 0.25f * (float) Math.sin(SystemClock.uptimeMillis() / 30.0);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66FFB300);
            canvas.drawCircle(point[0], point[1], 9 * density * flicker, paint);
            paint.setColor(0xFFFFE082);
            canvas.drawCircle(point[0], point[1], 3.5f * density, paint);
        }
    }

    /** Red rises inside the text field from the bottom, with a gentle wave on its surface. */
    private void drawTide(Canvas canvas, float p, long elapsed) {
        fieldBox();
        float radius = 14 * density;
        float level = box.bottom - box.height() * p;
        float wave = 5 * density * (1 - p * 0.6f);
        float phase = elapsed / 160f;
        int save = canvas.save();
        path.rewind();
        path.addRoundRect(box, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        part.rewind();
        part.moveTo(box.left, box.bottom);
        int steps = 24;
        for (int i = 0; i <= steps; i++) {
            float x = box.left + box.width() * i / steps;
            float y = level + wave * (float) Math.sin(phase + i * 0.7);
            part.lineTo(x, y);
        }
        part.lineTo(box.right, box.bottom);
        part.close();
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x66E53935);
        canvas.drawPath(part, paint);
        canvas.restoreToCount(save);
    }

    /** The text field shakes harder and harder while it darkens to red. */
    private void drawTremble(Canvas canvas, float p, long elapsed) {
        float amplitude = density * (0.5f + 5 * p * p);
        textField.setTranslationX(amplitude * (float) Math.sin(elapsed / 11.0));
        textField.setTranslationY(amplitude * 0.5f * (float) Math.sin(elapsed / 7.0 + 1));
        fieldBox();
        float radius = 14 * density;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(((int) (150 * p) << 24) | 0x5A0E0E);
        canvas.drawRoundRect(box, radius, radius, paint);
    }
}
