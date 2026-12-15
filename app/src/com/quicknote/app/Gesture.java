package com.quicknote.app;

/** Every gesture the pad recognizes, with the action it triggers. */
enum Gesture {
    UP("U", "↑", "Up", Action.SEND),
    UP_DOWN("UD", "↑↓", "Up, then down", Action.SETTINGS),
    DOWN("D", "↓", "Down", Action.NONE),
    LEFT("L", "←", "Left", Action.NONE),
    RIGHT("R", "→", "Right", Action.NONE),
    DOWN_UP("DU", "↓↑", "Down, then up", Action.NONE),
    LEFT_RIGHT("LR", "←→", "Left, then right", Action.NONE),
    RIGHT_LEFT("RL", "→←", "Right, then left", Action.NONE),
    UP_LEFT("UL", "↑←", "Up, then left", Action.NONE),
    UP_RIGHT("UR", "↑→", "Up, then right", Action.NONE),
    DOWN_LEFT("DL", "↓←", "Down, then left", Action.NONE),
    DOWN_RIGHT("DR", "↓→", "Down, then right", Action.NONE);

    enum Action {
        NONE("Not assigned"), SEND("Send note"), SETTINGS("Open settings");

        final String label;

        Action(String label) {
            this.label = label;
        }
    }

    final String strokes;
    final String arrows;
    final String label;
    final Action action;

    Gesture(String strokes, String arrows, String label, Action action) {
        this.strokes = strokes;
        this.arrows = arrows;
        this.label = label;
        this.action = action;
    }

    /** Returns null when no gesture has these strokes. */
    static Gesture fromStrokes(String strokes) {
        for (Gesture g : values()) if (g.strokes.equals(strokes)) return g;
        return null;
    }
}
