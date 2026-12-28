package com.quicknote.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.AtomicFile;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Markdown files in Documents/QuickNote, and the history of which were on screen.
 * Call only from the IO thread, except where noted.
 */
final class NoteStore {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final int MAX_HISTORY_LIMIT = 1000;
    private static final String TAG = "QuickNote";
    private static final String FOLDER = "Documents/QuickNote/";
    /** Hold times for deleting, in tenths of a second. Shorter would delete on a short press. */
    static final int MIN_DELETE_TENTHS = 5;
    static final int MAX_DELETE_TENTHS = 300;
    private static final String DELETE_SECONDS = "delete_seconds"; // before tenths were possible
    private static final String DELETE_TENTHS = "delete_tenths";
    /** Finger travel per tag in the tag picker, in dp, for sensitivity 1 to 5. */
    private static final float[] TAG_STEPS_DP = {40, 32, 26, 20, 15};
    static final int TAG_SENSITIVITY_LEVELS = TAG_STEPS_DP.length;
    private static final String TAG_SENSITIVITY = "tag_sensitivity";
    private static final String HISTORY_LIMIT = "history_limit";
    private static final String DELETE_STYLE = "delete_style";
    private static final String HOLD_STYLE = "hold_style";
    private static NoteStore instance;

    static final class Stored {
        final Note note;
        final NoteFile file;
        /** If reached by going back: how much of the history path remains. Otherwise 0. */
        final int pathSize;

        Stored(Note note, NoteFile file, int pathSize) {
            this.note = note;
            this.file = file;
            this.pathSize = pathSize;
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

    private final Context context;
    private final ContentResolver resolver;
    private History history;
    /** Its getters are safe on any thread. */
    final Vault vault;

    private NoteStore(Context context) {
        this.context = context;
        resolver = context.getContentResolver();
        vault = new Vault(context);
    }

    /** Does no work, so it is safe at launch. Main thread only. */
    static NoteStore get(Context context) {
        if (instance == null) instance = new NoteStore(context.getApplicationContext());
        return instance;
    }

    private static Uri collection() {
        return MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    void save(Note note, int importance, List<String> tags, String text) throws IOException {
        if (text.trim().isEmpty()) { // nothing written, or everything erased again
            delete(note);
            return;
        }
        String content = new NoteFile(importance, tags, note.otherFields, text).format();
        Uri before = note.uri;
        if (note.uri == null) note.uri = create(note);
        try {
            overwrite(note.uri, content);
        } catch (FileNotFoundException e) { // deleted behind our back
            note.uri = create(note);
            overwrite(note.uri, content);
        }
        if (!note.uri.equals(before)) opened(note);
        vault.markChanged(ContentUris.parseId(note.uri));
    }

    /** Deletes the stored note, if any. Returns false if only its copy in the vault is left. */
    boolean delete(Note note) {
        if (note.uri == null) return true;
        long id = ContentUris.parseId(note.uri);
        resolver.delete(note.uri, null, null);
        note.uri = null;
        history().remove(id);
        writeHistory();
        try {
            vault.remove(id);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot delete from vault", e);
            return false;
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
                picked.file.otherFields, picked.uri), picked.file, 0);
    }

    /** Reads one note, or returns null if it is gone, empty or unreadable. Any thread. */
    Stored load(long id) {
        Uri uri = ContentUris.withAppendedId(collection(), id);
        try (Cursor c = resolver.query(uri,
                new String[] {MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            NoteFile file = NoteFile.parse(read(uri));
            if (file.body.trim().isEmpty()) return null;
            return new Stored(new Note(System.currentTimeMillis(), c.getString(0),
                    file.otherFields, uri), file, 0);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot read note " + id, e);
            return null;
        }
    }

    /**
     * The note that was on screen before this one, or null. With tags to filter by, only a
     * note with at least one of them counts; others are skipped.
     */
    Stored previous(Note current, List<String> filter) {
        List<Long> path = history().path();
        long currentId = current.uri == null ? -1 : ContentUris.parseId(current.uri);
        for (int i = path.size() - 1; i >= 0; i--) {
            if (path.get(i) == currentId) continue;
            Stored stored = load(path.get(i));
            if (stored != null && TagSearch.anyOf(stored.file.tags, filter)) {
                return new Stored(stored.note, stored.file, i + 1);
            }
        }
        return null;
    }


    /** Records that a note loaded from here is now on screen. */
    void shown(Stored stored) {
        if (stored.pathSize > 0) {
            history().wentBack(stored.pathSize, System.currentTimeMillis());
            writeHistory();
        } else {
            opened(stored.note);
        }
    }

    private void opened(Note note) {
        history().opened(ContentUris.parseId(note.uri), System.currentTimeMillis());
        writeHistory();
    }

    List<History.Visit> visits() {
        return history().log();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Any thread. */
    int getHistoryLimit() {
        return prefs().getInt(HISTORY_LIMIT, History.DEFAULT_LIMIT);
    }

    /** Any thread. */
    int getDeleteTenths() {
        return prefs().getInt(DELETE_TENTHS, prefs().getInt(DELETE_SECONDS, 3) * 10);
    }

    /** Any thread. */
    void setDeleteTenths(int tenths) {
        prefs().edit().putInt(DELETE_TENTHS, tenths).apply();
    }

    /** What shows while volume down is held to delete. Any thread. */
    HoldRing.Style getHoldStyle() {
        String name = prefs().getString(HOLD_STYLE, HoldRing.Style.RING.name());
        for (HoldRing.Style s : HoldRing.Style.values()) if (s.name().equals(name)) return s;
        return HoldRing.Style.RING;
    }

    /** Any thread. */
    void setHoldStyle(HoldRing.Style style) {
        prefs().edit().putString(HOLD_STYLE, style.name()).apply();
    }

    /** How a deleted note leaves the screen. Any thread. */
    DeleteEffects.Style getDeleteStyle() {
        String name = prefs().getString(DELETE_STYLE, DeleteEffects.Style.DUST.name());
        for (DeleteEffects.Style s : DeleteEffects.Style.values()) if (s.name().equals(name)) return s;
        return DeleteEffects.Style.DUST;
    }

    /** Any thread. */
    void setDeleteStyle(DeleteEffects.Style style) {
        prefs().edit().putString(DELETE_STYLE, style.name()).apply();
    }

    /** 1 (least sensitive) to TAG_SENSITIVITY_LEVELS. Any thread. */
    int getTagSensitivity() {
        return Math.max(1, Math.min(TAG_SENSITIVITY_LEVELS, prefs().getInt(TAG_SENSITIVITY, 3)));
    }

    /** Any thread. */
    void setTagSensitivity(int level) {
        prefs().edit().putInt(TAG_SENSITIVITY, level).apply();
    }

    /** Any thread. */
    float getTagStepDp() {
        return TAG_STEPS_DP[getTagSensitivity() - 1];
    }

    void setHistoryLimit(int limit) {
        prefs().edit().putInt(HISTORY_LIMIT, limit).apply();
        history().setLimit(limit);
        writeHistory();
    }

    private AtomicFile historyFile() {
        return new AtomicFile(new File(context.getFilesDir(), "history"));
    }

    private History history() {
        if (history == null) {
            String text = "";
            try {
                text = new String(historyFile().readFully(), StandardCharsets.UTF_8);
            } catch (FileNotFoundException e) {
                // Nothing recorded yet.
            } catch (IOException e) {
                Log.w(TAG, "Cannot read history", e);
            }
            history = History.parse(text, getHistoryLimit());
        }
        return history;
    }

    /** A failure here only loses history, never a note, so it is not reported as a failed save. */
    private void writeHistory() {
        AtomicFile file = historyFile();
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(history.format().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            Log.w(TAG, "Cannot write history", e);
            if (out != null) file.failWrite(out);
        }
    }

    private int weigh(Entry entry) {
        if (entry.file == null) {
            try {
                entry.file = NoteFile.parse(read(entry.uri));
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Cannot read " + entry.name, e);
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
