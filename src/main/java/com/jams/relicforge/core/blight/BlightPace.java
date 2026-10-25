package com.jams.relicforge.core.blight;

/**
 * How hard the Blight pushes (project files blight/blight-tone-down-design.md, T1-T14 all A, 2026-10-25). Calm, the
 * default: it comes when it's called. Hives grow round players who woke it themselves, rarely, in the overworld; a
 * Hive left alone never spreads, takes a village, converges or ascends; the Hive Mind's answer waits for a Crew to
 * strike its Summons. Standard is the old pace (game rule {@code relicforgeBlightPace} 1). The protections (bases,
 * chests, crowd caps, unwatched Hives not ageing) hold at either pace. Pure.
 */
public final class BlightPace {
    private BlightPace() {}

    public static final int CALM = 0, STANDARD = 1;

    public static boolean calm(int pace) {
        return pace != STANDARD;
    }

    // --- seeding (T1, T2, T12) -----------------------------------------------------------------------------------

    /** Whether the world seeds Hives round this player: calm, only once the Blight is theirs (their own awakening). */
    public static boolean seedsRound(int pace, boolean awoken) {
        return !calm(pace) || awoken;
    }

    /** Whether the world seeds Hives on its own in this dimension: calm, only the overworld (elsewhere threads and Heart Seeds). */
    public static boolean ambientIn(int pace, boolean overworld) {
        return !calm(pace) || overworld;
    }

    /** Chance each seeding check (a minute) that a Hive grows round one player: calm, about one in two hours of play. */
    public static double seedChance(int pace) {
        return calm(pace) ? 1 / 120.0 : HiveGrowth.SEED_CHANCE;
    }

    /**
     * How far out (min, max) a Hive is seeded round a player with {@code viewChunks} of view distance. Calm wants it
     * as far as the loaded ground allows (up to 320, the ring kept 12 blocks inside the loaded edge for the surface
     * check), never nearer than the old 48-96.
     */
    public static int[] seedRing(int pace, int viewChunks) {
        if (!calm(pace)) return new int[]{HiveGrowth.SEED_MIN, HiveGrowth.SEED_MAX};
        int max = Math.max(HiveGrowth.SEED_MAX, Math.min(320, viewChunks * 16 - 28));
        int min = Math.max(HiveGrowth.SEED_MIN, max / 2);
        return new int[]{min, max};
    }

    // --- escalation (T4, T5, T6, T7, T10) ------------------------------------------------------------------------

    /** Whether Hives left alone converge (3 fed Hives near one another): calm, never. */
    public static boolean neglectConverges(int pace) {
        return !calm(pace);
    }

    /** Whether a Hold left alone ascends into a Hegemon: calm, never. */
    public static boolean ascends(int pace) {
        return !calm(pace);
    }

    /**
     * Whether a Hive may seed a child: calm, only after it was wounded (its Heart struck, its Lord killed) since it
     * last budded and left standing. {@code stirred} and {@code budded} are game times, 0 for never.
     */
    public static boolean spreads(int pace, long stirred, long budded) {
        return !calm(pace) || stirred > 0 && stirred > budded;
    }

    /** Whether a Hive may take over a village: calm, only one that has been wounded. */
    public static boolean takesVillages(int pace, long stirred) {
        return !calm(pace) || stirred > 0;
    }

    /** Food a wounded Hive needs to dig its Hold (audit P12, Q13 A: wounding it makes it dig in), and how soon after. */
    public static final int STIRRED_DIG_FOOD = 12;
    public static final long STIRRED_DIG_AFTER = 2_400;

    /**
     * Whether a Hive digs its Hold now: fed {@link HoldPlan#DIG_FOOD} and a day old, as ever; or, wounded and left
     * standing a couple of minutes, with a little food in it and half a day old (at either pace: digging in is how it
     * answers the wound; the age keeps a freshly sown Hive from digging in at once).
     */
    public static boolean digs(int food, long age, long stirred, long now) {
        if (food >= HoldPlan.DIG_FOOD && age >= HoldPlan.DIG_AGE) return true;
        return stirred > 0 && now - stirred >= STIRRED_DIG_AFTER && food >= STIRRED_DIG_FOOD && age >= HoldPlan.DIG_AGE / 2;
    }

    /** Whether a full Reprisal answers at once (standard) or waits for its Crew to strike the Summons (calm). */
    public static boolean answersAtOnce(int pace) {
        return !calm(pace);
    }

    // --- protections, at either pace (T8, T9, T11, T13) ----------------------------------------------------------

    /** No Hive roots this close (blocks) to a settled chunk, a bed or a respawn point. */
    public static final int BASE_CLEAR = 160;

    /** Inside this share of its radius a creature catches the Blight (the old whole territory, at the standard pace). */
    public static double catchShare(int pace) {
        return calm(pace) ? HiveGrowth.CORE_SHARE : 1;
    }

    /** Ticks in a territory before a creature catches it. */
    public static int induction(int pace) {
        return calm(pace) ? 1200 : HiveGrowth.INDUCTION;
    }

    /** Most of a Hive's own creatures at once, and the shared cap round several Hives. */
    public static final int HELD_CAP = 30, CROWD_CAP = 24;

    // A Hive's age adds strain only while it is watched (T13): Hives.Hive keeps its watched ticks as its age.

    // --- the Summons (T6) ----------------------------------------------------------------------------------------

    /** How long a Summons waits before it withers (ticks: 7 days); the Reprisal stays full, a new one grows later. */
    public static final long SUMMONS_WAITS = 7 * HiveGrowth.DAY;

    // --- Heart Seeds (T3) ----------------------------------------------------------------------------------------

    /** Ticks a planted Heart Seed takes to root (a night). */
    public static final int SEED_ROOTS = 12_000;
    /** A Heart Seed's Hive starts at the planter's Crew band strain, less this (a sown Hive is a little gentler). */
    public static final int SEED_SOFTER = 5;
}
