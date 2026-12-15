package com.quicknote.app;

/**
 * The configurable gestures. "Up, then down" is missing on purpose: it is hard-wired
 * to importance (see GesturePad).
 */
enum Gesture {
    UP("U", "↑", "Up", Action.SEND),
    DOWN("D", "↓", "Down", Action.NONE),
    LEFT("L", "←", "Left", Action.NONE),
    RIGHT("R", "→", "Right", Action.NONE),
    DOWN_UP("DU", "↓↑", "Down, then up", Action.SETTINGS),
    LEFT_RIGHT("LR", "←→", "Left, then right", Action.NONE),
    RIGHT_LEFT("RL", "→←", "Right, then left", Action.NONE),
    UP_LEFT("UL", "↑←", "Up, then left", Action.NONE),
    UP_RIGHT("UR", "↑→", "Up, then right", Action.NONE),
    DOWN_LEFT("DL", "↓←", "Down, then left", Action.NONE),
    DOWN_RIGHT("DR", "↓→", "Down, then right", Action.NONE);

    final String strokes;
    final String arrows;
    final String label;
    final Action defaultAction;

    Gesture(String strokes, String arrows, String label, Action defaultAction) {
        this.strokes = strokes;
        this.arrows = arrows;
        this.label = label;
        this.defaultAction = defaultAction;
    }

    /** Returns null when no gesture has these strokes. */
    static Gesture fromStrokes(String strokes) {
        for (Gesture g : values()) if (g.strokes.equals(strokes)) return g;
        return null;
    }
}
