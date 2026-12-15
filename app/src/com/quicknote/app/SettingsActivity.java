package com.quicknote.app;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Lists the gestures and what each one does. Loaded only when opened. */
public final class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(24), dp(16), dp(24), dp(24));
        list.addView(text("Settings", 28, 0xFFFFFFFF));
        TextView section = text("Gestures", 14, 0xFFFFC94D);
        section.setPadding(0, dp(20), 0, dp(4));
        list.addView(section);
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
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, dp(14));
        row.addView(text(g.arrows, 18, 0xFFFFC94D),
                new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(text(g.label, 16, 0xFFFFFFFF),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(text(g.action.label, 14,
                g.action == Gesture.Action.NONE ? 0xFF8A8A8A : 0xFFFFC94D));
        return row;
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
