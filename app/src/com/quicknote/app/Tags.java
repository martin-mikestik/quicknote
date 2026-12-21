package com.quicknote.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Every tag, with its hue and when it was last used. Main thread only.
 * Colors share one saturation and brightness, so only the hue tells tags apart.
 */
final class Tags {
    static final class Tag {
        final String name;
        final float hue;
        final long used;

        Tag(String name, float hue, long used) {
            this.name = name;
            this.hue = hue;
            this.used = used;
        }
    }

    private final SharedPreferences prefs;

    Tags(Context context) {
        prefs = context.getSharedPreferences("tags", Context.MODE_PRIVATE);
    }

    static int color(float hue) {
        return Color.HSVToColor(new float[] {hue, 0.6f, 0.95f});
    }

    /** All tags, most recently used first. */
    List<Tag> all() {
        List<Tag> tags = new ArrayList<>();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            Tag t = decode(e.getValue());
            if (t != null) tags.add(t);
        }
        tags.sort((a, b) -> a.used != b.used ? Long.compare(b.used, a.used)
                : a.name.compareToIgnoreCase(b.name));
        return tags;
    }

    List<String> names() {
        List<String> names = new ArrayList<>();
        for (Tag t : all()) names.add(t.name);
        return names;
    }

    Tag find(String name) {
        return decode(prefs.getAll().get(TagSearch.key(name)));
    }

    /** Returns null if the name is not allowed or a tag with it exists, ignoring case. */
    Tag create(String name, float hue) {
        if (!TagSearch.isValid(name) || find(name) != null) return null;
        Tag tag = new Tag(name, hue, System.currentTimeMillis());
        put(tag);
        return tag;
    }

    /** A hue far from the ones given out before it. */
    float nextHue() {
        return (prefs.getAll().size() * 137.508f + 200) % 360;
    }

    void setHue(Tag tag, float hue) {
        put(new Tag(tag.name, hue, tag.used));
    }

    void touch(String name) {
        Tag tag = find(name);
        if (tag != null) put(new Tag(tag.name, tag.hue, System.currentTimeMillis()));
    }

    /** The tag's color; a tag known only from a note's file gets one made from its name. */
    int colorOf(String name) {
        Tag tag = find(name);
        return color(tag != null ? tag.hue : Math.floorMod(TagSearch.key(name).hashCode(), 360));
    }

    /** "#name" with the "#" in the tag's color. */
    CharSequence label(String name) {
        SpannableStringBuilder text = new SpannableStringBuilder("#" + name);
        text.setSpan(new ForegroundColorSpan(colorOf(name)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    CharSequence labels(List<String> names) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (String name : names) text.append(text.length() == 0 ? "" : "  ").append(label(name));
        return text;
    }

    private void put(Tag tag) {
        prefs.edit().putString(TagSearch.key(tag.name), tag.name + "\t" + tag.hue + "\t" + tag.used).apply();
    }

    private static Tag decode(Object value) {
        if (!(value instanceof String)) return null;
        String[] f = ((String) value).split("\t");
        try {
            return f.length == 3 ? new Tag(f[0], Float.parseFloat(f[1]), Long.parseLong(f[2])) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
