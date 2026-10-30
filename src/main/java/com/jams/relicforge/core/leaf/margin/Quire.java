package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;

/**
 * A Quire (New Leaf depth pass, step 6c): stitched into a written Binding at the Margin's rim, it grafts a little web of
 * its own beyond the Binding. Small: four places, one of them a notable Gloss; Medium: eight, two notables; Large:
 * twelve, three notables and a Well of its own. Every Quire is one family ({@link QuireContent#FAMILIES}): its Strokes
 * give the family's stat (bigger by rank, as {@link Inkstone#SCALE}) and its notables are drawn from the family's.
 *
 * <p>Saved as {@code quire|rank|size|family|notable,notable} (on the item, and in {@link MarginBook#sockets()} under
 * the Binding's key).
 *
 * @param size 1 Small, 2 Medium, 3 Large
 */
public record Quire(Rarity rank, int size, String family, List<String> notables) {
    public Quire {
        notables = List.copyOf(notables);
    }

    public static final String TAG = "quire";
    public static final int SMALL = 1, MEDIUM = 2, LARGE = 3;

    /** The size's lang word ("small"). */
    public String sizeId() {
        return switch (size) {
            case SMALL -> "small";
            case MEDIUM -> "medium";
            default -> "large";
        };
    }

    /** Its lang key ("quire.relicforge.size.small": "Small Quire"). */
    public String nameKey() {
        return "quire.relicforge.size." + sizeId();
    }

    /** The notable Gloss in graft place {@code i} (0-2), or null. */
    public MarginContent.Gloss notable(int i) {
        return i >= 0 && i < notables.size() ? QuireContent.notable(notables.get(i)) : null;
    }

    /** What one of its grafted Strokes gives. */
    public java.util.Map<String, Double> stroke() {
        java.util.Map<String, Double> out = new java.util.LinkedHashMap<>();
        double f = Inkstone.SCALE[rank.ordinal()];
        QuireContent.STROKE.getOrDefault(family, java.util.Map.of()).forEach((s, v) -> out.put(s, v * f));
        return out;
    }

    /** A Quire as it drops: bigger and better at higher {@code lift}. */
    public static Quire roll(int lift, SeededRandom rng) {
        Rarity rank = Inkstone.rollRank(lift, rng);
        int[] w = switch (Math.max(0, Math.min(2, lift))) {
            case 0 -> new int[] {60, 32, 8};
            case 1 -> new int[] {40, 40, 20};
            default -> new int[] {20, 45, 35};
        };
        int r = rng.nextInt(w[0] + w[1] + w[2]);
        int size = r < w[0] ? SMALL : r < w[0] + w[1] ? MEDIUM : LARGE;
        String family = QuireContent.FAMILIES.get(rng.nextInt(QuireContent.FAMILIES.size()));
        return of(rank, size, family, rng);
    }

    /** A Quire of this family and size with its notables rolled. */
    public static Quire of(Rarity rank, int size, String family, SeededRandom rng) {
        List<MarginContent.Gloss> pool = new ArrayList<>(QuireContent.NOTABLES.get(family));
        List<String> picked = new ArrayList<>();
        for (int i = 0; i < size && !pool.isEmpty(); i++) picked.add(pool.remove(rng.nextInt(pool.size())).id());
        return new Quire(rank, size, family, picked);
    }

    public String encode() {
        return TAG + "|" + rank.id() + "|" + size + "|" + family + "|" + String.join(",", notables);
    }

    /** The Quire a saved string holds, or null if it isn't one. */
    public static Quire decode(String s) {
        if (s == null || !s.startsWith(TAG + "|")) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 5) return null;
        try {
            Rarity rank = Rarity.byId(p[1]);
            int size = Integer.parseInt(p[2]);
            if (size < SMALL || size > LARGE || !QuireContent.FAMILIES.contains(p[3])) return null;
            List<String> n = p[4].isEmpty() ? List.of() : List.of(p[4].split(","));
            for (String id : n) if (QuireContent.notable(id) == null) return null;
            return new Quire(rank, size, p[3], n);
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }
}
