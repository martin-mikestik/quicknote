package com.quicknote.app;

/** Turns vertical finger movement into importance: down raises it, up lowers it. */
final class ImportanceDrag {
    static final int MIN = 1;
    static final int MAX = 10;
    private static final float STEP_DP = 18;

    private final float step;
    private float anchor;
    private int value;

    ImportanceDrag(float density) {
        step = STEP_DP * density;
    }

    void start(int importance, float y) {
        value = importance;
        anchor = y;
    }

    int move(float y) {
        int steps = (int) ((y - anchor) / step);
        value = Math.max(MIN, Math.min(MAX, value + steps));
        anchor += steps * step;
        // Past either end, follow the finger so that reversing responds at once.
        if (value == MAX && y > anchor || value == MIN && y < anchor) anchor = y;
        return value;
    }
}
