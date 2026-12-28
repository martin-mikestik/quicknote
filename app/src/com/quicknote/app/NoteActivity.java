package com.quicknote.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ContentUris;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The note screen: text field above, gesture field below.
 * Launching reads nothing from storage; all storage work is off the main thread.
 *
 * The note is editable only while the keyboard is up. Hiding the keyboard makes it read-only,
 * and only the refocus action (or a new launch) makes it editable again.
 */
public class NoteActivity extends Activity 
        implements GesturePad.Listener, VolumeButtons.Listener {
    /** Shows this stored note instead of a new one. */
    static final String EXTRA_NOTE_ID = "note_id";

    private static final String TAG = "QuickNote";
    private static final long AUTOSAVE_DELAY_MS = 400;
    private static final long MESSAGE_MS = 2000;

    private static final ExecutorService IO = NoteStore.IO;
    private static boolean processUsed;
    /**
     * Tags that previous notes must have at least one of; empty for all notes. Kept for as long
     * as the app is in memory, so launching never reads it.
     */
    private static final List<String> filter = new ArrayList<>();

    private NoteStore store;
    private Note note;
    private int importance = ImportanceDrag.MIN;
    private ArrayList<String> tags = new ArrayList<>();
    private Tags tagRegistry; // made when first needed
    private long ignoreKeyboardUntil;
    private boolean dirty;
    private boolean editing;
    private boolean editOnResume;

    private OverlayLayout root;
    private EditText input;
    private TextView status;
    private VolumeButtons volumeButtons;
    private HoldRing ring;
    private GesturePad gestureField;
    private final Runnable autosave = this::save;
    private final Runnable showInfo = this::showInfo;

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

        Fonts.prepare(this);
        store = NoteStore.get(this);
        if (state != null && state.containsKey("created")) {
            String uri = state.getString("uri");
            note = new Note(state.getLong("created"), state.getString("name"),
                    state.getString("otherFields", ""), uri == null ? null : Uri.parse(uri));
            importance = state.getInt("importance");
            ArrayList<String> saved = state.getStringArrayList("tags");
            if (saved != null) tags = saved;
        } else {
            note = Note.fresh();
            editOnResume = true;
        }

        getWindow().setDecorFitsSystemWindows(false);
        buildUi();
        setContentView(root);
        setEditing(editOnResume);
        if (state == null && !showRequestedNote(getIntent())) takeShared(getIntent());
    }

    private void buildUi() {
        GradientDrawable border = new GradientDrawable();
        border.setColor(0xFF1E1E1E);
        border.setCornerRadius(dp(14));
        border.setStroke(dp(1.5f), 0xFF6A6A6A);

        LinearLayout textField = new LinearLayout(this);
        textField.setOrientation(LinearLayout.VERTICAL);
        textField.setBackground(border);
        textField.setPadding(dp(16), dp(12), dp(16), dp(10));

        input = new EditText(this);
        input.setId(android.R.id.edit); // an id lets Android restore the text
        input.setBackground(null);
        input.setPadding(0, 0, 0, 0);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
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
        textField.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        status = new TextView(this);
        status.setTextSize(13);
        status.setSingleLine();
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setTextColor(0xFFB0B0B0);
        status.setPadding(0, dp(8), 0, 0);
        textField.addView(status);
        showInfo();

        ring = new HoldRing(this, textField);
        gestureField = new GesturePad(this, this);
        applyFonts();
        root = new OverlayLayout(this, textField, gestureField, ring,
                this::onKeyboardHidden);
        volumeButtons = new VolumeButtons(root, this);
    }

    private void applyFonts() {
        input.setTypeface(Fonts.get(this, Fonts.Use.NOTES));
        Typeface face = Fonts.get(this, Fonts.Use.INTERFACE);
        status.setTypeface(face);
        gestureField.setTypeface(face);
    }

    // Editing and read-only

    private void setEditing(boolean on) {
        editing = on;
        input.setFocusable(on);
        input.setFocusableInTouchMode(on);
        input.setCursorVisible(on);
        input.setLongClickable(on); // no text selection while read-only
        if (on) {
            root.expectKeyboard();
            input.requestFocus();
            if (hasWindowFocus()) showKeyboard(); // otherwise shown once the window gets focus
        }
    }

    private void showKeyboard() {
        // Posted, so the text field is already connected to the keyboard service.
        input.post(() -> {
            if (editing) getSystemService(InputMethodManager.class).showSoftInput(input, 0);
        });
    }

    private void onKeyboardHidden() {
        // Without window focus it was not the user who hid it, such as when the notification
        // shade opens. It comes back along with the focus.
        if (hasWindowFocus() && SystemClock.uptimeMillis() > ignoreKeyboardUntil) setEditing(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Back from a dialog that had its own keyboard: that one closing is not the user's doing.
        if (hasFocus) ignoreKeyboardUntil = SystemClock.uptimeMillis() + 600;
        if (hasFocus && editing) showKeyboard();
        if (!hasFocus) volumeButtons.cancel(); // the release may go to another window
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFonts(); // does nothing unless they were changed in settings
        if (editOnResume) {
            editOnResume = false;
            setEditing(true);
        }
    }

    // Gestures and buttons

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return volumeButtons.handle(event) || super.dispatchKeyEvent(event);
    }

    @Override
    public boolean isAssigned(Trigger trigger) {
        return actionFor(trigger) != Action.NONE;
    }

    @Override
    public Action actionFor(Trigger trigger) {
        return new TriggerSettings(this).get(trigger);
    }

    @Override
    public void onGesture(Trigger gesture) {
        if (gesture == null) flash("Gesture not recognized");
        else onTrigger(gesture);
    }

    @Override
    public void onTrigger(Trigger trigger) {
        switch (actionFor(trigger)) {
            case SEND:
                send();
                break;
            case REFOCUS:
                input.setSelection(input.length());
                setEditing(true);
                input.setSelection(input.length());
                break;
            case RANDOM:
                whenUnlocked(() -> showStored(current -> store.random(current), "No other notes yet",
                        OverlayLayout.Push.RIGHT));
                break;
            case PREVIOUS:
                whenUnlocked(() -> {
                    List<String> only = new ArrayList<>(filter);
                    showStored(current -> store.previous(current, only),
                            only.isEmpty() ? "No previous note" : "No previous note with these tags",
                            OverlayLayout.Push.LEFT);
                });
                break;
            case FILTER:
                TagDialogs.filter(this, tags(), filter, chosen -> {
                    filter.clear();
                    filter.addAll(chosen);
                    showInfo();
                    flash(chosen.isEmpty() ? "Showing all notes" : "Filter on");
                });
                break;
            case FIND_TAG:
                TagDialogs.find(this, tags(), this::hasTag, this::toggleTag);
                break;
            case CREATE_TAG:
                TagDialogs.create(this, tags(), "", tag -> {
                    if (!hasTag(tag.name)) toggleTag(tag.name);
                });
                break;
            case CLOSE:
                close();
                break;
            case SETTINGS:
                // A new task, so settings outlive the lock screen window, which closes when hidden.
                whenUnlocked(() -> startActivity(new Intent(this, SettingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                break;
            default:
                flash(trigger.symbol + "  " + trigger.label + ": not assigned");
        }
    }

    @Override
    public int getImportance() {
        return importance;
    }

    @Override
    public void onImportance(int value) {
        importance = value;
        showInfo();
        changed();
    }

    // Tags

    private Tags tags() {
        if (tagRegistry == null) tagRegistry = new Tags(this);
        return tagRegistry;
    }

    @Override
    public List<String> tagChoices() {
        return tags().names();
    }

    @Override
    public boolean hasTag(String name) {
        for (String t : tags) if (TagSearch.key(t).equals(TagSearch.key(name))) return true;
        return false;
    }

    @Override
    public int tagColor(String name) {
        return tags().colorOf(name);
    }

    @Override
    public float tagStepDp() {
        return store.getTagStepDp();
    }

    @Override
    public void onTagChosen(String name) {
        toggleTag(name);
    }

    private void toggleTag(String name) {
        if (hasTag(name)) {
            tags.removeIf(t -> TagSearch.key(t).equals(TagSearch.key(name)));
        } else {
            tags.add(name);
            tags().touch(name);
        }
        showInfo();
        changed();
    }

    /** Importance and tags, under the text. */
    private void showInfo() {
        status.removeCallbacks(showInfo);
        android.text.SpannableStringBuilder info = new android.text.SpannableStringBuilder("Importance " + importance);
        // no need to read the tags at launch, when there are none
        if (!tags.isEmpty()) info.append("   ").append(tags().labels(tags));
        if (!filter.isEmpty()) {
            int start = info.length();
            info.append("   ⏴ only ");
            info.setSpan(new android.text.style.ForegroundColorSpan(0xFF8A8A8A), start, info.length(), 0);
            info.append(tags().labels(filter));
        }
        status.setText(info);
    }

    /** Shows a message in place of the importance for a moment. */
    private void flash(String message) {
        status.removeCallbacks(showInfo);
        status.setText(message);
        status.postDelayed(showInfo, MESSAGE_MS);
    }

    /** The note's tag colors as r, g, b from 0 to 1, for the smoke. */
    private float[] smokeColors() {
        if (tags.isEmpty()) return SmokeView.NO_TAGS;
        float[] rgb = new float[tags.size() * 3];
        for (int i = 0; i < tags.size(); i++) {
            int c = tags().colorOf(tags.get(i));
            rgb[i * 3] = Color.red(c) / 255f;
            rgb[i * 3 + 1] = Color.green(c) / 255f;
            rgb[i * 3 + 2] = Color.blue(c) / 255f;
        }
        return rgb;
    }

    /** Stores the note and sends it off the top. If storing fails, it stays on screen. */
    private void send() {
        if (isBlank()) { // nothing to store, but it still goes
            input.removeCallbacks(autosave);
            dirty = false;
            root.smoke(OverlayLayout.Push.UP, smokeColors());
            root.pushTextField(OverlayLayout.Push.UP);
            setNote(Note.fresh(), ImportanceDrag.MIN, new ArrayList<>(), "");
            return;
        }
        afterSaving(() -> {
            showInfo();
            root.smoke(OverlayLayout.Push.UP, smokeColors());
            root.pushTextField(OverlayLayout.Push.UP);
            setNote(Note.fresh(), ImportanceDrag.MIN, new ArrayList<>(), "");
        });
    }

    /** A new note with nothing written: there is nothing to store or delete. */
    private boolean isBlank() {
        return note.uri == null && input.getText().toString().trim().isEmpty();
    }

    // Deleting

    @Override
    public long onDeleteStarted() {
        long hold = store.getDeleteTenths() * 100L;
        ring.start(hold, store.getHoldStyle());
        return hold;
    }

    @Override
    public void onDeleteStopped() {
        ring.stop();
    }

    @Override
    public void onDelete() {
        Note target = note;
        input.removeCallbacks(autosave);
        dirty = false;
        if (isBlank()) { // nothing stored to delete, but it still goes
            root.deleteTextField(store.getDeleteStyle(), smokeColors());
            setNote(Note.fresh(), ImportanceDrag.MIN, new ArrayList<>(), "");
            return;
        }
        IO.execute(() -> {
            String message;
            boolean deleted = false;
            try {
                message = store.delete(target) ? "Deleted" : "Deleted here, but not in Obsidian";
                deleted = true;
            } catch (RuntimeException e) {
                Log.e(TAG, "Cannot delete", e);
                message = "Could not delete";
            }
            boolean done = deleted;
            String result = message;
            runOnUiThread(() -> {
                if (note != target) return;
                if (done) {
                    root.deleteTextField(store.getDeleteStyle(), smokeColors()); // in the note's colors
                    showInfo();
                    setNote(Note.fresh(), ImportanceDrag.MIN, new ArrayList<>(), "");
                } else {
                    changed(); // keep whatever was not saved yet
                }
                flash(result);
            });
        });
    }

    // Stored notes

    private interface Loader {
        /** Runs on the IO thread. Returns null if there is no such note. */
        NoteStore.Stored load(Note current) throws Exception;
    }

    /** Saves the current note, then replaces it with a stored one, read-only until refocused. */
    private void showStored(Loader loader, String noneMessage, OverlayLayout.Push direction) {
        afterSaving(() -> {
            Note current = note;
            IO.execute(() -> {
                NoteStore.Stored stored = null;
                String message = noneMessage;
                try {
                    stored = loader.load(current);
                } catch (Exception e) {
                    Log.e(TAG, "Cannot load a note", e);
                    message = "Could not load a note";
                }
                NoteStore.Stored result = stored;
                String problem = message;
                runOnUiThread(() -> {
                    if (note != current || dirty) return; // the user moved on
                    if (result == null) {
                        flash(problem);
                        return;
                    }
                    WindowInsetsController insets = root.getWindowInsetsController();
                    if (insets != null) insets.hide(WindowInsets.Type.ime());
                    root.smoke(direction, smokeColors()); // in the leaving note's colors
                    showInfo();
                    root.pushTextField(direction);
                    setEditing(false);
                    setNote(result.note, result.file.importance, result.file.tags, result.file.body);
                    input.scrollTo(0, 0);
                    IO.execute(() -> store.shown(result));
                });
            });
        });
    }

    /** True while the phone asks for an unlock on this window's behalf. */
    protected boolean unlocking;

    /**
     * Runs the action now, or after an unlock if this window is over the lock screen:
     * stored notes and settings stay private until the phone is unlocked.
     */
    private void whenUnlocked(Runnable action) {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null || !keyguard.isKeyguardLocked()) {
            action.run();
            return;
        }
        unlocking = true;
        keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                unlocking = false;
                if (!isFinishing()) action.run();
            }

            @Override
            public void onDismissCancelled() {
                unlocking = false;
                onUnlockAbandoned();
            }

            @Override
            public void onDismissError() {
                unlocking = false;
                onUnlockAbandoned();
            }
        });
    }

    /** The unlock asked for by whenUnlocked did not happen. */
    protected void onUnlockAbandoned() { }

    /** Text shared from another app becomes the new note's text. */
    private void takeShared(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String text = shared == null ? "" : shared.toString().trim();
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        subject = subject == null ? "" : subject.trim();
        StringBuilder note = new StringBuilder();
        // Browsers send the page title as the subject and the link as the text.
        if (!subject.isEmpty() && !text.contains(subject)) note.append(subject);
        if (!text.isEmpty()) note.append(note.length() > 0 ? "\n" : "").append(text);
        if (note.length() == 0) return;
        note.append('\n'); // ready to add a thought below it
        input.setText(note);
        input.setSelection(input.length());
        changed();
    }

    /** Handles a note picked in the history screen. Returns false if none was. */
    private boolean showRequestedNote(Intent intent) {
        long id = intent.getLongExtra(EXTRA_NOTE_ID, -1);
        if (id < 0) return false;
        editOnResume = false;
        setEditing(false);
        if (note.uri == null || ContentUris.parseId(note.uri) != id) {
            showStored(current -> store.load(id), "That note is gone", OverlayLayout.Push.RIGHT);
        }
        return true;
    }

    private void setNote(Note newNote, int newImportance, List<String> newTags, String text) {
        volumeButtons.cancelDelete(); // it was meant for the old note
        note = newNote;
        importance = newImportance;
        tags = new ArrayList<>(newTags);
        input.setText(text);
        showInfo();
        input.removeCallbacks(autosave);
        dirty = false;
    }

    /** Hides rather than finishes, so the next launch can reuse this window. */
    private void close() {
        save();
        moveTaskToBack(true);
    }

    @Override
    public void onBackPressed() {
        close();
    }

    // Saving

    private void changed() {
        dirty = true;
        input.removeCallbacks(autosave);
        input.postDelayed(autosave, AUTOSAVE_DELAY_MS);
    }

    private void save() {
        input.removeCallbacks(autosave);
        if (!dirty) return;
        dirty = false;
        String text = input.getText().toString();
        int savedImportance = importance;
        List<String> savedTags = new ArrayList<>(tags);
        Note target = note;
        IO.execute(() -> {
            try {
                store.save(target, savedImportance, savedTags, text);
                target.saveFailed = false;
            } catch (Exception e) {
                Log.e(TAG, "Save failed", e);
                target.saveFailed = true;
                runOnUiThread(() -> {
                    if (note == target) dirty = true; // retry on the next save
                    Toast.makeText(this, "Note NOT saved: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    /** Saves, then runs next on the main thread, unless saving failed. */
    private void afterSaving(Runnable next) {
        save();
        Note target = note;
        IO.execute(() -> runOnUiThread(() -> {
            if (note != target || target.saveFailed) return;
            if (dirty) afterSaving(next); // typed in the meantime
            else {
                next.run();
                pushToVault();
            }
        }));
    }

    /** Copies changed notes to Obsidian. Done when leaving a note, not on every autosave. */
    private void pushToVault() {
        IO.execute(() -> {
            try {
                store.vault.pushChanged(store);
            } catch (Exception e) {
                Log.e(TAG, "Cannot push to vault", e);
                runOnUiThread(() -> Toast.makeText(this,
                        "Saved, but not pushed to Obsidian. Will try again.", Toast.LENGTH_LONG).show());
            }
        });
    }

    // Lifecycle

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        measureNextFrame();
    }

    /** Launched again while still in memory: start a fresh note in the existing window. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (showRequestedNote(intent)) return;
        beginTiming("hot", SystemClock.uptimeMillis());
        save();
        setNote(Note.fresh(), ImportanceDrag.MIN, new ArrayList<>(), "");
        takeShared(intent);
        editOnResume = true;
        measureNextFrame();
    }

    @Override
    protected void onPause() {
        super.onPause();
        editOnResume = editing;
        volumeButtons.cancel();
        save();
        pushToVault();
        root.releaseSmoke();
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
        out.putString("name", note.name);
        out.putString("otherFields", note.otherFields);
        out.putInt("importance", importance);
        out.putStringArrayList("tags", tags);
        if (note.uri != null) out.putString("uri", note.uri.toString());
    }

    // Launch timing, in logcat only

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
