package com.quicknote.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The text format of a stored note: front matter with the importance and tags, then the body.
 * Tags are written as a YAML list, which Obsidian reads as the note's tags.
 */
final class NoteFile {
    private static final String KEY = "importance:";
    private static final String TAGS = "tags:";

    final int importance;
    final List<String> tags;
    /** Other front matter lines, kept as they were; each ends with a newline. */
    final String otherFields;
    final String body;

    NoteFile(int importance, List<String> tags, String otherFields, String body) {
        this.importance = importance;
        this.tags = Collections.unmodifiableList(new ArrayList<>(tags));
        this.otherFields = otherFields;
        this.body = body;
    }

    String format() {
        StringBuilder out = new StringBuilder("---\n" + KEY + " " + importance + "\n");
        if (!tags.isEmpty()) {
            out.append(TAGS).append('\n');
            for (String tag : tags) out.append("  - ").append(tag).append('\n');
        }
        return out.append(otherFields).append("---\n\n").append(body).toString();
    }

    /** Text without our front matter is all body, with the lowest importance and no tags. */
    static NoteFile parse(String content) {
        String text = content.replace("\r\n", "\n");
        int end = text.startsWith("---\n") ? text.indexOf("\n---\n", 3) : -1;
        if (end >= 4) {
            int importance = 0;
            List<String> tags = new ArrayList<>();
            StringBuilder others = new StringBuilder();
            String[] lines = text.substring(4, end).split("\n");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                if (importance == 0 && line.startsWith(KEY)) {
                    importance = number(line.substring(KEY.length()).trim());
                } else if (line.startsWith(TAGS)) {
                    String rest = line.substring(TAGS.length()).trim();
                    if (rest.startsWith("[") && rest.endsWith("]")) rest = rest.substring(1, rest.length() - 1);
                    for (String tag : rest.split(",")) addTag(tags, tag);
                    while (i + 1 < lines.length && lines[i + 1].trim().startsWith("- ")) {
                        addTag(tags, lines[++i].trim().substring(2));
                    }
                } else {
                    others.append(line).append('\n');
                }
            }
            if (importance > 0) {
                String body = text.substring(end + 5);
                if (body.startsWith("\n")) body = body.substring(1);
                return new NoteFile(importance, tags, others.toString(), body);
            }
        }
        return new NoteFile(ImportanceDrag.MIN, Collections.emptyList(), "", text);
    }

    private static void addTag(List<String> tags, String raw) {
        String tag = raw.trim();
        if (tag.length() >= 2 && (tag.startsWith("\"") && tag.endsWith("\"")
                || tag.startsWith("'") && tag.endsWith("'"))) {
            tag = tag.substring(1, tag.length() - 1);
        }
        if (tag.startsWith("#")) tag = tag.substring(1);
        if (!tag.isEmpty() && !tags.contains(tag)) tags.add(tag);
    }

    private static int number(String value) {
        try {
            return Math.max(ImportanceDrag.MIN, Math.min(ImportanceDrag.MAX, Integer.parseInt(value)));
        } catch (NumberFormatException e) {
            return ImportanceDrag.MIN;
        }
    }
}
