package com.quicknote.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Stored gesture assignments. Read on the first gesture, not at launch. */
final class GestureSettings {
    private final SharedPreferences prefs;

    GestureSettings(Context context) {
        prefs = context.getSharedPreferences("gestures", Context.MODE_PRIVATE);
    }

    Action get(Gesture gesture) {
        String name = prefs.getString(gesture.name(), null);
        for (Action a : Action.values()) if (a.name().equals(name)) return a;
        return gesture.defaultAction;
    }

    /** Returns false, changing nothing, if this would leave no way to open settings. */
    boolean set(Gesture gesture, Action action) {
        boolean settingsReachable = action == Action.SETTINGS;
        for (Gesture g : Gesture.values()) {
            if (g != gesture && get(g) == Action.SETTINGS) settingsReachable = true;
        }
        if (!settingsReachable) return false;
        prefs.edit().putString(gesture.name(), action.name()).apply();
        return true;
    }
}
