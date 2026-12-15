package com.quicknote.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Sets what each gesture does. Loaded only when opened. */
public final class SettingsActivity extends Activity {
    private GestureSettings settings;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new GestureSettings(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(24), dp(16), dp(24), dp(24));
        list.addView(text("Settings", 28, 0xFFFFFFFF));
        TextView section = text("Gestures", 14, 0xFFFFC94D);
        section.setPadding(0, dp(20), 0, dp(4));
        list.addView(section);
        list.addView(row("↑↓", "Up, then down", text("Importance (fixed)", 14, 0xFF8A8A8A)));
        for (Gesture g : Gesture.values()) list.addView(row(g));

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

    private LinearLayout row(Gesture g) {
        TextView action = text("", 14, 0);
        showAction(action, settings.get(g));
        LinearLayout row = row(g.arrows, g.label, action);
        row.setOnClickListener(v -> choose(g, action));
        return row;
    }

    private LinearLayout row(String arrows, String label, TextView action) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, dp(14));
        row.addView(text(arrows, 18, 0xFFFFC94D),
                new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(text(label, 16, 0xFFFFFFFF),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(action);
        return row;
    }

    private void showAction(TextView view, Action action) {
        view.setText(action.label);
        view.setTextColor(action == Action.NONE ? 0xFF8A8A8A : 0xFFFFC94D);
    }

    private void choose(Gesture g, TextView view) {
        Action[] actions = Action.values();
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) labels[i] = actions[i].label;
        new AlertDialog.Builder(this)
                .setTitle(g.arrows + "  " + g.label)
                .setSingleChoiceItems(labels, settings.get(g).ordinal(), (dialog, which) -> {
                    if (settings.set(g, actions[which])) {
                        showAction(view, actions[which]);
                    } else {
                        Toast.makeText(this, "Assign \"Open settings\" to another gesture first",
                                Toast.LENGTH_LONG).show();
                    }
                    dialog.dismiss();
                })
                .show();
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
