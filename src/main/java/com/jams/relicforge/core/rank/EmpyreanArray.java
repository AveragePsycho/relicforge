package com.jams.relicforge.core.rank;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Empyrean Array (Transcendent, design 3A): an Apotheosis Engine at its fullest, the Ladder carved up from its
 * crucible to the lid, and four Witness Spires far out, one in each quarter of the compass round it, each standing for one
 * of the four great houses by the trophy on its keystone and lit for a rite by a fresh Tithe of the same kind.
 * Pure rules; the game side is rune.Witnesses and rune.Transcendences.
 */
public final class EmpyreanArray {
    private EmpyreanArray() {}

    /** The four great houses a Witness may stand for, by what its keystone holds. */
    public enum House {
        /** a Department Head's name badge (any Backrooms level but the Abyss) */
        STACKS,
        /** the Leviathan's: its badge (the Abyss's) or its jaw */
        DEEP,
        /** a Hegemon's Kernel (a Tithe may be five Kernel Shards) */
        HIVE,
        /** a Throne Sliver, from a Hegemon unmade under an empty Throne in the Underbelly */
        ANNEX;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static House byId(String id) {
            for (House h : values()) if (h.id().equals(id)) return h;
            return null;
        }
    }

    /** Kernel Shards that make one Hive Tithe. */
    public static final int SHARD_TITHE = 5;
    /** The farthest a Witness may stand from its Engine and still be counted (blocks, flat). */
    public static final int SPIRE_REACH = 4096;
    /** The least height of a Witness Spire's column (3 by 3, from its keystone up), and the most counted. */
    public static final int WITNESS_MIN = 40, WITNESS_MAX = 128;
    /** The most Mana a second a Witness banks from its keystone's charge. */
    public static final double BANK_RATE = 600;
    /** How near a Witness's foot a hostile darkens it during a rite (blocks across, and up or down). */
    public static final double DARK_ACROSS = 4, DARK_UP = 5;

    /**
     * Which quarter of the compass an offset from the Engine lies in: 0 north, 1 east, 2 south, 3 west, each the 90
     * degrees round its direction.
     */
    public static int quarter(double dx, double dz) {
        // Minecraft: north is -z, east is +x.
        double a = Math.toDegrees(Math.atan2(dx, -dz)); // 0 north, 90 east
        if (a < 0) a += 360;
        return (int) Math.floor(((a + 45) % 360) / 90);
    }

    /** Whether a Witness at this offset is far enough out to count, and not so far it is someone else's. */
    public static boolean placed(double dx, double dz) {
        double d = Math.hypot(dx, dz);
        return d >= Transcendence.SPIRE_DISTANCE && d <= SPIRE_REACH;
    }

    /** A Witness as an Engine sees it. */
    public record Witness(int quarter, double distance, House house, double banked, boolean tithed, boolean dark) {
        public boolean full() {
            return banked >= Transcendence.SPIRE_MANA - 1e-6;
        }

        public boolean lit() {
            return full() && tithed && !dark;
        }
    }

    /**
     * The best Witness in each quarter round an Engine: of those far enough out, one per quarter (the one nearest to full,
     * then the nearest). A house only counts once: a second Witness of a house already standing in another quarter is
     * left out.
     */
    public static Map<Integer, Witness> standing(List<Witness> all) {
        List<Witness> sorted = new ArrayList<>(all);
        sorted.removeIf(w -> w.distance < Transcendence.SPIRE_DISTANCE || w.distance > SPIRE_REACH || w.house == null);
        sorted.sort((a, b) -> a.banked != b.banked ? Double.compare(b.banked, a.banked) : Double.compare(a.distance, b.distance));
        Map<Integer, Witness> out = new java.util.TreeMap<>();
        Map<House, Integer> houses = new EnumMap<>(House.class);
        for (Witness w : sorted) {
            if (out.containsKey(w.quarter) || houses.containsKey(w.house)) continue;
            out.put(w.quarter, w);
            houses.put(w.house, w.quarter);
        }
        return out;
    }

    /** Why the Array can't kindle a rite with these Witnesses standing (a short key), or null when it can. */
    public static String kindles(Map<Integer, Witness> standing) {
        if (standing.size() < Transcendence.SPIRES) return "witnesses";
        for (Witness w : standing.values()) if (!w.full()) return "witness_mana";
        for (Witness w : standing.values()) if (!w.tithed) return "witness_tithe";
        return null;
    }

    /** Whether every Witness is lit: the Climb only moves while they all are. */
    public static boolean allLit(Map<Integer, Witness> standing) {
        if (standing.size() < Transcendence.SPIRES) return false;
        for (Witness w : standing.values()) if (w.dark) return false;
        return true;
    }

    // --- the Ladder ------------------------------------------------------------------------------------------------

    /** How near the build limit the Ladder's top must reach. */
    public static final int LADDER_SLACK = 8;
    /** The Ladder's ring's half-width bounds: 2 (5 across) to 6 (13 across, the widest crucible's inside). */
    public static final int LADDER_MIN_R = 2, LADDER_MAX_R = 6;

    /** The cells of one course of a Ladder of half-width {@code r} round (cx, cz): the square ring at that distance. */
    public static List<int[]> course(int cx, int cz, int r) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) == r) out.add(new int[] {cx + dx, cz + dz});
            }
        }
        return out;
    }

    /**
     * The Climb's share done (0 to 1): the Mana it has drawn against {@link Transcendence#RITE_MANA}, held back by the
     * time it has run against {@link Transcendence#CLIMB_SECONDS} (both must be in: Mana can't hurry it, time can't pay it).
     */
    public static double climbed(double paid, double seconds) {
        double mana = Math.max(0, Math.min(1, paid / Transcendence.RITE_MANA));
        double time = Math.max(0, Math.min(1, seconds / Transcendence.CLIMB_SECONDS));
        return Math.min(mana, time);
    }

    /** Mana a second the Climb draws at most: enough to pay {@link Transcendence#RITE_MANA} over its run. */
    public static double climbRate() {
        return (double) Transcendence.RITE_MANA / Transcendence.CLIMB_SECONDS;
    }
}
