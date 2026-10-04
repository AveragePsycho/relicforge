package com.jams.relicforge.core.axis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Symmetric pairwise scores between element ids. Unlisted pairs score 0. */
public final class SynergyTable {
    private final Map<String, Integer> scores = new HashMap<>();

    public SynergyTable set(String a, String b, int score) {
        scores.put(key(a, b), score);
        return this;
    }

    public int score(String a, String b) {
        if (a.equals(b)) return 0;
        return scores.getOrDefault(key(a, b), 0);
    }

    /** Sum of positive pair scores across every distinct pair in {@code elements}. */
    public int synergy(List<String> elements) {
        int total = 0;
        for (int i = 0; i < elements.size(); i++)
            for (int j = i + 1; j < elements.size(); j++)
                total += Math.max(0, score(elements.get(i), elements.get(j)));
        return total;
    }

    /** Magnitude of negative pair scores across every distinct pair in {@code elements}. */
    public int conflict(List<String> elements) {
        int total = 0;
        for (int i = 0; i < elements.size(); i++)
            for (int j = i + 1; j < elements.size(); j++)
                total += Math.max(0, -score(elements.get(i), elements.get(j)));
        return total;
    }

    /** Every pair, as "a|b" keys (a before b), for writing the table out. */
    public Map<String, Integer> pairs() {
        return java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(scores));
    }

    private static String key(String a, String b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }
}
