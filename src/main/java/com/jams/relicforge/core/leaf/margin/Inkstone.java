package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An Inkstone (New Leaf depth pass, step 6): set in a Well on the Margin, it gives what it holds while the Well is lit.
 * A plain one holds one to three rolled stats by rank; a named one bends the web round its Well instead (most of them
 * work on the places within {@link #REACH} of it). Dropped only for players who have turned a page.
 *
 * <p>Saved as a short string (on the item, and in {@link MarginBook#sockets()} by Well key):
 * {@code rank|named|arg|stat=value;stat=value}.
 *
 * @param rank  Common to Mythic: how many stats and how big
 * @param named "" for a plain one, else one of {@link #NAMED}
 * @param arg   what a named one was rolled with (Forbidden Margin's Crown, Way Around's Rubric), or ""
 * @param mods  rolled stats (plain, and Watching Ink's)
 */
public record Inkstone(Rarity rank, String named, String arg, Map<String, Double> mods) {
    public Inkstone {
        named = named == null ? "" : named;
        arg = arg == null ? "" : arg;
        mods = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(mods));
    }

    /** How far a named Inkstone reaches round its Well (web units: a cluster's width or so). */
    public static final double REACH = 150;

    /** The named Inkstones. */
    public static final List<String> NAMED = List.of("stray_thread", "spilled_ink", "palimpsest", "margin_note", "blot", "forbidden_margin",
            "way_around", "looking_glass_ink", "watching_ink");

    /** What one roll of each stat is worth on a Common stone (more by rank, {@link #SCALE}). */
    public static final Map<String, Double> BASE = base();
    /** Rolled stats by rank, and how much bigger each is. */
    static final int[] MODS = {1, 1, 2, 2, 3};
    static final double[] SCALE = {1.0, 1.3, 1.6, 2.0, 2.5};

    private static Map<String, Double> base() {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put(Stats.CRIT_CHANCE, 0.02);
        m.put(Stats.CRIT_DAMAGE, 0.06);
        m.put(Stats.ELEMENT_POWER, 0.03);
        m.put(Stats.PHYSICAL_POWER, 0.03);
        m.put(Stats.ARMOR_PEN, 0.03);
        m.put(Stats.ATTACK_SPEED, 0.03);
        m.put(Stats.COOLDOWN_RECOVERY, 0.03);
        m.put(Stats.HEALING_POWER, 0.05);
        m.put(Stats.HEALTH_REGEN, 0.15);
        m.put(Stats.MAX_MANA, 5.0);
        m.put(Stats.MANA_REGEN, 0.1);
        m.put(Stats.MAX_STAMINA, 5.0);
        m.put(Stats.STAMINA_REGEN, 0.1);
        m.put(Stats.TOUGHNESS, 0.03);
        m.put(Stats.STATUS_RESIST, 0.04);
        m.put(Stats.RESISTANCE, 0.02);
        m.put(Stats.ARMOR, 1.0);
        m.put(Stats.KNOCKBACK_RES, 0.08);
        m.put(Stats.MOVE_SPEED, 0.02);
        return java.util.Collections.unmodifiableMap(m);
    }

    public boolean plain() {
        return named.isEmpty();
    }

    public boolean is(String id) {
        return named.equals(id);
    }

    /** The stone's lang key ("inkstone.relicforge.plain", "inkstone.relicforge.named.blot"). */
    public String nameKey() {
        return plain() ? "inkstone.relicforge.plain" : "inkstone.relicforge.named." + named;
    }

    // ---- rolling -----------------------------------------------------------------------------------------------------

    /** {@code n} different stats rolled at {@code rank}. */
    static Map<String, Double> rollMods(Rarity rank, int n, SeededRandom rng) {
        List<String> pool = new ArrayList<>(BASE.keySet());
        Map<String, Double> out = new LinkedHashMap<>();
        double scale = SCALE[rank.ordinal()];
        for (int i = 0; i < n && !pool.isEmpty(); i++) {
            String s = pool.remove(rng.nextInt(pool.size()));
            // Each roll lands between 80% and 120% of its rank's size, kept to two places.
            double v = BASE.get(s) * scale * rng.nextDouble(0.8, 1.2);
            out.put(s, Math.round(v * (v >= 1 ? 10 : 1000)) / (v >= 1 ? 10.0 : 1000.0));
        }
        return out;
    }

    /** A plain stone of {@code rank}. */
    public static Inkstone plain(Rarity rank, SeededRandom rng) {
        return new Inkstone(rank, "", "", rollMods(rank, MODS[rank.ordinal()], rng));
    }

    /**
     * A stone as it drops: named one time in {@code namedChance} (never below Rare), else plain. {@code crowns} and
     * {@code rubrics} are what a Forbidden Margin and a Way Around can be rolled with.
     */
    public static Inkstone roll(Rarity rank, double namedChance, List<String> crowns, List<String> rubrics, SeededRandom rng) {
        if (!rank.atLeast(Rarity.RARE) || !rng.chance(namedChance)) return plain(rank, rng);
        String id = NAMED.get(rng.nextInt(NAMED.size()));
        String arg = switch (id) {
            case "forbidden_margin" -> crowns.isEmpty() ? "" : crowns.get(rng.nextInt(crowns.size()));
            case "way_around" -> rubrics.isEmpty() ? "" : rubrics.get(rng.nextInt(rubrics.size()));
            default -> "";
        };
        if (arg.isEmpty() && (id.equals("forbidden_margin") || id.equals("way_around"))) return plain(rank, rng);
        Map<String, Double> mods = id.equals("watching_ink") ? rollMods(rank, 2, rng) : Map.of();
        return new Inkstone(rank, id, arg, mods);
    }

    /** A rank as a drop rolls it: mostly low, better from bosses ({@code lift} 0-2 steps the weights up). */
    public static Rarity rollRank(int lift, SeededRandom rng) {
        int[] w = switch (Math.max(0, Math.min(2, lift))) {
            case 0 -> new int[] {40, 30, 18, 9, 3};
            case 1 -> new int[] {15, 30, 30, 18, 7};
            default -> new int[] {0, 15, 35, 32, 18};
        };
        int total = 0;
        for (int x : w) total += x;
        int r = rng.nextInt(total);
        for (int i = 0; i < w.length; i++) {
            if (r < w[i]) return Rarity.values()[i];
            r -= w[i];
        }
        return Rarity.COMMON;
    }

    // ---- saving ------------------------------------------------------------------------------------------------------

    public String encode() {
        StringBuilder m = new StringBuilder();
        mods.forEach((k, v) -> m.append(m.length() == 0 ? "" : ";").append(k).append('=').append(v));
        return rank.id() + "|" + named + "|" + arg + "|" + m;
    }

    /** The stone a saved string holds, or null if it isn't one. */
    public static Inkstone decode(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 4) return null;
        try {
            Rarity rank = Rarity.byId(p[0]);
            Map<String, Double> mods = new LinkedHashMap<>();
            if (!p[3].isEmpty())
                for (String kv : p[3].split(";")) {
                    int eq = kv.indexOf('=');
                    if (eq > 0) mods.put(kv.substring(0, eq), Double.parseDouble(kv.substring(eq + 1)));
                }
            if (!p[1].isEmpty() && !NAMED.contains(p[1].toLowerCase(Locale.ROOT))) return null;
            return new Inkstone(rank, p[1], p[2], mods);
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }
}
