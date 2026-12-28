package com.quicknote.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** All settings. Loaded only when opened. */
public final class SettingsActivity extends Activity {
    private static final int PICK_VAULT = 1;

    private TriggerSettings settings;
    private Vault vault;
    private TextView vaultName;
    private TextView folderName;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new TriggerSettings(this);
        NoteStore store = NoteStore.get(this);
        vault = store.vault;
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(24), dp(16), dp(24), dp(24));
        list.addView(text("Settings", 28, 0xFFFFFFFF));
        list.addView(section("Fonts"));
        list.addView(fontRow("Interface", Fonts.Use.INTERFACE));
        list.addView(fontRow("Notes", Fonts.Use.NOTES));
        list.addView(section("Gestures"));
        list.addView(row("↑↓", "Up, then down", text("Importance (fixed)", 14, 0xFF8A8A8A)));
        list.addView(row("←→", "Left, then right", text("Pick a tag (fixed)", 14, 0xFF8A8A8A)));
        for (Trigger t : Trigger.values()) if (!t.isButton()) list.addView(row(t));
        list.addView(section("Volume buttons"));
        for (Trigger t : Trigger.values()) if (t.isButton()) list.addView(row(t));
        list.addView(row("−", "Volume down, hold", text("Delete note (fixed)", 14, 0xFF8A8A8A)));
        TextView seconds = text(tenths(store.getDeleteTenths()), 14, 0xFFFFC94D);
        LinearLayout secondsRow = row("", "Seconds to hold to delete", seconds);
        secondsRow.setOnClickListener(v -> chooseHold(store, seconds));
        list.addView(secondsRow);
        TextView holdStyle = text(store.getHoldStyle().label, 14, 0xFFFFC94D);
        LinearLayout holdStyleRow = row("", "While holding", holdStyle);
        holdStyleRow.setOnClickListener(v -> chooseHoldStyle(store, holdStyle));
        list.addView(holdStyleRow);
        TextView deleteStyle = text(store.getDeleteStyle().label, 14, 0xFFFFC94D);
        LinearLayout deleteStyleRow = row("", "Delete animation", deleteStyle);
        deleteStyleRow.setOnClickListener(v -> chooseDeleteStyle(store, deleteStyle));
        list.addView(deleteStyleRow);

        list.addView(section("Tags (tap one to change its color)"));
        TextView sensitivity = text(sensitivityLabel(store.getTagSensitivity()), 14, 0xFFFFC94D);
        LinearLayout sensitivityRow = row("", "Tag picker sensitivity", sensitivity);
        sensitivityRow.setOnClickListener(v -> chooseSensitivity(store, sensitivity));
        list.addView(sensitivityRow);
        addTagRows(list);

        list.addView(section("Obsidian"));
        vaultName = text("", 14, 0xFFFFC94D);
        LinearLayout vaultRow = row("", "Vault", vaultName);
        vaultRow.setOnClickListener(v -> chooseVault());
        list.addView(vaultRow);
        folderName = text("", 14, 0xFFFFC94D);
        LinearLayout folderRow = row("", "Folder for notes", folderName);
        folderRow.setOnClickListener(v -> {
            if (vault.isConnected()) chooseFolder(new ArrayList<>(Collections.singletonList(vault.root())));
            else toast("Choose a vault first");
        });
        list.addView(folderRow);
        showVault();

        list.addView(section("History"));
        LinearLayout open = row("", "View history", text("", 14, 0));
        open.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        list.addView(open);
        TextView limit = text(Integer.toString(store.getHistoryLimit()), 14, 0xFFFFC94D);
        LinearLayout limitRow = row("", "Notes to remember", limit);
        limitRow.setOnClickListener(v -> chooseNumber("Notes to remember",
                NoteStore.MAX_HISTORY_LIMIT, limit,
                n -> NoteStore.IO.execute(() -> store.setHistoryLimit(n))));
        list.addView(limitRow);

        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list); // an id lets Android restore the position
        scroll.setFillViewport(true);
        scroll.addView(list);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);
    }

    private LinearLayout row(Trigger t) {
        TextView action = text("", 14, 0);
        showAction(action, settings.get(t));
        LinearLayout row = row(t.symbol, t.label, action);
        row.setOnClickListener(v -> choose(t, action));
        return row;
    }

    private LinearLayout row(String symbol, String label, TextView action) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, dp(14));
        if (!symbol.isEmpty()) {
            row.addView(text(symbol, 18, 0xFFFFC94D),
                    new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        row.addView(text(label, 16, 0xFFFFFFFF),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(action);
        return row;
    }

    private void showAction(TextView view, Action action) {
        view.setText(action.label);
        view.setTextColor(action == Action.NONE ? 0xFF8A8A8A : 0xFFFFC94D);
    }

    private void choose(Trigger t, TextView view) {
        Action[] actions = Action.values();
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) labels[i] = actions[i].label;
        show(new AlertDialog.Builder(this)
                .setTitle(t.symbol + "  " + t.label)
                .setSingleChoiceItems(labels, settings.get(t).ordinal(), (dialog, which) -> {
                    if (settings.set(t, actions[which])) {
                        showAction(view, actions[which]);
                    } else {
                        Toast.makeText(this, "Assign \"Open settings\" to another gesture first",
                                Toast.LENGTH_LONG).show();
                    }
                    dialog.dismiss();
                }));
    }

    private void chooseNumber(String title, int max, TextView view, IntConsumer save) {
        EditText number = new EditText(this);
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setText(view.getText());
        number.selectAll();
        show(new AlertDialog.Builder(this)
                .setTitle(title + " (1 to " + max + ")")
                .setView(number)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    int value;
                    try {
                        value = Integer.parseInt(number.getText().toString());
                    } catch (NumberFormatException e) {
                        value = 0;
                    }
                    if (value < 1 || value > max) {
                        toast("Not changed: enter 1 to " + max);
                        return;
                    }
                    view.setText(Integer.toString(value));
                    save.accept(value);
                }));
    }

    // Obsidian

    private void showVault() {
        boolean connected = vault.isConnected();
        vaultName.setText(connected ? vault.vaultName() : "Not set");
        vaultName.setTextColor(connected ? 0xFFFFC94D : 0xFF8A8A8A);
        folderName.setText(!connected ? "" : vault.folderName().isEmpty() ? "Top of vault" : vault.folderName());
    }

    private void chooseVault() {
        if (!vault.isConnected()) {
            pickVault();
            return;
        }
        show(new AlertDialog.Builder(this)
                .setTitle(vault.vaultName())
                .setItems(new String[] {"Choose another vault", "Stop pushing notes"}, (dialog, which) -> {
                    if (which == 0) pickVault();
                    else background(vault::disconnect, this::showVault);
                }));
    }

    private void pickVault() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_VAULT);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_VAULT || result != RESULT_OK || data == null || data.getData() == null) return;
        boolean[] looksRight = new boolean[1];
        background(() -> {
            vault.connect(data.getData());
            for (Vault.Folder f : vault.foldersIn(vault.root().id)) {
                looksRight[0] |= f.name.equals(".obsidian");
            }
        }, () -> {
            showVault();
            if (!looksRight[0]) toast("No Obsidian settings found there. Is this the vault's main folder?");
            chooseFolder(new ArrayList<>(Collections.singletonList(vault.root())));
        });
    }

    /** Browses folders inside the vault. The path starts with the vault itself. */
    private void chooseFolder(List<Vault.Folder> path) {
        Vault.Folder here = path.get(path.size() - 1);
        List<Vault.Folder> folders = new ArrayList<>();
        background(() -> {
            for (Vault.Folder f : vault.foldersIn(here.id)) if (!f.name.startsWith(".")) folders.add(f);
        }, () -> {
            if (isFinishing() || isDestroyed()) return;
            String[] names = new String[folders.size()];
            for (int i = 0; i < names.length; i++) names[i] = folders.get(i).name + " ›";
            StringBuilder inside = new StringBuilder();
            for (Vault.Folder f : path.subList(1, path.size())) {
                inside.append(inside.length() == 0 ? "" : "/").append(f.name);
            }
            AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                    .setTitle(here.name)
                    .setItems(names, (d, which) -> {
                        path.add(folders.get(which));
                        chooseFolder(path);
                    })
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Push notes here", (d, which) -> background(
                            () -> vault.setFolder(here.id, inside.toString()), this::showVault));
            if (path.size() > 1) {
                dialog.setNeutralButton("Up", (d, which) -> {
                    path.remove(path.size() - 1);
                    chooseFolder(path);
                });
            }
            show(dialog);
        });
    }

    private interface Work {
        void run() throws Exception;
    }

    /** Runs work on the IO thread, then done on the main thread, or reports the failure. */
    private void background(Work work, Runnable done) {
        NoteStore.IO.execute(() -> {
            try {
                work.run();
                runOnUiThread(done);
            } catch (Exception e) {
                Log.e("QuickNote", "Vault settings failed", e);
                runOnUiThread(() -> {
                    showVault();
                    toast("That did not work: " + e.getMessage());
                });
            }
        });
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // Fonts

    private LinearLayout fontRow(String label, Fonts.Use use) {
        AppFont chosen = Fonts.chosen(this, use);
        TextView name = text(chosen.label, 14, 0xFFFFC94D);
        name.setTypeface(Fonts.load(this, chosen));
        LinearLayout row = row("", label, name);
        row.setOnClickListener(v -> chooseFont(label, use));
        return row;
    }

    /** Lists the fonts, each name written in its own font. */
    private void chooseFont(String label, Fonts.Use use) {
        AppFont[] fonts = AppFont.values();
        String[] names = new String[fonts.length];
        for (int i = 0; i < names.length; i++) names[i] = fonts[i].label;
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_single_choice, names) {
            @Override
            public View getView(int i, View reused, ViewGroup parent) {
                TextView view = (TextView) super.getView(i, reused, parent);
                view.setTypeface(Fonts.load(SettingsActivity.this, fonts[i]));
                return view;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle(label + " font")
                .setSingleChoiceItems(adapter, Fonts.chosen(this, use).ordinal(), (dialog, which) -> {
                    Fonts.choose(this, use, fonts[which]);
                    dialog.dismiss();
                    recreate(); // redraws this screen in the new font
                })
                .show();
    }

    /** Shows a dialog in the interface font. */
    private void show(AlertDialog.Builder builder) {
        Fonts.style(this, builder.show());
    }

    private static String tenths(int value) {
        return value / 10 + "." + value % 10;
    }

    /** Hold time for deleting, to a tenth of a second. */
    private void chooseHold(NoteStore store, TextView view) {
        EditText number = new EditText(this);
        number.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        number.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
        number.setText(view.getText());
        number.selectAll();
        String range = tenths(NoteStore.MIN_DELETE_TENTHS) + " to " + tenths(NoteStore.MAX_DELETE_TENTHS);
        show(new AlertDialog.Builder(this)
                .setTitle("Seconds to hold (" + range + ")")
                .setView(number)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    int value;
                    try {
                        value = (int) Math.round(
                                Double.parseDouble(number.getText().toString().replace(',', '.')) * 10);
                    } catch (NumberFormatException e) {
                        value = 0;
                    }
                    if (value < NoteStore.MIN_DELETE_TENTHS || value > NoteStore.MAX_DELETE_TENTHS) {
                        toast("Not changed: enter " + range);
                        return;
                    }
                    view.setText(tenths(value));
                    store.setDeleteTenths(value);
                }));
    }

    private static String sensitivityLabel(int level) {
        return level + " of " + NoteStore.TAG_SENSITIVITY_LEVELS;
    }

    private void chooseHoldStyle(NoteStore store, TextView view) {
        HoldRing.Style[] styles = HoldRing.Style.values();
        String[] labels = new String[styles.length];
        for (int i = 0; i < styles.length; i++) labels[i] = styles[i].label;
        show(new AlertDialog.Builder(this)
                .setTitle("While holding to delete")
                .setSingleChoiceItems(labels, store.getHoldStyle().ordinal(), (dialog, which) -> {
                    store.setHoldStyle(styles[which]);
                    view.setText(styles[which].label);
                    dialog.dismiss();
                }));
    }

    private void chooseDeleteStyle(NoteStore store, TextView view) {
        DeleteEffects.Style[] styles = DeleteEffects.Style.values();
        String[] labels = new String[styles.length];
        for (int i = 0; i < styles.length; i++) labels[i] = styles[i].label;
        show(new AlertDialog.Builder(this)
                .setTitle("Delete animation")
                .setSingleChoiceItems(labels, store.getDeleteStyle().ordinal(), (dialog, which) -> {
                    store.setDeleteStyle(styles[which]);
                    view.setText(styles[which].label);
                    dialog.dismiss();
                }));
    }

    private void chooseSensitivity(NoteStore store, TextView view) {
        int levels = NoteStore.TAG_SENSITIVITY_LEVELS;
        String[] labels = new String[levels];
        for (int i = 0; i < levels; i++) {
            labels[i] = (i + 1) + (i == 0 ? "  (long slide per tag)" : i == levels - 1 ? "  (short slide per tag)"
                    : i == 2 ? "  (default)" : "");
        }
        show(new AlertDialog.Builder(this)
                .setTitle("Tag picker sensitivity")
                .setSingleChoiceItems(labels, store.getTagSensitivity() - 1, (dialog, which) -> {
                    store.setTagSensitivity(which + 1);
                    view.setText(sensitivityLabel(which + 1));
                    dialog.dismiss();
                }));
    }

    // Tags

    private void addTagRows(LinearLayout list) {
        Tags tags = new Tags(this);
        for (Tags.Tag tag : tags.all()) {
            TextView chip = text("", 16, 0xFFFFFFFF);
            chip.setText(tags.label(tag.name));
            TextView swatch = text("●", 18, Tags.color(tag.hue));
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, dp(14), 0, dp(14));
            row.addView(chip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(swatch);
            row.setOnClickListener(v -> TagDialogs.editHue(this, tags, tags.find(tag.name), () -> {
                chip.setText(tags.label(tag.name));
                swatch.setTextColor(tags.colorOf(tag.name));
            }));
            list.addView(row);
        }
        LinearLayout create = row("", "Create tag", text("+", 18, 0xFFFFC94D));
        create.setOnClickListener(v -> TagDialogs.create(this, tags, "", tag -> recreate()));
        list.addView(create);
    }

    private TextView section(String title) {
        TextView view = text(title, 14, 0xFFFFC94D);
        view.setPadding(0, dp(20), 0, dp(4));
        return view;
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Fonts.get(this, Fonts.Use.INTERFACE));
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
