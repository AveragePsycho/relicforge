package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.Aspect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where and when Hegemons appear (part 3, section 9, step 6). Three ways: a Hold left too long <b>ascends</b> (its
 * Sovereign is unmade and a Crucible grows under its Throne), three or more fed Hives <b>converge</b> (a day of
 * filaments arcing between their Hearts, then a Spire breaks the surface over a Crucible), and every 10th floor of the
 * Underbelly is a Crucible. None of them near world spawn, before the world has seen a Sovereign dethroned, on
 * Peaceful, with the game rule off, or within {@link #APART} of another live Hegemon. Pure.
 */
public final class HegemonSpawn {
    private HegemonSpawn() {}

    /** A Hold ascends once it has been left alone this long (7 in-game days)... */
    public static final long ASCEND_AFTER = 7 * 24_000L;
    /** ...or its Hive's strain reaches this. */
    public static final int ASCEND_STRAIN = 150;
    /** An ascended Hold's Hegemon: this much over its Hive's strain. */
    public static final int ASCEND_BONUS = 20;

    /** A Convergence: this many Hives or more, within {@link #REACH} of one another's middle, fed this much between them. */
    public static final int CONVERGE_HIVES = 3, CONVERGE_FOOD = 120, REACH = 512;
    /** At most this many Hives in one Convergence (the best fed). */
    public static final int CONVERGE_MOST = 5;
    /** How long its filaments arc across the sky before the Spire rises: an in-game day. */
    public static final long ARC_TICKS = 24_000;
    /** A Convergence's Hegemon: this much over the strongest of its Hives. */
    public static final int CONVERGE_BONUS = 30;
    /** What its Hives feed it while it stands: strain added to its Hegemon when it rises, at most. */
    public static final int FED_MOST = 30;

    /** Never within this of world spawn, nor this close to another live Hegemon. */
    public static final int SPAWN_CLEAR = 1024, APART = 1024;

    /** Every this-many-th floor of the Underbelly is a Crucible. */
    public static final int UNDERBELLY_EVERY = 10;

    /**
     * Whether a Hold ascends now: left alone (nobody on any of its floors) for {@link #ASCEND_AFTER} since it dug in or
     * was last visited, or its Hive's strain has reached {@link #ASCEND_STRAIN}. Never with someone down there.
     */
    public static boolean ascends(long now, long dugAt, long lastVisit, int hiveStrain, boolean occupied) {
        if (occupied) return false;
        return hiveStrain >= ASCEND_STRAIN || now - Math.max(dugAt, lastVisit) >= ASCEND_AFTER;
    }

    public static int ascensionStrain(int hiveStrain) {
        return Math.max(Hegemon.MIN_STRAIN, hiveStrain + ASCEND_BONUS);
    }

    public static int convergenceStrain(int strongest) {
        return Math.max(Hegemon.MIN_STRAIN, strongest + CONVERGE_BONUS);
    }

    /** A Hive as a Convergence sees it. */
    public record HiveAt(long id, double x, double z, int food, int strain) {}

    /**
     * Whether these Hives converge, and which: round each Hive, the others within {@link #REACH} of it; the best fed
     * {@link #CONVERGE_MOST} of those (it among them), if there are {@link #CONVERGE_HIVES} or more and their food
     * comes to {@link #CONVERGE_FOOD}. The richest such group wins; empty for none.
     */
    public static List<HiveAt> converge(List<HiveAt> hives) {
        List<HiveAt> best = List.of();
        int bestFood = -1;
        for (HiveAt h : hives) {
            List<HiveAt> near = new ArrayList<>();
            for (HiveAt o : hives) if (o == h || dist(h, o) <= REACH) near.add(o);
            if (near.size() < CONVERGE_HIVES) continue;
            near.sort(Comparator.comparingInt(HiveAt::food).reversed().thenComparingLong(HiveAt::id));
            List<HiveAt> group = new ArrayList<>(near.subList(0, Math.min(CONVERGE_MOST, near.size())));
            if (!group.contains(h)) {
                group.set(group.size() - 1, h);
            }
            int food = group.stream().mapToInt(HiveAt::food).sum();
            if (food < CONVERGE_FOOD) continue;
            if (food > bestFood) {
                bestFood = food;
                best = group;
            }
        }
        return best;
    }

    /** The middle of a Convergence's Hives (x, z), where its Spire rises. */
    public static double[] centre(List<HiveAt> group) {
        double x = 0, z = 0;
        for (HiveAt h : group) {
            x += h.x();
            z += h.z();
        }
        return new double[]{x / group.size(), z / group.size()};
    }

    private static double dist(HiveAt a, HiveAt b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    /**
     * Whether a Hegemon may appear at a place {@code fromSpawn} blocks (across) from world spawn, with the nearest live
     * one {@code nearestLive} away (or {@link Double#POSITIVE_INFINITY}).
     */
    public static boolean allowed(boolean rule, boolean peaceful, boolean anyDethroned, double fromSpawn, double nearestLive) {
        return rule && !peaceful && anyDethroned && fromSpawn >= SPAWN_CLEAR && nearestLive >= APART;
    }

    /**
     * A filament's point {@code t} (0-1) of the way from {@code a} to {@code b}: a high arc across the sky (at least 60
     * over its ends, higher the further apart they are), down into the Hearts at its ends.
     */
    public static V3 arc(V3 a, V3 b, double t) {
        double across = Math.hypot(b.x() - a.x(), b.z() - a.z());
        double rise = Math.max(60, across / 3) + Math.abs(a.y() - b.y()) / 2;
        return new V3(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t + rise * Math.sin(Math.PI * t), a.z() + (b.z() - a.z()) * t);
    }

    /** Whether floor {@code floor} (1 first) of the Underbelly is a Crucible. */
    public static boolean underbellyCrucible(int floor) {
        return floor > 0 && floor % UNDERBELLY_EVERY == 0;
    }

    /**
     * The aspect an Underbelly Hegemon takes from the floors above it (nearest first): the most common of the last
     * {@link #UNDERBELLY_EVERY}, the nearest on a tie.
     */
    public static Aspect underbellyAspect(List<Aspect> above) {
        if (above.isEmpty()) return Aspect.HOLLOW;
        List<Aspect> last = above.subList(0, Math.min(UNDERBELLY_EVERY, above.size()));
        Aspect best = last.get(0);
        int most = 0;
        for (Aspect a : last) {
            int n = 0;
            for (Aspect b : last) if (a == b) n++;
            if (n > most) {
                most = n;
                best = a;
            }
        }
        return best;
    }
}
