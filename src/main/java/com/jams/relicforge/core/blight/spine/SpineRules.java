package com.jams.relicforge.core.blight.spine;

import com.jams.relicforge.core.blight.HiveGrowth;

import java.util.Collection;
import java.util.Set;

/**
 * The mid-game spine's rules (project files midgame/midgame-gap-brainstorm.md, rev 2): personal in what it counts,
 * shared in what it shows. Who is "present" for a first, which step a Crew is on, the strain band a Hive shows, the
 * Hive a Crew's thread may point at, and where a thread seeds one when none fits. Pure.
 */
public final class SpineRules {
    private SpineRules() {}

    // --- sync (P1a-P1c) -------------------------------------------------------------------------------------------

    /** Bystanders this close to a Crew-mate see that Crew's personal tells as an echo (P1a). */
    public static final double ECHO_RANGE = 64;

    /**
     * The step a Crew is on (P1c): the first, in order, that at least half of {@code members} haven't done. Null when
     * they're all through (or there's nobody).
     */
    public static Step crewStep(Collection<Set<Step>> members) {
        if (members.isEmpty()) return null;
        for (Step s : Step.values()) {
            if (s.side()) continue; // a side door, not a step the Crew is on
            int lacking = 0;
            for (Set<Step> done : members) if (!done.contains(s)) lacking++;
            if (lacking * 2 >= members.size()) return s;
        }
        return null;
    }

    /** Whether a beat of {@code step} shows to someone who has done {@code done} as an echo (they're past it). */
    public static boolean echo(Set<Step> done, Step step) {
        return done.contains(step);
    }

    // --- strain bands (E5) ----------------------------------------------------------------------------------------

    /** Where each band starts: one spine on the crown under 20, two from 20, three from 45, four from 75, five from 120. */
    public static final int[] BAND_FROM = {0, 20, 45, 75, 120};

    /** A Hive's band (0-4) at {@code strain}: how many spines its crown shows, less one. */
    public static int band(int strain) {
        int b = 0;
        for (int i = 1; i < BAND_FROM.length; i++) if (strain >= BAND_FROM[i]) b = i;
        return b;
    }

    // --- the thread (A1') -----------------------------------------------------------------------------------------

    /** The strain a Crew of these levels meets: the same rule a Hive seeded near them starts at. */
    public static int crewStrain(int[] levels) {
        return HiveGrowth.startStrain(HiveGrowth.meets(levels));
    }

    /** A standing Hive fits a Crew when its strain is no more than this over theirs... */
    public static final int FIT_ABOVE = 12;
    /** ...and no more than this under it (a pushover teaches nothing). */
    public static final int FIT_BELOW = 30;

    public static boolean fits(int hiveStrain, int crewStrain) {
        return hiveStrain <= crewStrain + FIT_ABOVE && hiveStrain >= crewStrain - FIT_BELOW;
    }

    /** How far a thread looks for a standing Hive that fits. */
    public static final int SEEK = 1200;
    /** With none, it lands this far from where it rose, and a Hive roots there for them. */
    public static final int SITE_MIN = 600, SITE_MAX = 900;
    /** A waiting site roots once a Crew-mate comes this close (its ground must be loaded)... */
    public static final int ROOT_NEAR = 160;
    /** ...and the thread is done once one of them reaches this close to the Heart. */
    public static final int ARRIVE = 40;
    /** Ticks the thread takes to lance across the sky when it goes up. */
    public static final int LANCE_TICKS = 60;

    /**
     * Where a thread rising at ({@code x}, {@code z}) lands with no Hive to point at: {@code angle} radians round,
     * {@code k} (0-1) of the way from {@link #SITE_MIN} to {@link #SITE_MAX} out, then pushed straight away from world
     * spawn ({@code sx}, {@code sz}) until it's clear of {@link HiveGrowth#SPAWN_CLEAR}.
     */
    public static double[] site(double x, double z, double angle, double k, double sx, double sz) {
        double d = SITE_MIN + (SITE_MAX - SITE_MIN) * Math.max(0, Math.min(1, k));
        double px = x + Math.cos(angle) * d, pz = z + Math.sin(angle) * d;
        double ox = px - sx, oz = pz - sz, from = Math.hypot(ox, oz);
        double clear = HiveGrowth.SPAWN_CLEAR + 32;
        if (from < clear) {
            if (from < 1e-6) {
                ox = Math.cos(angle);
                oz = Math.sin(angle);
                from = 1;
            }
            px = sx + ox / from * clear;
            pz = sz + oz / from * clear;
        }
        return new double[]{px, pz};
    }

    // --- Reprisal (B1', G4) ---------------------------------------------------------------------------------------

    /** Reprisal a Sovereign dethroned is worth to each player present, and a Hive's Heart broken. */
    public static final int REPRISAL_SOVEREIGN = 6, REPRISAL_HIVE = 3;
    /** At this much, the Hive Mind answers: a Convergence gathers near them. */
    public static final int REPRISAL_FULL = 9;
    /** Its Hegemon: this much over what the Crew meets (Convergences of neglect add 30 over their strongest Hive). */
    public static final int REPRISAL_BONUS = 10;
    /** How far from the player it gathers. */
    public static final int REPRISAL_MIN = 160, REPRISAL_MAX = 280;
    /** Never this close to where a player of a lower band stands or sleeps (G4: newcomers' bases stay out of it). */
    public static final int SPARE = 256;
    /** With fewer than three Hives near, the rest of its filaments reach in from the sky this far out and this high. */
    public static final int SKY_OUT = 340, SKY_UP = 160;

    /** Where a Reprisal Convergence gathers: like {@link #site}, nearer, and clear of {@code clear} round spawn. */
    public static double[] reprisalSite(double x, double z, double angle, double k, double sx, double sz, double clear) {
        double d = REPRISAL_MIN + (REPRISAL_MAX - REPRISAL_MIN) * Math.max(0, Math.min(1, k));
        double px = x + Math.cos(angle) * d, pz = z + Math.sin(angle) * d;
        double ox = px - sx, oz = pz - sz, from = Math.hypot(ox, oz);
        if (from < clear) {
            if (from < 1e-6) {
                ox = Math.cos(angle);
                oz = Math.sin(angle);
                from = 1;
            }
            px = sx + ox / from * clear;
            pz = sz + oz / from * clear;
        }
        return new double[]{px, pz};
    }

    /** The {@code i}th of {@code n} sky anchors round a site (x, z), evenly round, turned by {@code turn}. */
    public static double[] skyAnchor(double x, double z, int i, int n, double turn) {
        double a = turn + i * Math.PI * 2 / Math.max(1, n);
        return new double[]{x + Math.cos(a) * SKY_OUT, z + Math.sin(a) * SKY_OUT};
    }

    // --- Couriers (C1', G5-G6) ------------------------------------------------------------------------------------

    /** Ticks between Couriers setting out along each filament (while someone is near it). */
    public static final int COURIER_EVERY = 2400;
    /** A Courier sets out only where a player is this close to its filament's ground. */
    public static final int COURIER_NEAR = 96;
    /** It has arrived this close to the site (its food goes in). */
    public static final int COURIER_ARRIVE = 6;
    /** What a Courier does to its Hegemon: food walked in adds, a Courier broken takes away, within these bounds. */
    public static final int SHIFT_IN = 3, SHIFT_DOWN = 2, SHIFT_LEAST = -20, SHIFT_MOST = 30;
    /** Kernel shards one player may take from one Convergence's Couriers (five make a Kernel). */
    public static final int SHARDS_MOST = 5;

    /** At most this many of a Convergence's Couriers out at once, with {@code players} near it. */
    public static int couriersOut(int players) {
        return Math.min(6, 2 + Math.max(0, players));
    }

    /** Its shift after a Courier arrives ({@code in}) or is broken. */
    public static int shift(int was, boolean in) {
        return Math.max(SHIFT_LEAST, Math.min(SHIFT_MOST, was + (in ? SHIFT_IN : -SHIFT_DOWN)));
    }

    /**
     * Each player meets a Courier at their own strain (G5, a public event): a blow from someone who meets
     * {@code striker} on one built at {@code built} lands this many times over, so it takes them as many blows as one of
     * their own would. Health scale goes as {@code health}.
     */
    public static double hitScale(double healthBuilt, double healthStriker) {
        return Math.max(0.25, Math.min(4, healthBuilt / Math.max(1e-6, healthStriker)));
    }

    /** And its blows on them land as one of their own strain's would ({@code damage} scales). */
    public static double harmScale(double damageBuilt, double damageTarget) {
        return Math.max(0.25, Math.min(4, damageTarget / Math.max(1e-6, damageBuilt)));
    }

    // --- after the cure (I1, G9) -----------------------------------------------------------------------------------

    /** In a cured world, a Hive seeds near someone without a Kernel of their own this share as often as before... */
    public static final double LINGER_RATE = 0.5;
    /** ...and starts this much weaker. */
    public static final int LINGER_START = 10;

    /** A lingering Hive's light: its colour washed most of the way to a cold grey. */
    public static int pale(int rgb) {
        int g = 0xB4;
        int r = ((rgb >> 16) & 255) * 45 / 100 + g * 55 / 100, gr = ((rgb >> 8) & 255) * 45 / 100 + g * 55 / 100, b = (rgb & 255) * 45 / 100 + g * 55 / 100;
        return r << 16 | gr << 8 | b;
    }

    // --- mentors (F4) ---------------------------------------------------------------------------------------------

    /** Renown a mentor earns when a newer Crew-mate gets a step they already have, by step. */
    public static int mentorRenown(Step s) {
        return switch (s) {
            case AWOKEN, HIVE -> 2;
            case HOLD, HIVE_CLEARED -> 4;
            case SOVEREIGN, COURIER -> 6;
            case HEGEMON, KERNEL -> 10;
            case BREACH -> 8;
            case SEAM, PLENUM -> 4;
            case ROOT, PLATING -> 8;
            case KNOT -> 10;
        };
    }

    /** What a mentor's research deed calls it ("Saw %s through"). */
    public static String mentorWords(Step s) {
        return switch (s) {
            case AWOKEN -> "a newcomer's first look at the Blight";
            case HIVE -> "a newcomer to their first Hive";
            case HIVE_CLEARED -> "a newcomer's first cleared Hive";
            case HOLD -> "a newcomer down their first Hold";
            case SOVEREIGN -> "a newcomer's first Sovereign";
            case COURIER -> "a newcomer's first Courier";
            case HEGEMON -> "a newcomer's first Hegemon";
            case KERNEL -> "a newcomer to their first Kernel";
            case BREACH -> "a newcomer through their first Breach";
            case SEAM -> "a newcomer across their first Stitch";
            case PLENUM -> "a newcomer drawing on their first Main";
            case ROOT -> "a newcomer cutting their first root";
            case PLATING -> "a newcomer cutting the Blight off a Strand";
            case KNOT -> "a newcomer's first Dragon";
        };
    }

    /**
     * Whether someone at {@code mentorLevel} who has the step mentors someone at {@code level} who just got it: they
     * must be clearly further along (a band of strain or more ahead), so equals helping each other aren't paid.
     */
    public static boolean mentors(int mentorLevel, int level) {
        return HiveGrowth.startStrain(mentorLevel) - HiveGrowth.startStrain(level) >= BAND_FROM[1]
                || mentorLevel - level >= 10;
    }
}
