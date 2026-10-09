package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * Amalgams (layer 4 of project files blight/blight-design.md): a Hive wears what it has eaten. At high strain a blighted
 * creature carries the bodies of its Hive's victims grown into it, half sunk into its back and flanks, writhing. Each
 * one is more of it to kill: as its health falls past each mark a body tears loose and fights on its own.
 *
 * <p>Pure and seeded. Angles are degrees; an anchor's azimuth is measured round the host from straight ahead.
 */
public final class Amalgam {
    private Amalgam() {}

    /** Strain from which a creature turning wears its Hive's victims. */
    public static final int FROM = 30;
    /** The most bodies one creature wears (a Hive Lord wears one more). */
    public static final int MAX = 3, LORD_MAX = 4;
    /** Max health added per body worn (as a share of its own). */
    public static final double HEALTH_PER = 0.35;
    /** Kinds a Hive remembers having eaten (newest kept). */
    public static final int EATEN_KEEP = 8;

    /** Bodies a creature at {@code strain} wears: none below {@link #FROM}, then 1, one more every 30 strain. */
    public static int count(int strain, boolean lord) {
        if (strain < FROM) return lord ? 1 : 0;
        return Math.min(lord ? LORD_MAX : MAX, 1 + (strain - FROM) / 30 + (lord ? 1 : 0));
    }

    /** Which of {@code eaten} it wears: {@code n} picks, different kinds while there are enough. */
    public static List<String> pick(long seed, List<String> eaten, int n) {
        List<String> out = new ArrayList<>();
        if (eaten.isEmpty() || n <= 0) return out;
        SeededRandom rng = new SeededRandom(seed ^ 0xA3A1_6A3AL);
        List<String> pool = new ArrayList<>(eaten);
        for (int i = 0; i < n; i++) {
            if (pool.isEmpty()) pool.addAll(eaten);
            out.add(pool.remove(rng.nextInt(pool.size())));
        }
        return out;
    }

    /**
     * The share of its health below which body {@code index} (of {@code grown}) tears loose: evenly spaced, the last
     * body going at {@code 1/(grown+1)}.
     */
    public static double shedAt(int index, int grown) {
        return (grown - index) / (double) (grown + 1);
    }

    /** How many bodies should have torn loose by {@code healthShare}. */
    public static int shed(double healthShare, int grown) {
        int n = 0;
        while (n < grown && healthShare < shedAt(n, grown)) n++;
        return n;
    }

    /** A torn-loose body's strain: half its host's. */
    public static int shedStrain(int strain) {
        return Math.max(0, strain) / 2;
    }

    /**
     * Where body {@code index} of {@code n} sits on its host: round the back half (azimuth 70 to 290), at a share of
     * the host's height, leaning out by {@code tilt}, half sunk in.
     */
    public record Anchor(double azimuth, double height, double tilt, double roll, double sink, double phase) {}

    public static Anchor anchor(long seed, int index, int n) {
        SeededRandom rng = new SeededRandom(seed * 31 + index * 0x9E37L);
        double span = 220.0 / Math.max(1, n);
        double az = 70 + (index + 0.5) * span + (rng.nextDouble() - 0.5) * span * 0.4;
        if (n == 1) az = 180 + (rng.nextDouble() - 0.5) * 30;
        return new Anchor(az, 0.6 + rng.nextDouble() * 0.25, 25 + rng.nextDouble() * 35, (rng.nextDouble() - 0.5) * 30,
                0.3 + rng.nextDouble() * 0.15, rng.nextDouble() * Math.PI * 2);
    }

    /** How big a worn body is drawn: about half its host's height, never above its own size or below a quarter. */
    public static double scale(double hostHeight, double bodyHeight) {
        if (bodyHeight <= 1e-3) return 0.5;
        return Math.max(0.25, Math.min(1.0, hostHeight * 0.55 / bodyHeight));
    }
}
