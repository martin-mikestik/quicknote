package com.quicknote.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Notes that were on screen, latest first. Tapping one shows it. */
public final class HistoryActivity extends Activity {
    private static final class Row {
        final long id;
        final String title;
        final String details;
        final List<String> tags;

        Row(long id, String title, String details, List<String> tags) {
            this.tags = tags;
            this.id = id;
            this.title = title;
            this.details = details;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private TextView heading;
    private Tags tags;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return rows.get(i).id; }

        @Override
        public View getView(int i, View reused, ViewGroup parent) {
            LinearLayout view = (LinearLayout) reused;
            if (view == null) {
                view = new LinearLayout(HistoryActivity.this);
                view.setOrientation(LinearLayout.VERTICAL);
                view.setPadding(dp(24), dp(12), dp(24), dp(12));
                TextView title = text(16, 0xFFFFFFFF);
                title.setTypeface(Fonts.get(HistoryActivity.this, Fonts.Use.NOTES));
                title.setSingleLine();
                title.setEllipsize(TextUtils.TruncateAt.END);
                view.addView(title);
                view.addView(text(13, 0xFF8A8A8A));
            }
            ((TextView) view.getChildAt(0)).setText(rows.get(i).title);
            Row row = rows.get(i);
            ((TextView) view.getChildAt(1)).setText(row.tags.isEmpty() ? row.details
                    : new SpannableStringBuilder(row.details).append("  ").append(tags.labels(row.tags)));
            return view;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        tags = new Tags(this);
        heading = text(28, 0xFFFFFFFF);
        heading.setText("History");
        heading.setPadding(dp(24), dp(16), dp(24), dp(12));

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> startActivity(
                new Intent(this, NoteActivity.class).putExtra(NoteActivity.EXTRA_NOTE_ID, id)));

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.addView(heading);
        screen.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        screen.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(screen);

        NoteStore store = NoteStore.get(this);
        NoteStore.IO.execute(() -> {
            List<History.Visit> visits = store.visits();
            // Reading many notes can take a while; do not hold up saving.
            new Thread(() -> load(store, visits)).start();
        });
    }

    private void load(NoteStore store, List<History.Visit> visits) {
        List<Row> loaded = new ArrayList<>();
        for (History.Visit v : visits) {
            NoteStore.Stored stored = store.load(v.id);
            if (stored == null) continue; // deleted since
            String title = stored.file.body.trim().split("\n", 2)[0];
            CharSequence when = DateUtils.formatDateTime(this, v.time, DateUtils.FORMAT_SHOW_DATE
                    | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
            loaded.add(new Row(v.id, title, when + " · importance " + stored.file.importance,
                    stored.file.tags));
        }
        runOnUiThread(() -> {
            rows.addAll(loaded);
            adapter.notifyDataSetChanged();
            if (rows.isEmpty()) heading.setText("History is empty");
        });
    }

    private TextView text(float size, int color) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Fonts.get(this, Fonts.Use.INTERFACE));
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
