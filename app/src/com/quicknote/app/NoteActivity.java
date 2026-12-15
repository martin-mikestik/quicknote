package com.quicknote.app;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Write-only note box with an importance slider and a gesture pad.
 * Never reads stored notes; all storage work is off the main thread.
 */
public final class NoteActivity extends Activity {
    private static final String TAG = "QuickNote";
    private static final String FOLDER = "Documents/QuickNote";
    private static final long AUTOSAVE_DELAY_MS = 400;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static boolean processUsed;

    /** One file. Its uri is created on the first non-empty save. */
    private static final class Note {
        final long created;
        volatile Uri uri;

        Note(long created, Uri uri) {
            this.created = created;
            this.uri = uri;
        }
    }

    private Note note;
    private boolean dirty;
    private OverlayLayout root;
    private EditText input;
    private TextView status;
    private ImportanceSlider slider;
    private boolean wantKeyboard;
    private final Runnable autosave = this::save;

    private String startKind;
    private long startedAt;

    @Override
    protected void onCreate(Bundle state) {
        long now = SystemClock.uptimeMillis();
        super.onCreate(state);
        if (processUsed) {
            beginTiming("warm", now);
        } else {
            processUsed = true;
            beginTiming("cold", Build.VERSION.SDK_INT >= 33
                    ? Process.getStartRequestedUptimeMillis()
                    : Process.getStartUptimeMillis());
        }

        getWindow().setDecorFitsSystemWindows(false);
        buildUi();
        setContentView(root);
        input.requestFocus();

        if (state != null && state.containsKey("created")) {
            String uri = state.getString("uri");
            note = new Note(state.getLong("created"), uri == null ? null : Uri.parse(uri));
            slider.setValue(state.getInt("importance"));
            showImportance();
        } else {
            note = new Note(System.currentTimeMillis(), null);
        }
    }

    private void buildUi() {
        GradientDrawable border = new GradientDrawable();
        border.setColor(0xFF1E1E1E);
        border.setCornerRadius(dp(14));
        border.setStroke(dp(1.5f), 0xFF6A6A6A);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(border);
        box.setPadding(dp(16), dp(12), dp(16), dp(10));

        input = new EditText(this);
        input.setId(android.R.id.edit); // an id lets Android restore the text
        input.setBackground(null);
        input.setPadding(0, 0, 0, 0);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(5);
        input.setMaxLines(10);
        input.setTextSize(17);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xFF8A8A8A);
        input.setHint("New note");
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                changed();
            }
        });
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(0xFFB0B0B0);
        status.setPadding(0, dp(8), 0, 0);
        box.addView(status);

        slider = new ImportanceSlider(this, value -> {
            showImportance();
            changed();
        });
        showImportance();
        root = new OverlayLayout(this, box, slider, new GesturePad(this, this::onGesture));
    }

    private void showImportance() {
        status.setText("Importance " + slider.getValue());
    }

    private void changed() {
        dirty = true;
        input.removeCallbacks(autosave);
        input.postDelayed(autosave, AUTOSAVE_DELAY_MS);
    }

    private void onGesture(Gesture gesture) {
        if (gesture == null) {
            status.setText("Gesture not recognized");
            return;
        }
        switch (gesture.action) {
            case SEND:
                send();
                break;
            case SETTINGS:
                startActivity(new Intent(this, SettingsActivity.class));
                break;
            default:
                status.setText(gesture.arrows + "  " + gesture.label + ": " + gesture.action.label);
        }
    }

    /** Stores the note, then hides. If storing fails, the note stays on screen. */
    private void send() {
        save();
        Note target = note;
        // Runs after the save above, and after its failure handler if it failed.
        IO.execute(() -> runOnUiThread(() -> {
            if (note != target || dirty) return;
            startNewNote();
            moveTaskToBack(true);
        }));
    }

    private void startNewNote() {
        note = new Note(System.currentTimeMillis(), null);
        input.setText("");
        slider.setValue(ImportanceSlider.MIN);
        showImportance();
        input.removeCallbacks(autosave);
        dirty = false;
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        measureNextFrame();
    }

    /** Launched again while still in memory: start a fresh note in the existing window. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        beginTiming("hot", SystemClock.uptimeMillis());
        save();
        startNewNote();
        input.requestFocus();
        wantKeyboard = true;
        measureNextFrame();
    }

    /** The keyboard may have been dismissed before the last note was sent. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && wantKeyboard) {
            wantKeyboard = false;
            root.getWindowInsetsController().show(WindowInsets.Type.ime());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Already out of sight: wait briefly so the write lands before Android may kill us.
        try {
            IO.submit(() -> { }).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "Save still running", e);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("created", note.created);
        out.putInt("importance", slider.getValue());
        if (note.uri != null) out.putString("uri", note.uri.toString());
    }

    /** Hide rather than finish, so the next launch can reuse this window. */
    @Override
    public void onBackPressed() {
        save();
        moveTaskToBack(true);
    }

    private void save() {
        input.removeCallbacks(autosave);
        if (!dirty) return;
        dirty = false;
        String text = input.getText().toString();
        int importance = slider.getValue();
        Note target = note;
        ContentResolver resolver = getApplicationContext().getContentResolver();
        IO.execute(() -> {
            try {
                write(resolver, target, importance, text);
            } catch (Exception e) {
                Log.e(TAG, "Save failed", e);
                runOnUiThread(() -> {
                    if (note == target) dirty = true; // retry on the next save
                    Toast.makeText(this, "Note NOT saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static void write(ContentResolver resolver, Note note, int importance, String text)
            throws IOException {
        if (text.trim().isEmpty()) { // nothing written, or everything erased again
            if (note.uri != null) resolver.delete(note.uri, null, null);
            note.uri = null;
            return;
        }
        String content = "---\nimportance: " + importance + "\n---\n\n" + text;
        if (note.uri == null) note.uri = create(resolver, note);
        try {
            overwrite(resolver, note.uri, content);
        } catch (FileNotFoundException e) { // deleted behind our back
            note.uri = create(resolver, note);
            overwrite(resolver, note.uri, content);
        }
    }

    private static Uri create(ContentResolver resolver, Note note) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date(note.created)) + ".md");
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/markdown");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
        Uri uri = resolver.insert(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) throw new IOException("could not create file");
        return uri;
    }

    private static void overwrite(ContentResolver resolver, Uri uri, String text) throws IOException {
        try (OutputStream out = resolver.openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("could not open file");
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void beginTiming(String kind, long start) {
        startKind = kind;
        startedAt = start;
    }

    private void measureNextFrame() {
        String kind = startKind;
        long start = startedAt;
        root.getViewTreeObserver().registerFrameCommitCallback(() ->
                Log.i(TAG, kind + " start: " + (SystemClock.uptimeMillis() - start) + " ms"));
        root.invalidate();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
