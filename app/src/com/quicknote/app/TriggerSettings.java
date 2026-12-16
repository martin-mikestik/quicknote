package com.quicknote.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Stored trigger assignments. Read on the first gesture or button press, not at launch. */
final class TriggerSettings {
    private final SharedPreferences prefs;

    TriggerSettings(Context context) {
        prefs = context.getSharedPreferences("gestures", Context.MODE_PRIVATE);
    }

    Action get(Trigger trigger) {
        // Settings must stay reachable even if its trigger was removed by an update.
        if (trigger == Trigger.DOWN_UP) {
            boolean reachable = false;
            for (Trigger t : Trigger.values()) reachable |= stored(t) == Action.SETTINGS;
            if (!reachable) return Action.SETTINGS;
        }
        return stored(trigger);
    }

    private Action stored(Trigger trigger) {
        String name = prefs.getString(trigger.name(), null);
        for (Action a : Action.values()) if (a.name().equals(name)) return a;
        return trigger.defaultAction;
    }

    /** Returns false, changing nothing, if this would leave no way to open settings. */
    boolean set(Trigger trigger, Action action) {
        boolean settingsReachable = action == Action.SETTINGS;
        for (Trigger t : Trigger.values()) {
            if (t != trigger && get(t) == Action.SETTINGS) settingsReachable = true;
        }
        if (!settingsReachable) return false;
        prefs.edit().putString(trigger.name(), action.name()).apply();
        return true;
    }
}
