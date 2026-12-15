package com.quicknote.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Which stored notes were on screen, by id.
 * The path is what "previous note" walks back along, like a browser tab. Its last entry is
 * the note on screen, unless that one has not been stored yet.
 * The log is for looking at: each note once, latest first. Going back never removes from it.
 */
final class History {
    static final int DEFAULT_LIMIT = 50;

    static final class Visit {
        final long id;
        final long time;

        Visit(long id, long time) {
            this.id = id;
            this.time = time;
        }
    }

    private final List<Long> path = new ArrayList<>();
    private final List<Visit> log = new ArrayList<>();
    private int limit;

    History(int limit) {
        this.limit = limit;
    }

    List<Long> path() {
        return new ArrayList<>(path);
    }

    List<Visit> log() {
        return new ArrayList<>(log);
    }

    void setLimit(int newLimit) {
        limit = newLimit;
        trim();
    }

    void opened(long id, long time) {
        if (path.isEmpty() || path.get(path.size() - 1) != id) path.add(id);
        logVisit(id, time);
    }

    /** Cuts the path to this many entries; the last of them is the note now on screen. */
    void wentBack(int pathSize, long time) {
        path.subList(pathSize, path.size()).clear();
        logVisit(path.get(pathSize - 1), time);
    }

    void remove(long id) {
        log.removeIf(v -> v.id == id);
        List<Long> old = path();
        path.clear();
        for (long entry : old) {
            boolean repeat = !path.isEmpty() && path.get(path.size() - 1) == entry;
            if (entry != id && !repeat) path.add(entry);
        }
    }

    private void logVisit(long id, long time) {
        log.removeIf(v -> v.id == id);
        log.add(0, new Visit(id, time));
        trim();
    }

    private void trim() {
        if (log.size() > limit) log.subList(limit, log.size()).clear();
        // One more than the limit: the note on screen plus limit steps back.
        if (path.size() > limit + 1) path.subList(0, path.size() - limit - 1).clear();
    }

    String format() {
        StringBuilder out = new StringBuilder();
        for (long id : path) out.append("path ").append(id).append('\n');
        for (Visit v : log) out.append("log ").append(v.id).append(' ').append(v.time).append('\n');
        return out.toString();
    }

    static History parse(String text, int limit) {
        History h = new History(limit);
        for (String line : text.split("\n")) {
            String[] f = line.split(" ");
            try {
                if (f.length == 2 && f[0].equals("path")) h.path.add(Long.parseLong(f[1]));
                if (f.length == 3 && f[0].equals("log")) {
                    h.log.add(new Visit(Long.parseLong(f[1]), Long.parseLong(f[2])));
                }
            } catch (NumberFormatException e) {
                // Skip a damaged line.
            }
        }
        h.trim();
        return h;
    }
}
