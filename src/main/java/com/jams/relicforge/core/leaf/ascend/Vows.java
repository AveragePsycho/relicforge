package com.jams.relicforge.core.leaf.ascend;

import java.util.UUID;

/**
 * Oathbound's vows (New Leaf, depth pass step 5f): one sworn a day at a Ledger board, each day's chosen for the reader
 * by the day itself. A vow to do something is kept the moment it's done and broken if the day ends first; a vow to
 * keep from something is kept when the day ends unbroken. Kept vows stack (what they give is the game's); a broken one
 * bars the next day's. Everything lives in the run's tallies, so it goes with the page.
 */
public final class Vows {
    private Vows() {}

    /** What can be vowed: how much it asks, and whether it is a vow to keep from something. */
    public enum Kind {
        /** Slay so many creatures. */
        HUNT(30, false),
        /** Slay so many relic-bearers. */
        ELITES(3, false),
        /** Finish a Ledger contract. */
        CONTRACT(1, false),
        /** Walk so many blocks. */
        ROAD(2000, false),
        /** Do not die. */
        UNBOWED(1, true),
        /** Drink no dose. */
        SOBER(1, true);

        public final int goal;
        public final boolean abstain;

        Kind(int goal, boolean abstain) {
            this.goal = goal;
            this.abstain = abstain;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Tallies (each day stored one up, so nothing is 0). */
    public static final String DAY = "vow_day", KIND = "vow_kind", PROGRESS = "vow_progress", KEPT = "vow_kept", BAN = "vow_ban",
            STACKS = "oath_stacks", LAST = "vow_last", STREAK = "vow_streak";

    public enum Swear { OK, ALREADY, BARRED }

    /** The vow the day asks of this reader. */
    public static Kind today(UUID reader, long day) {
        long h = reader.getMostSignificantBits() ^ Long.rotateLeft(reader.getLeastSignificantBits(), 17) ^ (day * 0x9E3779B97F4A7C15L);
        h ^= h >>> 29;
        return Kind.values()[(int) Math.floorMod(h, (long) Kind.values().length)];
    }

    static void set(AscendBook b, String key, int to) {
        b.count(key, to - b.counter(key));
    }

    /** The vow standing sworn, or null. */
    public static Kind sworn(AscendBook b) {
        int k = b.counter(KIND);
        return b.counter(DAY) > 0 && k > 0 && k <= Kind.values().length ? Kind.values()[k - 1] : null;
    }

    /** The day the standing vow was sworn on, or -1. */
    public static long swornOn(AscendBook b) {
        return b.counter(DAY) - 1L;
    }

    public static boolean kept(AscendBook b) {
        return b.counter(KEPT) > 0;
    }

    public static int progress(AscendBook b) {
        return b.counter(PROGRESS);
    }

    public static int stacks(AscendBook b) {
        return b.counter(STACKS);
    }

    public static Swear swear(AscendBook b, UUID reader, long day) {
        if (sworn(b) != null && swornOn(b) == day) return Swear.ALREADY;
        if (day < b.counter(BAN) - 1L) return Swear.BARRED;
        set(b, DAY, (int) (day + 1));
        set(b, KIND, today(reader, day).ordinal() + 1);
        set(b, PROGRESS, 0);
        set(b, KEPT, 0);
        return Swear.OK;
    }

    /** {@code by} toward a sworn vow of {@code kind}; true when that keeps it. */
    public static boolean advance(AscendBook b, Kind kind, int by) {
        Kind k = sworn(b);
        if (k != kind || k.abstain || kept(b) || by <= 0) return false;
        set(b, PROGRESS, Math.min(k.goal, progress(b) + by));
        return progress(b) >= k.goal;
    }

    /** The standing vow kept: one more stack (up to {@code max}); returns the streak of days kept. */
    public static int keep(AscendBook b, int max) {
        long day = swornOn(b);
        set(b, KEPT, 1);
        set(b, STACKS, Math.min(max, stacks(b) + 1));
        int streak = b.counter(LAST) == day ? b.counter(STREAK) + 1 : 1;
        set(b, STREAK, streak);
        set(b, LAST, (int) (day + 1));
        return streak;
    }

    /** The standing vow broken: gone, and (if it costs a day) the next day's barred. */
    public static void breakVow(AscendBook b, boolean costsDay) {
        long day = swornOn(b);
        if (costsDay) set(b, BAN, (int) (day + 3));
        clearVow(b);
    }

    /** The standing vow put down (its day is over). */
    public static void clearVow(AscendBook b) {
        set(b, DAY, 0);
        set(b, KIND, 0);
        set(b, PROGRESS, 0);
        set(b, KEPT, 0);
    }

    public static void clearStacks(AscendBook b) {
        set(b, STACKS, 0);
    }
}
