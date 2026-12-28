package com.quicknote.app;

/** What a gesture can be set to do. */
enum Action {
    NONE("Nothing"),
    SEND("Send note"),
    REFOCUS("Focus text field"),
    RANDOM("Show random note"),
    PREVIOUS("Previous note"),
    FIND_TAG("Find tag"),
    FILTER("Filter previous notes by tag"),
    CREATE_TAG("Create tag"),
    CLOSE("Close app"),
    SETTINGS("Open settings");

    final String label;

    Action(String label) {
        this.label = label;
    }
}
