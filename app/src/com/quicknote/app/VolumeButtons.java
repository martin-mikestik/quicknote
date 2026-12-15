package com.quicknote.app;

import android.view.KeyEvent;
import android.view.View;
import android.view.HapticFeedbackConstants;
import android.view.ViewConfiguration;

/** Turns volume key events into short and long presses. */
final class VolumeButtons {
    interface Listener {
        Action actionFor(Trigger trigger);

        void onTrigger(Trigger trigger);
    }

    private final View view;
    private final Listener listener;
    private final Runnable longPress = this::onLongPress;
    private int heldKey;
    private Trigger held;
    private boolean longFired;
    private Trigger onRelease;

    VolumeButtons(View view, Listener listener) {
        this.view = view;
        this.listener = listener;
    }

    private static Trigger shortPress(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_UP ? Trigger.VOLUME_UP
                : keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? Trigger.VOLUME_DOWN : null;
    }

    private static Trigger longPress(Trigger shortPress) {
        return shortPress == Trigger.VOLUME_UP ? Trigger.VOLUME_UP_LONG : Trigger.VOLUME_DOWN_LONG;
    }

    /** Returns false for keys to leave to the system, including buttons with nothing assigned. */
    boolean handle(KeyEvent e) {
        Trigger trigger = shortPress(e.getKeyCode());
        if (trigger == null) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() > 0) return heldKey == e.getKeyCode();
            if (listener.actionFor(trigger) == Action.NONE
                    && listener.actionFor(longPress(trigger)) == Action.NONE) return false;
            cancel();
            heldKey = e.getKeyCode();
            held = trigger;
            view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
            return true;
        }
        if (heldKey != e.getKeyCode()) return false;
        Trigger fire = e.isCanceled() ? null : longFired ? onRelease : held;
        cancel();
        if (fire != null) listener.onTrigger(fire);
        return true;
    }

    private void onLongPress() {
        longFired = true;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Trigger trigger = longPress(held);
        Action action = listener.actionFor(trigger);
        // Leaving this screen with the button still held would make the next one change the volume.
        if (action == Action.CLOSE || action == Action.SETTINGS) onRelease = trigger;
        else listener.onTrigger(trigger);
    }

    void cancel() {
        view.removeCallbacks(longPress);
        heldKey = 0;
        held = null;
        longFired = false;
        onRelease = null;
    }
}
