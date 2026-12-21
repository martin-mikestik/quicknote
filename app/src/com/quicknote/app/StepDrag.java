package com.quicknote.app;

/** Turns finger movement along one axis into whole steps between a minimum and a maximum. */
class StepDrag {
    private final int min;
    private final int max;
    private final float step;
    private float anchor;
    private int value;

    StepDrag(float density, int min, int max, float stepDp) {
        this.min = min;
        this.max = max;
        step = stepDp * density;
    }

    void start(int startValue, float position) {
        value = startValue;
        anchor = position;
    }

    int move(float position) {
        int steps = (int) ((position - anchor) / step);
        value = Math.max(min, Math.min(max, value + steps));
        anchor += steps * step;
        // Past either end, follow the finger so that reversing responds at once.
        if (value == max && position > anchor || value == min && position < anchor) anchor = position;
        return value;
    }
}
