package com.jams.relicforge.core.pocket;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The Sub-space Pocket's contents: one pile per distinct thing (by {@code K}, an item with its exact tags in game),
 * each with an uncapped count and a Kept flag. Capacity counts items, every item counting one (Jams, P3 C / P12 A).
 * Kept piles are never spent by anything but the player's own hand (P7, P11).
 */
public final class PocketPiles<K> {
    /** Room by tier: none, Tempered, Resonant (P12 A). */
    public static final long[] CAPACITY = {1000, 2500, 5000};

    public static final class Pile<K> {
        public final K key;
        long count;
        boolean kept;

        Pile(K key, long count, boolean kept) {
            this.key = key;
            this.count = count;
            this.kept = kept;
        }

        public long count() {
            return count;
        }

        public boolean kept() {
            return kept;
        }
    }

    private final Map<K, Pile<K>> piles = new LinkedHashMap<>();
    private long total;
    private int tier;

    public int tier() {
        return tier;
    }

    public void setTier(int tier) {
        this.tier = Math.max(0, Math.min(CAPACITY.length - 1, tier));
    }

    public long capacity() {
        return CAPACITY[tier];
    }

    public long total() {
        return total;
    }

    public long room() {
        return Math.max(0, capacity() - total);
    }

    public int size() {
        return piles.size();
    }

    /** The piles in the order they were first stowed. */
    public List<Pile<K>> piles() {
        return List.copyOf(piles.values());
    }

    public long count(K key) {
        Pile<K> p = piles.get(key);
        return p == null ? 0 : p.count;
    }

    public boolean kept(K key) {
        Pile<K> p = piles.get(key);
        return p != null && p.kept;
    }

    /**
     * Stows up to {@code n} of {@code key}, as many as there is room for. A new pile starts Kept when
     * {@code keptByDefault} says so (Fabled and Mythic pieces, P11 B). Returns how many went in.
     */
    public long insert(K key, long n, boolean keptByDefault) {
        long in = Math.min(n, room());
        if (in <= 0) return 0;
        Pile<K> p = piles.get(key);
        if (p == null) piles.put(key, new Pile<>(key, in, keptByDefault));
        else p.count += in;
        total += in;
        return in;
    }

    /** Takes up to {@code n} of {@code key} (Kept or not: this is the player's own hand). Returns how many came out. */
    public long take(K key, long n) {
        Pile<K> p = piles.get(key);
        if (p == null || n <= 0) return 0;
        long out = Math.min(n, p.count);
        p.count -= out;
        total -= out;
        if (p.count == 0) piles.remove(key);
        return out;
    }

    public void setKept(K key, boolean kept) {
        Pile<K> p = piles.get(key);
        if (p != null) p.kept = kept;
    }

    /** How many of the unkept piles that {@code fits} there are in all: what a station could be offered. */
    public long spendable(Predicate<K> fits) {
        long n = 0;
        for (Pile<K> p : piles.values()) if (!p.kept && fits.test(p.key)) n += p.count;
        return n;
    }

    /**
     * Picks {@code need} from the unkept piles that fit, biggest piles first (the picker's "Auto pick" and a
     * remembered station). Fills on top of {@code chosen} (picks already made) without taking more than a pile has.
     * Returns the picks; short if there aren't enough.
     */
    public Map<K, Long> autoPick(Predicate<K> fits, long need, Map<K, Long> chosen) {
        return autoPick(fits, need, chosen, (a, b) -> 0);
    }

    /** As {@link #autoPick(Predicate, long, Map)}, taking piles in {@code order} first and the biggest among equals. */
    public Map<K, Long> autoPick(Predicate<K> fits, long need, Map<K, Long> chosen, Comparator<K> order) {
        Map<K, Long> out = new LinkedHashMap<>();
        long have = 0;
        for (Map.Entry<K, Long> e : chosen.entrySet()) {
            long n = Math.min(e.getValue(), count(e.getKey()));
            if (n > 0 && !kept(e.getKey()) && fits.test(e.getKey())) {
                out.put(e.getKey(), n);
                have += n;
            }
        }
        List<Pile<K>> sorted = new ArrayList<>();
        for (Pile<K> p : piles.values()) if (!p.kept && fits.test(p.key)) sorted.add(p);
        sorted.sort(Comparator.comparing((Pile<K> p) -> p.key, order).thenComparingLong(p -> -p.count));
        for (Pile<K> p : sorted) {
            if (have >= need) break;
            long already = out.getOrDefault(p.key, 0L);
            long more = Math.min(p.count - already, need - have);
            if (more <= 0) continue;
            out.put(p.key, already + more);
            have += more;
        }
        return out;
    }

    /** Takes a set of picks out, all or nothing (piles may have changed since they were chosen). */
    public boolean takeAll(Map<K, Long> picks) {
        for (Map.Entry<K, Long> e : picks.entrySet()) {
            if (e.getValue() < 0 || count(e.getKey()) < e.getValue() || kept(e.getKey())) return false;
        }
        for (Map.Entry<K, Long> e : picks.entrySet()) take(e.getKey(), e.getValue());
        return true;
    }

    public void clear() {
        piles.clear();
        total = 0;
    }

    /** Puts a saved pile back as it was, ignoring room (a lowered config must never delete anything). */
    public void restore(K key, long count, boolean kept) {
        if (count <= 0) return;
        Pile<K> p = piles.get(key);
        if (p == null) piles.put(key, new Pile<>(key, count, kept));
        else p.count += count;
        total += count;
    }
}
