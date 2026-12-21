package com.quicknote.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a finger path into a string of directions (U, D, L, R), such as "UD".
 * The path is cut into short steps; runs too short to be deliberate are dropped.
 * Has no Android dependencies, so it is tested on a plain JVM.
 */
final class StrokeRecognizer {
    private static final float STEP_DP = 10;
    private static final float MIN_RUN_DP = 32;
    private static final float TURN_DP = 20;
    private static final float MIN_RUN_SHARE = 0.15f;

    private static final class Run {
        final char direction;
        float length;

        Run(char direction, float length) {
            this.direction = direction;
            this.length = length;
        }
    }

    private final float step;
    private final float minRun;
    private final float turn;
    private final List<Run> runs = new ArrayList<>();
    private float lastX;
    private float lastY;
    private float startY;
    private float topX;
    private float topY;
    private float startX;
    private float leftX;
    private float leftY;
    private float nowX;
    private float nowY;

    StrokeRecognizer(float density) {
        step = STEP_DP * density;
        minRun = MIN_RUN_DP * density;
        turn = TURN_DP * density;
    }

    void start(float x, float y) {
        runs.clear();
        lastX = topX = nowX = startX = leftX = x;
        leftY = y;
        lastY = topY = nowY = startY = y;
    }

    void move(float x, float y) {
        nowX = x;
        nowY = y;
        if (y < topY) {
            topX = x;
            topY = y;
        }
        if (x < leftX) {
            leftX = x;
            leftY = y;
        }
        float dx = x - lastX;
        float dy = y - lastY;
        if (Math.hypot(dx, dy) < step) return;
        boolean vertical = Math.abs(dy) >= Math.abs(dx);
        char direction = vertical ? (dy < 0 ? 'U' : 'D') : (dx < 0 ? 'L' : 'R');
        add(runs, direction, Math.max(Math.abs(dx), Math.abs(dy)));
        lastX = x;
        lastY = y;
    }

    /** True as soon as a path that has only gone up clearly turns downward. */
    boolean isUpThenDown() {
        float down = nowY - topY;
        if (down < turn || startY - topY < minRun || Math.abs(nowX - topX) > down) return false;
        String strokes = finish();
        return strokes.equals("U") || strokes.equals("UD");
    }

    /** True as soon as a path that has only gone left clearly turns right. */
    boolean isLeftThenRight() {
        float right = nowX - leftX;
        if (right < turn || startX - leftX < minRun || Math.abs(nowY - leftY) > right) return false;
        String strokes = finish();
        return strokes.equals("L") || strokes.equals("LR");
    }

    String finish() {
        float total = 0;
        for (Run r : runs) total += r.length;
        float threshold = Math.max(minRun, total * MIN_RUN_SHARE);

        // Drop the shortest run first and rejoin its neighbours, so one wobble cannot split a stroke.
        List<Run> kept = new ArrayList<>(runs);
        while (!kept.isEmpty()) {
            int shortest = 0;
            for (int i = 1; i < kept.size(); i++) {
                if (kept.get(i).length < kept.get(shortest).length) shortest = i;
            }
            if (kept.get(shortest).length >= threshold) break;
            kept.remove(shortest);
            List<Run> joined = new ArrayList<>();
            for (Run r : kept) add(joined, r.direction, r.length);
            kept = joined;
        }
        StringBuilder out = new StringBuilder();
        for (Run r : kept) out.append(r.direction);
        return out.toString();
    }

    private static void add(List<Run> list, char direction, float length) {
        Run last = list.isEmpty() ? null : list.get(list.size() - 1);
        if (last != null && last.direction == direction) last.length += length;
        else list.add(new Run(direction, length));
    }
}
