package com.quicknote.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

public final class LogicTest {
    private static void eq(Object expected, Object got) {
        if (!expected.equals(got)) throw new AssertionError("expected " + expected + ", got " + got);
    }

    private static String ids(History h) {
        StringBuilder out = new StringBuilder();
        for (History.Visit v : h.log()) out.append(out.length() == 0 ? "" : " ").append(v.id);
        return out.toString();
    }

    public static void main(String[] args) {
        ImportanceDrag d = new ImportanceDrag(1);
        d.start(1, 100);
        eq(1, d.move(117));
        eq(2, d.move(119));
        eq(2, d.move(110));   // small wobble does not flip it back
        eq(1, d.move(99));
        eq(1, d.move(0));     // clamped at the bottom...
        eq(2, d.move(19));    // ...and responds at once on reversing
        eq(10, d.move(900));
        eq(9, d.move(881));
        eq(1, d.move(-900));

        NoteFile f = NoteFile.parse(new NoteFile(7, "tags: a\n", "hi\n---\nthere\n").format());
        eq(7, f.importance);
        eq("tags: a\n", f.otherFields);
        eq("hi\n---\nthere\n", f.body);
        eq("\nx", NoteFile.parse(new NoteFile(1, "", "\nx").format()).body);
        eq("plain", NoteFile.parse("plain").body);                    // v0.1 notes
        eq("---\nlist\n---\nx", NoteFile.parse("---\nlist\n---\nx").body);
        eq("---\n---\nx", NoteFile.parse("---\n---\nx").body);
        eq(10, NoteFile.parse("---\nimportance: 99\n---\n\nx").importance);
        eq("x", NoteFile.parse("---\r\nimportance: 3\r\n---\r\n\r\nx").body);

        int[] counts = new int[11];
        Random random = new Random(1);
        for (int i = 0; i < 160000; i++) {
            counts[WeightedPicker.pick(new ArrayList<>(Arrays.asList(1, 0, 5, 10)), 10, w -> w, random)]++;
        }
        eq(0, counts[0]);
        for (int w : new int[] {1, 5, 10}) {
            if (Math.abs(counts[w] - w * 10000) > 600) throw new AssertionError(Arrays.toString(counts));
        }
        eq(true, WeightedPicker.pick(new ArrayList<>(Arrays.asList(0, 0)), 10, w -> w, random) == null);

        History h = new History(3);
        h.opened(1, 10);
        h.opened(2, 20);
        h.opened(2, 21);
        h.opened(3, 30);
        eq("[1, 2, 3]", h.path().toString());
        h.wentBack(2, 40);                                // 3 -> 2
        h.wentBack(1, 50);                                // 2 -> 1
        eq("[1]", h.path().toString());
        eq("1 2 3", ids(h));                              // the log keeps what back left behind
        h.opened(4, 60);                                  // a new note from there
        eq("[1, 4]", h.path().toString());
        eq("4 1 2", ids(h));                              // over the limit: 3 is dropped
        h.opened(1, 70);
        h.remove(4);
        eq("[1]", h.path().toString());                   // no repeat left where 4 was
        History copy = History.parse(h.format() + "log x y\njunk\n", 3);
        eq(h.format(), copy.format());
        for (int i = 10; i < 20; i++) copy.opened(i, i);
        eq("[16, 17, 18, 19]", copy.path().toString());   // current plus 3 steps back
        copy.setLimit(1);
        eq("19", ids(copy));
        eq("", History.parse("", 5).format());
        System.out.println("LogicTest: all passed");
    }
}
