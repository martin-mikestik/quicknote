package com.quicknote.app;

/** Turns vertical finger movement into importance: down raises it, up lowers it. */
final class ImportanceDrag extends StepDrag {
    static final int MIN = 1;
    static final int MAX = 10;

    ImportanceDrag(float density) {
        super(density, MIN, MAX, 18);
    }
}
