package com.quicknote.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Dialogs for creating tags, changing their hue and finding them. */
final class TagDialogs {
    private TagDialogs() { }

    /** Lets only characters allowed in tag names be typed. */
    private static final InputFilter ALLOWED = (source, start, end, dest, dstart, dend) -> {
        StringBuilder kept = new StringBuilder();
        for (int i = start; i < end; i++) if (TagSearch.isAllowed(source.charAt(i))) kept.append(source.charAt(i));
        return kept.length() == end - start ? null : kept;
    };

    private static int dp(Activity a, float value) {
        return Math.round(value * a.getResources().getDisplayMetrics().density);
    }

    private static EditText nameField(Activity a, String hint) {
        EditText field = new EditText(a);
        field.setHint(hint);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD); // stops keyboards adding spaces
        field.setFilters(new InputFilter[] {ALLOWED, new InputFilter.LengthFilter(TagSearch.MAX_LENGTH)});
        field.setTypeface(Fonts.get(a, Fonts.Use.INTERFACE));
        return field;
    }

    /** A chip showing a tag: border and "#" in its color. */
    static TextView chip(Activity a) {
        TextView view = new TextView(a);
        view.setTextSize(20);
        view.setTextColor(0xFFFFFFFF);
        view.setTypeface(Fonts.get(a, Fonts.Use.INTERFACE));
        view.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
        return view;
    }

    static void showChip(Activity a, TextView view, String name, float hue) {
        int color = Tags.color(hue);
        SpannableStringBuilder text = new SpannableStringBuilder("#" + (name.isEmpty() ? "tag" : name));
        text.setSpan(new android.text.style.ForegroundColorSpan(color), 0, 1, 0);
        view.setText(text);
        GradientDrawable border = new GradientDrawable();
        border.setCornerRadius(dp(a, 20));
        border.setStroke(dp(a, 2), color);
        border.setColor(color & 0x33FFFFFF);
        view.setBackground(border);
    }

    /** A slider over all hues, drawn as a rainbow at the tags' fixed saturation and brightness. */
    private static SeekBar hueBar(Activity a, float hue, Consumer<Float> changed) {
        int[] colors = new int[13];
        for (int i = 0; i < colors.length; i++) colors[i] = Tags.color(i * 30);
        GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
        rainbow.setCornerRadius(dp(a, 6));
        SeekBar bar = new SeekBar(a);
        bar.setMax(359);
        bar.setProgress(Math.round(hue));
        bar.setProgressDrawable(rainbow);
        bar.setMinHeight(dp(a, 12));
        bar.setMaxHeight(dp(a, 12));
        bar.setPadding(dp(a, 16), dp(a, 20), dp(a, 16), dp(a, 20));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int value, boolean byUser) { changed.accept((float) value); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        return bar;
    }

    private static LinearLayout column(Activity a) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(a, 24), dp(a, 8), dp(a, 24), 0);
        return column;
    }

    private static LinearLayout.LayoutParams centered() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = lp.bottomMargin = 12;
        return lp;
    }

    private static void keyboardUp(AlertDialog dialog) {
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    /** Asks for a name and a hue. */
    static void create(Activity a, Tags tags, String initial, Consumer<Tags.Tag> created) {
        float[] hue = {tags.nextHue()};
        EditText name = nameField(a, "Letters, digits and -");
        TextView chip = chip(a);
        LinearLayout column = column(a);
        column.addView(name);
        column.addView(chip, centered());
        column.addView(hueBar(a, hue[0], h -> {
            hue[0] = h;
            showChip(a, chip, name.getText().toString(), h);
        }));
        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) { showChip(a, chip, s.toString(), hue[0]); }
        });
        name.setText(initial);
        showChip(a, chip, initial, hue[0]);
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("New tag")
                .setView(column)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", null) // set below, so a bad name keeps the dialog open
                .create();
        keyboardUp(dialog);
        dialog.show();
        Fonts.style(a, dialog);
        name.requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = name.getText().toString();
            Tags.Tag tag = tags.create(text, hue[0]);
            if (tag == null) {
                Toast.makeText(a, text.isEmpty() ? "Enter a name" : "#" + text + " already exists",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            created.accept(tag);
        });
    }

    static void editHue(Activity a, Tags tags, Tags.Tag tag, Runnable changed) {
        float[] hue = {tag.hue};
        TextView chip = chip(a);
        showChip(a, chip, tag.name, hue[0]);
        LinearLayout column = column(a);
        column.addView(chip, centered());
        column.addView(hueBar(a, hue[0], h -> {
            hue[0] = h;
            showChip(a, chip, tag.name, h);
        }));
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Color of #" + tag.name)
                .setView(column)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    tags.setHue(tag, hue[0]);
                    changed.run();
                })
                .show();
        Fonts.style(a, dialog);
    }

    /**
     * Type the start of a tag, tap a match to add it to the note or take it off.
     * If nothing has that exact name, the list also offers to create it.
     */
    static void find(Activity a, Tags tags, Predicate<String> onNote, Consumer<String> toggle) {
        EditText query = nameField(a, "Start typing a tag");
        List<String> matches = new ArrayList<>();
        String[] creatable = {null};
        ListView list = new ListView(a);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return matches.size() + (creatable[0] == null ? 0 : 1); }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View reused, ViewGroup parent) {
                TextView row = reused != null ? (TextView) reused : new TextView(a);
                row.setTextSize(18);
                row.setTypeface(Fonts.get(a, Fonts.Use.INTERFACE));
                row.setPadding(dp(a, 24), dp(a, 12), dp(a, 24), dp(a, 12));
                if (i == matches.size()) {
                    row.setTextColor(0xFFB0B0B0);
                    row.setText(new SpannableStringBuilder("+ Create ").append(tags.label(creatable[0])));
                } else {
                    String name = matches.get(i);
                    boolean on = onNote.test(name);
                    row.setTextColor(on ? 0xFFFFFFFF : 0xFFB0B0B0);
                    row.setText(new SpannableStringBuilder(on ? "✓ " : "   ").append(tags.label(name)));
                }
                return row;
            }
        };
        Runnable refresh = () -> {
            String q = query.getText().toString();
            matches.clear();
            matches.addAll(TagSearch.rank(q, tags.names()));
            boolean exact = false;
            for (String m : matches) exact |= TagSearch.key(m).equals(TagSearch.key(q));
            creatable[0] = !exact && TagSearch.isValid(q) ? q : null;
            adapter.notifyDataSetChanged();
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, i, id) -> {
            if (i == matches.size()) {
                Tags.Tag tag = tags.create(creatable[0], tags.nextHue());
                if (tag != null) toggle.accept(tag.name);
            } else {
                toggle.accept(matches.get(i));
            }
            refresh.run();
        });
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) { refresh.run(); }
        });
        refresh.run();

        LinearLayout column = column(a);
        column.addView(query);
        column.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 280)));
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Tags of this note")
                .setView(column)
                .setPositiveButton("Done", null)
                .create();
        keyboardUp(dialog);
        dialog.show();
        Fonts.style(a, dialog);
        query.requestFocus();
    }

    /**
     * Picks the tags that previous notes must have at least one of. Hands back the chosen tags,
     * which are empty to show every note again.
     */
    static void filter(Activity a, Tags tags, List<String> current, Consumer<List<String>> done) {
        List<String> names = tags.names();
        if (names.isEmpty()) {
            Toast.makeText(a, "No tags yet", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] labels = new CharSequence[names.size()];
        boolean[] checked = new boolean[names.size()];
        for (int i = 0; i < names.size(); i++) {
            labels[i] = tags.label(names.get(i));
            for (String c : current) checked[i] |= TagSearch.key(c).equals(TagSearch.key(names.get(i)));
        }
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Previous notes with any of")
                .setMultiChoiceItems(labels, checked, (d, which, on) -> checked[which] = on)
                .setPositiveButton("Filter", (d, w) -> {
                    List<String> chosen = new ArrayList<>();
                    for (int i = 0; i < names.size(); i++) if (checked[i]) chosen.add(names.get(i));
                    done.accept(chosen);
                })
                .setNeutralButton("Show all", (d, w) -> done.accept(new ArrayList<>()))
                .setNegativeButton("Cancel", null)
                .show();
        Fonts.style(a, dialog);
    }
}
