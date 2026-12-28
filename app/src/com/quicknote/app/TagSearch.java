package com.quicknote.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tag name rules and search. Has no Android dependencies, so it is tested on a plain JVM. */
final class TagSearch {
    static final int MAX_LENGTH = 40;

    private TagSearch() { }

    /** What C's isalnum accepts in the default locale (ASCII letters and digits), and '-'. */
    static boolean isAllowed(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-';
    }

    static boolean isValid(String name) {
        if (name.isEmpty() || name.length() > MAX_LENGTH) return false;
        for (int i = 0; i < name.length(); i++) if (!isAllowed(name.charAt(i))) return false;
        return true;
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Tags matching the query, best first: those starting with it, then those containing it,
     * then those containing its letters in order. Each group keeps the given order (recent first).
     */
    static List<String> rank(String query, List<String> names) {
        String q = key(query);
        List<String> starts = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        List<String> scattered = new ArrayList<>();
        for (String name : names) {
            String n = key(name);
            if (n.startsWith(q)) starts.add(name);
            else if (n.contains(q)) contains.add(name);
            else if (inOrder(q, n)) scattered.add(name);
        }
        starts.addAll(contains);
        starts.addAll(scattered);
        return starts;
    }

    private static boolean inOrder(String query, String name) {
        int at = 0;
        for (int i = 0; i < query.length(); i++) {
            at = name.indexOf(query.charAt(i), at) + 1;
            if (at == 0) return false;
        }
        return true;
    }

    /** True with no filter, or if tags has at least one of the filter's tags, case ignored. */
    static boolean anyOf(java.util.List<String> tags, java.util.List<String> filter) {
        if (filter.isEmpty()) return true;
        for (String tag : tags) {
            for (String wanted : filter) {
                if (key(tag).equals(key(wanted))) return true;
            }
        }
        return false;
    }
}
