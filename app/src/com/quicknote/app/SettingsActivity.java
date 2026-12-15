package com.quicknote.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Sets what gestures and buttons do, and the history size. Loaded only when opened. */
public final class SettingsActivity extends Activity {
    private TriggerSettings settings;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new TriggerSettings(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(24), dp(16), dp(24), dp(24));
        list.addView(text("Settings", 28, 0xFFFFFFFF));
        list.addView(section("Gestures"));
        list.addView(row("↑↓", "Up, then down", text("Importance (fixed)", 14, 0xFF8A8A8A)));
        for (Trigger t : Trigger.values()) if (!t.isButton()) list.addView(row(t));
        list.addView(section("Volume buttons"));
        for (Trigger t : Trigger.values()) if (t.isButton()) list.addView(row(t));
        list.addView(section("History"));
        LinearLayout open = row("", "View history", text("", 14, 0));
        open.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        list.addView(open);
        TextView limit = text(Integer.toString(NoteStore.get(this).getHistoryLimit()), 14, 0xFFFFC94D);
        LinearLayout limitRow = row("", "Notes to remember", limit);
        limitRow.setOnClickListener(v -> chooseLimit(limit));
        list.addView(limitRow);

        ScrollView scroll = new ScrollView(this);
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
        new AlertDialog.Builder(this)
                .setTitle(t.symbol + "  " + t.label)
                .setSingleChoiceItems(labels, settings.get(t).ordinal(), (dialog, which) -> {
                    if (settings.set(t, actions[which])) {
                        showAction(view, actions[which]);
                    } else {
                        Toast.makeText(this, "Assign \"Open settings\" to another gesture first",
                                Toast.LENGTH_LONG).show();
                    }
                    dialog.dismiss();
                })
                .show();
    }

    private void chooseLimit(TextView view) {
        EditText number = new EditText(this);
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setText(view.getText());
        number.selectAll();
        new AlertDialog.Builder(this)
                .setTitle("Notes to remember (1 to " + NoteStore.MAX_HISTORY_LIMIT + ")")
                .setView(number)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    int limit;
                    try {
                        limit = Integer.parseInt(number.getText().toString());
                    } catch (NumberFormatException e) {
                        limit = 0;
                    }
                    if (limit < 1 || limit > NoteStore.MAX_HISTORY_LIMIT) {
                        Toast.makeText(this, "Not changed: enter 1 to " + NoteStore.MAX_HISTORY_LIMIT,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    int chosen = limit;
                    view.setText(Integer.toString(chosen));
                    NoteStore store = NoteStore.get(this);
                    NoteStore.IO.execute(() -> store.setHistoryLimit(chosen));
                })
                .show();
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
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
