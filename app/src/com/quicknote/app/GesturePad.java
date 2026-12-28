package com.quicknote.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;

import java.util.Collections;
import java.util.List;

/**
 * The gesture field: a transparent rectangle that gestures are drawn in.
 * Configurable gestures fire when the finger lifts. Two are hard-wired and fire at the turn,
 * then follow the finger until it lifts: "up, then down" adjusts importance, and
 * "left, then right" steps through tags, adding or removing the one shown on lifting.
 */
final class GesturePad extends View {
    interface Listener {
        /** gesture is null when the drawn shape is not a known one. */
        void onGesture(Trigger gesture);

        int getImportance();

        void onImportance(int value);

        /** All tags, most recently used first. */
        List<String> tagChoices();

        boolean hasTag(String name);

        int tagColor(String name);

        void onTagChosen(String name);

        /** How far the finger moves for each tag, in dp. */
        float tagStepDp();

        /** False for a gesture set to do nothing, so a stray double tap does nothing. */
        boolean isAssigned(Trigger trigger);
    }

    private final Listener listener;
    private final StrokeRecognizer recognizer;
    private final ImportanceDrag drag;
    private final Haptics haptics;
    private StepDrag tagDrag;
    private List<String> tags = Collections.emptyList();
    private int tagIndex; // 0 is "none", then tags in order
    private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trail = new Path();
    private int pointer;
    private float downX;
    private float downY;
    private boolean tracking;
    private int taps;
    private long lastTapAt;
    private float lastTapX;
    private float lastTapY;
    private final Runnable fireTaps = () -> {
        if (taps == 2) fireTap(Trigger.DOUBLE_TAP);
        taps = 0;
    };
    private boolean moved;
    private boolean adjusting;
    private boolean tagging;

    GesturePad(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        recognizer = new StrokeRecognizer(density);
        drag = new ImportanceDrag(density);
        haptics = new Haptics(context);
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
        chip.setStrokeWidth(2 * density);
    }

    void setTypeface(Typeface face) {
        number.setTypeface(face);
        chipText.setTypeface(face);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = 14 * density;
        float half = density / 2;
        canvas.drawRoundRect(half, half, getWidth() - half, getHeight() - half, r, r, border);
        if (tagging) {
            drawTags(canvas);
        } else if (adjusting) {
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
                if (!adjusting && !tagging) reset(); // locked until its own finger lifts
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(e.getActionIndex()) == pointer) lift();
                break;
            case MotionEvent.ACTION_UP:
                addPoints(e);
                boolean fire = tracking && moved && !adjusting && !tagging;
                boolean tap = tracking && !moved && !adjusting && !tagging
                        && e.getEventTime() - e.getDownTime() < ViewConfiguration.getLongPressTimeout();
                lift();
                if (fire) {
                    taps = 0;
                    removeCallbacks(fireTaps);
                    listener.onGesture(Trigger.fromStrokes(recognizer.finish()));
                } else if (tap) {
                    onTap(e.getX(), e.getY(), e.getEventTime());
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                reset();
                break;
            default:
                break;
        }
        return true;
    }

    /**
     * Counts taps close together in time and place. A double tap waits briefly in case a third
     * follows, but only if a triple tap is assigned.
     */
    private void onTap(float x, float y, long time) {
        removeCallbacks(fireTaps);
        boolean chained = taps > 0 && time - lastTapAt <= ViewConfiguration.getDoubleTapTimeout()
                && Math.hypot(x - lastTapX, y - lastTapY) < 48 * density;
        taps = chained ? taps + 1 : 1;
        lastTapAt = time;
        lastTapX = x;
        lastTapY = y;
        if (taps >= 3) {
            taps = 0;
            fireTap(Trigger.TRIPLE_TAP);
        } else if (taps == 2) {
            if (listener.isAssigned(Trigger.TRIPLE_TAP)) {
                postDelayed(fireTaps, ViewConfiguration.getDoubleTapTimeout());
            } else {
                taps = 0;
                fireTap(Trigger.DOUBLE_TAP);
            }
        }
    }

    private void fireTap(Trigger trigger) {
        if (listener.isAssigned(trigger)) listener.onGesture(trigger);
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
                haptics.tick();
                listener.onImportance(value);
            }
            return;
        }
        if (tagging) {
            int index = tagDrag.move(x);
            if (index != tagIndex) {
                tagIndex = index;
                haptics.tick();
            }
            return;
        }
        recognizer.move(x, y);
        trail.lineTo(x, y);
        if (Math.hypot(x - downX, y - downY) > 16 * density) moved = true;
        if (recognizer.isUpThenDown()) {
            adjusting = true;
            drag.start(listener.getImportance(), y);
            haptics.lock();
        } else if (recognizer.isLeftThenRight()) {
            tagging = true;
            tags = listener.tagChoices();
            tagIndex = 0;
            tagDrag = new StepDrag(density, 0, tags.size(), listener.tagStepDp());
            tagDrag.start(0, x);
            haptics.lock();
        }
    }

    /** The finger is up: a tag picked by dragging is added or removed now. */
    private void lift() {
        String chosen = tagging && tagIndex > 0 ? tags.get(tagIndex - 1) : null;
        reset();
        if (chosen != null) listener.onTagChosen(chosen);
    }

    /** The picked tag in the middle, its neighbours dimmed on either side. */
    private void drawTags(Canvas canvas) {
        float cy = 56 * density;
        float mid = getWidth() / 2f;
        if (tags.isEmpty()) {
            drawHint(canvas, "No tags yet. Create one first.", cy);
            return;
        }
        float half = drawChip(canvas, tagIndex, mid, cy, 24, 255, true) / 2;
        float gap = 14 * density;
        float left = mid - half - gap;
        for (int i = tagIndex - 1; i >= 0 && left > 0; i--) {
            float w = measureChip(i, 17);
            drawChip(canvas, i, left - w / 2, cy, 17, i == tagIndex - 1 ? 140 : 70, false);
            left -= w + gap;
        }
        float right = mid + half + gap;
        for (int i = tagIndex + 1; i <= tags.size() && right < getWidth(); i++) {
            float w = measureChip(i, 17);
            drawChip(canvas, i, right + w / 2, cy, 17, i == tagIndex + 1 ? 140 : 70, false);
            right += w + gap;
        }
        String hint = tagIndex == 0 ? "Slide right to pick a tag"
                : listener.hasTag(tags.get(tagIndex - 1)) ? "Lift to remove it" : "Lift to add it";
        drawHint(canvas, hint, cy + 52 * density);
    }

    private String chipLabel(int index) {
        return index == 0 ? "none" : tags.get(index - 1);
    }

    private float measureChip(int index, float sizeSp) {
        chipText.setTextSize(sizeSp * density);
        String prefix = index == 0 ? "" : "#";
        return chipText.measureText(prefix + chipLabel(index)) + 28 * density;
    }

    /** Draws one chip centred at (cx, cy) and returns its width. */
    private float drawChip(Canvas canvas, int index, float cx, float cy, float sizeSp, int alpha, boolean main) {
        float width = measureChip(index, sizeSp);
        float height = sizeSp * density * 1.9f;
        box.set(cx - width / 2, cy - height / 2, cx + width / 2, cy + height / 2);
        boolean none = index == 0;
        int color = none ? 0xFF8A8A8A : listener.tagColor(tags.get(index - 1));
        boolean on = !none && listener.hasTag(tags.get(index - 1));
        chip.setStyle(Paint.Style.FILL);
        chip.setColor(on ? color : 0xFF1E1E1E);
        chip.setAlpha(on ? alpha / 3 : alpha);
        canvas.drawRoundRect(box, height / 2, height / 2, chip);
        chip.setStyle(Paint.Style.STROKE);
        chip.setColor(color);
        chip.setAlpha(alpha);
        canvas.drawRoundRect(box, height / 2, height / 2, chip);
        chipText.setFakeBoldText(main);
        float x = box.left + 14 * density;
        float y = cy - (chipText.ascent() + chipText.descent()) / 2;
        if (!none) {
            chipText.setColor(color);
            chipText.setAlpha(alpha);
            canvas.drawText("#", x, y, chipText);
            x += chipText.measureText("#");
        }
        chipText.setColor(none ? 0xFF8A8A8A : 0xFFFFFFFF);
        chipText.setAlpha(alpha);
        canvas.drawText(chipLabel(index), x, y, chipText);
        return width;
    }

    private void drawHint(Canvas canvas, String text, float y) {
        chipText.setTextSize(13 * density);
        chipText.setFakeBoldText(false);
        chipText.setColor(0xFFB0B0B0);
        canvas.drawText(text, (getWidth() - chipText.measureText(text)) / 2, y, chipText);
    }

    private void reset() {
        tracking = false;
        adjusting = false;
        tagging = false;
        trail.rewind();
        invalidate();
    }
}
