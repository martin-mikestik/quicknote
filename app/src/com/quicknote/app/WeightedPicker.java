package com.quicknote.app;

import java.util.List;
import java.util.Random;

/**
 * Picks a random item with probability proportional to its weight (1 to max), reading only
 * a few weights: pick any item, accept it with chance weight/max, otherwise try again.
 * This takes at most max tries on average, however many items there are.
 */
final class WeightedPicker {
    interface Weigher<T> {
        /** Returns 0 if the item cannot be used. */
        int weight(T item);
    }

    private WeightedPicker() { }

    /** Returns null if no item is usable. Removes unusable items from the list. */
    static <T> T pick(List<T> items, int max, Weigher<T> weigher, Random random) {
        while (!items.isEmpty()) {
            int i = random.nextInt(items.size());
            int weight = weigher.weight(items.get(i));
            if (weight <= 0) items.remove(i);
            else if (random.nextInt(max) < weight) return items.get(i);
        }
        return null;
    }
}
