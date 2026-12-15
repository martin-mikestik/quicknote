package com.quicknote.app;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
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
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Write-only note box. Never reads stored notes; all storage work is off the main thread. */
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
    private FrameLayout root;
    private EditText input;
    private TextView timing;
    private final Runnable autosave = this::save;

    private String startKind;
    private long startedAt;
    private long windowMs;
    private long keyboardMs;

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
        } else {
            note = new Note(System.currentTimeMillis(), null);
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setOnClickListener(v -> close());

        GradientDrawable border = new GradientDrawable();
        border.setColor(0xFF1E1E1E);
        border.setCornerRadius(dp(14));
        border.setStroke(dp(1.5f), 0xFF6A6A6A);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(border);
        box.setPadding(dp(16), dp(12), dp(16), dp(10));
        box.setClickable(true); // taps on the box must not close it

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
                dirty = true;
                input.removeCallbacks(autosave);
                input.postDelayed(autosave, AUTOSAVE_DELAY_MS);
            }
        });
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        timing = new TextView(this);
        timing.setTextSize(11);
        timing.setTextColor(0xFF8A8A8A);
        timing.setPadding(0, dp(8), 0, 0);
        timing.setText(" ");
        box.addView(timing);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        lp.setMargins(dp(16), dp(32), dp(16), 0);
        root.addView(box, lp);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, 0);
            return insets;
        });
        root.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                WindowInsetsAnimation.Callback.DISPATCH_MODE_STOP) {
            @Override
            public WindowInsets onProgress(WindowInsets insets, List<WindowInsetsAnimation> running) {
                return insets;
            }

            @Override
            public void onEnd(WindowInsetsAnimation animation) {
                WindowInsets now = root.getRootWindowInsets();
                if (keyboardMs == 0 && now != null && now.isVisible(WindowInsets.Type.ime())
                        && (animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                    keyboardMs = SystemClock.uptimeMillis() - startedAt;
                    showTiming();
                }
            }
        });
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
        note = new Note(System.currentTimeMillis(), null);
        input.setText("");
        input.removeCallbacks(autosave);
        dirty = false;
        timing.setText(" ");
        input.requestFocus();
        measureNextFrame();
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
        if (note.uri != null) out.putString("uri", note.uri.toString());
    }

    /** Hide rather than finish, so the next launch can reuse this window. */
    private void close() {
        save();
        moveTaskToBack(true);
    }

    private void save() {
        input.removeCallbacks(autosave);
        if (!dirty) return;
        dirty = false;
        String text = input.getText().toString();
        Note target = note;
        ContentResolver resolver = getApplicationContext().getContentResolver();
        IO.execute(() -> {
            try {
                write(resolver, target, text);
            } catch (Exception e) {
                Log.e(TAG, "Save failed", e);
                runOnUiThread(() -> {
                    if (note == target) dirty = true; // retry on the next save
                    Toast.makeText(this, "Note NOT saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static void write(ContentResolver resolver, Note note, String text) throws IOException {
        if (note.uri == null) {
            if (text.trim().isEmpty()) return;
            note.uri = create(resolver, note);
        }
        try {
            overwrite(resolver, note.uri, text);
        } catch (FileNotFoundException e) { // deleted behind our back
            note.uri = create(resolver, note);
            overwrite(resolver, note.uri, text);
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
        windowMs = 0;
        keyboardMs = 0;
    }

    private void measureNextFrame() {
        root.getViewTreeObserver().registerFrameCommitCallback(() -> {
            long now = SystemClock.uptimeMillis();
            root.post(() -> {
                if (windowMs == 0) {
                    windowMs = now - startedAt;
                    showTiming();
                }
            });
        });
        root.invalidate();
    }

    private void showTiming() {
        String text = startKind + " start · box " + (windowMs == 0 ? "…" : windowMs + " ms")
                + " · keyboard " + (keyboardMs == 0 ? "…" : keyboardMs + " ms");
        timing.setText(text);
        Log.i(TAG, text);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
