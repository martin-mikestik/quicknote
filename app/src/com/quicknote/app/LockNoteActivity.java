package com.quicknote.app;

/**
 * The note screen over the lock screen, opened from the Quick Settings tile while the phone is
 * locked. It writes new notes without unlocking; stored notes and settings ask for an unlock.
 * It closes as soon as it is out of sight, so it can never leave a note showing over the lock
 * screen later.
 */
public final class LockNoteActivity extends NoteActivity {
    private boolean stopped;

    @Override
    protected void onStart() {
        super.onStart();
        stopped = false;
    }

    @Override
    protected void onStop() {
        super.onStop(); // saves first
        stopped = true;
        if (!unlocking && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onUnlockAbandoned() {
        if (stopped) finish();
    }
}
