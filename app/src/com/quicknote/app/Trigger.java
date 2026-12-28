package com.quicknote.app;

/**
 * Everything an action can be assigned to: drawn gestures and volume button presses.
 * Some are missing on purpose because they are hard-wired: "up, then down" sets importance and
 * "left, then right" picks a tag (see GesturePad), and holding volume down deletes the note
 * (see VolumeButtons).
 * Names are stored in settings, so do not rename them.
 */
enum Trigger {
    UP("U", "↑", "Up", Action.SEND),
    DOWN("D", "↓", "Down", Action.NONE),
    LEFT("L", "←", "Left", Action.NONE),
    RIGHT("R", "→", "Right", Action.NONE),
    DOWN_UP("DU", "↓↑", "Down, then up", Action.SETTINGS),
    RIGHT_LEFT("RL", "→←", "Right, then left", Action.NONE),
    UP_LEFT("UL", "↑←", "Up, then left", Action.NONE),
    UP_RIGHT("UR", "↑→", "Up, then right", Action.NONE),
    DOWN_LEFT("DL", "↓←", "Down, then left", Action.NONE),
    DOWN_RIGHT("DR", "↓→", "Down, then right", Action.NONE),
    // Taps are not strokes; these strings only name them and never match a drawn shape.
    DOUBLE_TAP("TT", "••", "Double tap", Action.NONE),
    TRIPLE_TAP("TTT", "•••", "Triple tap", Action.NONE),
    VOLUME_UP(null, "+", "Volume up, short press", Action.NONE),
    VOLUME_UP_LONG(null, "+ +", "Volume up, long press", Action.NONE),
    VOLUME_DOWN(null, "−", "Volume down, short press", Action.NONE);

    /** Directions of a drawn gesture; null for a button press. */
    final String strokes;
    final String symbol;
    final String label;
    final Action defaultAction;

    Trigger(String strokes, String symbol, String label, Action defaultAction) {
        this.strokes = strokes;
        this.symbol = symbol;
        this.label = label;
        this.defaultAction = defaultAction;
    }

    boolean isButton() {
        return strokes == null;
    }

    /** A double or triple tap on the gesture field: no shape is drawn. */
    boolean isTap() {
        return this == DOUBLE_TAP || this == TRIPLE_TAP;
    }

    /** Returns null when no gesture has these strokes. */
    static Trigger fromStrokes(String strokes) {
        for (Trigger t : values()) if (strokes.equals(t.strokes)) return t;
        return null;
    }
}
