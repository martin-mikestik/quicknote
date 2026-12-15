package com.quicknote.app;

/** The text format of a stored note: front matter with the importance, then the body. */
final class NoteFile {
    private static final String KEY = "importance:";

    final int importance;
    /** Other front matter lines, kept as they were; each ends with a newline. */
    final String otherFields;
    final String body;

    NoteFile(int importance, String otherFields, String body) {
        this.importance = importance;
        this.otherFields = otherFields;
        this.body = body;
    }

    String format() {
        return "---\n" + KEY + " " + importance + "\n" + otherFields + "---\n\n" + body;
    }

    /** Text without our front matter is all body, with the lowest importance. */
    static NoteFile parse(String content) {
        String text = content.replace("\r\n", "\n");
        int end = text.startsWith("---\n") ? text.indexOf("\n---\n", 3) : -1;
        if (end >= 4) {
            int importance = 0;
            StringBuilder others = new StringBuilder();
            for (String line : text.substring(4, end).split("\n")) {
                if (importance == 0 && line.startsWith(KEY)) {
                    importance = number(line.substring(KEY.length()).trim());
                } else {
                    others.append(line).append('\n');
                }
            }
            if (importance > 0) {
                String body = text.substring(end + 5);
                if (body.startsWith("\n")) body = body.substring(1);
                return new NoteFile(importance, others.toString(), body);
            }
        }
        return new NoteFile(ImportanceDrag.MIN, "", text);
    }

    private static int number(String value) {
        try {
            return Math.max(ImportanceDrag.MIN, Math.min(ImportanceDrag.MAX, Integer.parseInt(value)));
        } catch (NumberFormatException e) {
            return ImportanceDrag.MIN;
        }
    }
}
