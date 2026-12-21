package com.quicknote.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import android.util.Log;

import java.util.EnumMap;
import java.util.Map;

/** The chosen fonts. Loads only the ones in use. Main thread only. */
final class Fonts {
    enum Use {
        INTERFACE("interface_font"), NOTES("notes_font");

        final String key;

        Use(String key) {
            this.key = key;
        }
    }

    private static final Map<AppFont, Typeface> loaded = new EnumMap<>(AppFont.class);

    private Fonts() { }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("fonts", Context.MODE_PRIVATE);
    }

    /** Starts reading the choice in the background, to have it ready when the screen is built. */
    static void prepare(Context context) {
        prefs(context);
    }

    static AppFont chosen(Context context, Use use) {
        String name = prefs(context).getString(use.key, null);
        for (AppFont f : AppFont.values()) if (f.name().equals(name)) return f;
        return AppFont.SYSTEM;
    }

    static void choose(Context context, Use use, AppFont font) {
        prefs(context).edit().putString(use.key, font.name()).apply();
    }

    static Typeface get(Context context, Use use) {
        return load(context, chosen(context, use));
    }

    /** Puts a shown dialog in the interface font. */
    static void style(Context context, AlertDialog dialog) {
        Typeface face = get(context, Use.INTERFACE);
        setFont(dialog.getWindow().getDecorView(), face);
        ListView items = dialog.getListView();
        if (items == null) return;
        // The list creates its rows later.
        items.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { setFont(child, face); }
            @Override public void onChildViewRemoved(View parent, View child) { }
        });
    }

    private static void setFont(View view, Typeface face) {
        if (view instanceof TextView) ((TextView) view).setTypeface(face);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) setFont(group.getChildAt(i), face);
    }

    static Typeface load(Context context, AppFont font) {
        if (font.file == null) return Typeface.DEFAULT;
        Typeface face = loaded.get(font);
        if (face == null) {
            Typeface.Builder builder = new Typeface.Builder(
                    context.getAssets(), "fonts/" + font.file + ".ttf");
            if (font.variable) builder.setFontVariationSettings("'wght' 400").setWeight(400);
            face = builder.build();
            if (face == null) {
                Log.e("QuickNote", "Cannot load " + font);
                face = Typeface.DEFAULT;
            }
            loaded.put(font, face);
        }
        return face;
    }
}
