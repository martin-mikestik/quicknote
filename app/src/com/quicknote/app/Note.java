package com.quicknote.app;

import android.net.Uri;

/** The identity of the note on screen. Its file is created on the first non-empty save. */
final class Note {
    final long created;
    /** File name if it came from storage, otherwise null: it is then named after its creation time. */
    final String name;
    final String otherFields;
    volatile Uri uri;
    volatile boolean saveFailed;

    Note(long created, String name, String otherFields, Uri uri) {
        this.created = created;
        this.name = name;
        this.otherFields = otherFields;
        this.uri = uri;
    }

    static Note fresh() {
        return new Note(System.currentTimeMillis(), null, "", null);
    }
}
