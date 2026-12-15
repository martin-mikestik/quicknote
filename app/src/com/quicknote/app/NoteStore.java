package com.quicknote.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Markdown files in Documents/QuickNote. Call only from the IO thread. */
final class NoteStore {
    private static final String FOLDER = "Documents/QuickNote/";

    static final class Stored {
        final Note note;
        final NoteFile file;

        Stored(Note note, NoteFile file) {
            this.note = note;
            this.file = file;
        }
    }

    private static final class Entry {
        final Uri uri;
        final String name;
        NoteFile file;

        Entry(Uri uri, String name) {
            this.uri = uri;
            this.name = name;
        }
    }

    private final ContentResolver resolver;

    NoteStore(ContentResolver resolver) {
        this.resolver = resolver;
    }

    private static Uri collection() {
        return MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    void save(Note note, int importance, String text) throws IOException {
        if (text.trim().isEmpty()) { // nothing written, or everything erased again
            if (note.uri != null) resolver.delete(note.uri, null, null);
            note.uri = null;
            return;
        }
        String content = new NoteFile(importance, note.otherFields, text).format();
        if (note.uri == null) note.uri = create(note);
        try {
            overwrite(note.uri, content);
        } catch (FileNotFoundException e) { // deleted behind our back
            note.uri = create(note);
            overwrite(note.uri, content);
        }
    }

    /** A random stored note other than the given one, weighted by importance, or null. */
    Stored random(Note except) throws IOException {
        List<Entry> entries = new ArrayList<>();
        long exceptId = except.uri == null ? -1 : ContentUris.parseId(except.uri);
        try (Cursor c = resolver.query(collection(),
                new String[] {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME},
                MediaStore.MediaColumns.RELATIVE_PATH + "=? AND "
                        + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE '%.md'",
                new String[] {FOLDER}, null)) {
            if (c == null) throw new IOException("could not list notes");
            while (c.moveToNext()) {
                long id = c.getLong(0);
                if (id != exceptId) {
                    entries.add(new Entry(ContentUris.withAppendedId(collection(), id), c.getString(1)));
                }
            }
        }
        Entry picked = WeightedPicker.pick(entries, ImportanceDrag.MAX, this::weigh, new Random());
        if (picked == null) return null;
        return new Stored(new Note(System.currentTimeMillis(), picked.name,
                picked.file.otherFields, picked.uri), picked.file);
    }

    private int weigh(Entry entry) {
        if (entry.file == null) {
            try {
                entry.file = NoteFile.parse(read(entry.uri));
            } catch (IOException | RuntimeException e) {
                Log.w("QuickNote", "Cannot read " + entry.name, e);
                return 0;
            }
        }
        return entry.file.body.trim().isEmpty() ? 0 : entry.file.importance;
    }

    private String read(Uri uri) throws IOException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("could not open file");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private Uri create(Note note) throws IOException {
        String name = note.name != null ? note.name
                : new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date(note.created)) + ".md";
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/markdown");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
        Uri uri = resolver.insert(collection(), values);
        if (uri == null) throw new IOException("could not create file");
        return uri;
    }

    private void overwrite(Uri uri, String content) throws IOException {
        try (OutputStream out = resolver.openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("could not open file");
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}
