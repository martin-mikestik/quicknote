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
    private final List<Run> runs = new ArrayList<>();
    private float lastX;
    private float lastY;

    StrokeRecognizer(float density) {
        step = STEP_DP * density;
        minRun = MIN_RUN_DP * density;
    }

    void start(float x, float y) {
        runs.clear();
        lastX = x;
        lastY = y;
    }

    void move(float x, float y) {
        float dx = x - lastX;
        float dy = y - lastY;
        if (Math.hypot(dx, dy) < step) return;
        boolean vertical = Math.abs(dy) >= Math.abs(dx);
        char direction = vertical ? (dy < 0 ? 'U' : 'D') : (dx < 0 ? 'L' : 'R');
        add(runs, direction, Math.max(Math.abs(dx), Math.abs(dy)));
        lastX = x;
        lastY = y;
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
