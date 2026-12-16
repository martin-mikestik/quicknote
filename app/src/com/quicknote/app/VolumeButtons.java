package com.quicknote.app;

import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Turns volume key events into actions. Volume up has an assignable short and long press.
 * Volume down has an assignable short press; holding it is hard-wired to deleting the note.
 */
final class VolumeButtons {
    interface Listener {
        Action actionFor(Trigger trigger);

        void onTrigger(Trigger trigger);

        /** Returns how long to hold, or 0 if there is nothing to delete. */
        long onDeleteStarted();

        void onDeleteStopped();

        /** Held for the full time. */
        void onDelete();
    }

    private final View view;
    private final Listener listener;
    private final Runnable longPress = this::onLongPress;
    private final Runnable delete = this::onDeleteHeld;
    private int heldKey;
    private long pressedAt;
    private boolean longFired;
    private Trigger onRelease;
    private boolean deleting;

    VolumeButtons(View view, Listener listener) {
        this.view = view;
        this.listener = listener;
    }

    /** Returns false for events to leave to the system. */
    boolean handle(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean first = down && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_VOLUME_UP:
                return first ? pressUp(e) : down ? heldKey == e.getKeyCode() : releaseUp(e);
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                if (first) pressDown(e);
                else if (!down) releaseDown(e);
                return true;
            default:
                return false;
        }
    }

    private boolean pressUp(KeyEvent e) {
        if (listener.actionFor(Trigger.VOLUME_UP) == Action.NONE
                && listener.actionFor(Trigger.VOLUME_UP_LONG) == Action.NONE) return false;
        cancel();
        heldKey = e.getKeyCode();
        view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
        return true;
    }

    private boolean releaseUp(KeyEvent e) {
        if (heldKey != e.getKeyCode()) return false;
        Trigger fire = e.isCanceled() ? null : longFired ? onRelease : Trigger.VOLUME_UP;
        cancel();
        if (fire != null) listener.onTrigger(fire);
        return true;
    }

    private void onLongPress() {
        longFired = true;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Action action = listener.actionFor(Trigger.VOLUME_UP_LONG);
        // Leaving this screen with the button still held would make the next one change the volume.
        if (action == Action.CLOSE || action == Action.SETTINGS) onRelease = Trigger.VOLUME_UP_LONG;
        else listener.onTrigger(Trigger.VOLUME_UP_LONG);
    }

    private void pressDown(KeyEvent e) {
        cancel();
        heldKey = e.getKeyCode();
        pressedAt = e.getEventTime();
        long hold = listener.onDeleteStarted();
        if (hold <= 0) return;
        deleting = true;
        view.postDelayed(delete, hold);
    }

    private void releaseDown(KeyEvent e) {
        if (heldKey != e.getKeyCode()) return;
        boolean tap = !e.isCanceled()
                && e.getEventTime() - pressedAt < ViewConfiguration.getLongPressTimeout();
        cancel();
        if (tap) listener.onTrigger(Trigger.VOLUME_DOWN);
    }

    private void onDeleteHeld() {
        cancelDelete();
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        listener.onDelete();
    }

    /** Stops a deletion in progress, such as when another note comes on screen. */
    void cancelDelete() {
        view.removeCallbacks(delete);
        if (deleting) listener.onDeleteStopped();
        deleting = false;
    }

    void cancel() {
        cancelDelete();
        view.removeCallbacks(longPress);
        heldKey = 0;
        longFired = false;
        onRelease = null;
    }
}
