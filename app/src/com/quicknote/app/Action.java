package com.quicknote.app;

/** What a gesture can be set to do. */
enum Action {
    NONE("Nothing"),
    SEND("Send note"),
    REFOCUS("Focus text field"),
    RANDOM("Show random note"),
    PREVIOUS("Previous note"),
    CLOSE("Close app"),
    SETTINGS("Open settings");

    final String label;

    Action(String label) {
        this.label = label;
    }
}
