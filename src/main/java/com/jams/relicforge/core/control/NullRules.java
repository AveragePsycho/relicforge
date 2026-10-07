package com.jams.relicforge.core.control;

import java.util.ArrayList;
import java.util.List;

/**
 * Nullification zones (rf94e): where the power lands, a ring of dead black standing stones heaves up
 * out of the ground, and inside it no relic works for anyone, its caster included. Casts fizzle,
 * channels and toggles go out, relic projectiles drop dead at the edge, and movement boons won't
 * answer. Then the stones crumble. Ticks throughout; distances in blocks.
 */
public final class NullRules {
    private NullRules() {}

    /** The zone counts from this high above its centre down to this far below (a cylinder, like other areas). */
    public static final double BELOW = 1.5, ABOVE = 4;
    /** Stones rise over this many ticks, the nearest first; they crumble over the last {@link #CRUMBLE_TICKS}. */
    public static final int RISE_TICKS = 6, CRUMBLE_TICKS = 10;
    /** The zone is re-announced this often, so players who arrive late see it. */
    public static final int RESEND_TICKS = 40;

    /** Ticks a zone lasts. */
    public static int ticks(double seconds) {
        return (int) Math.round(Math.max(2, seconds) * 20);
    }

    /** Is a point {@code dx, dy, dz} from the centre inside a zone of {@code radius}? */
    public static boolean inside(double dx, double dy, double dz, double radius) {
        return dy >= -BELOW && dy <= ABOVE && dx * dx + dz * dz <= radius * radius;
    }

    /** One standing stone on the ring: where it is (angle round the centre), its height, width, lean outward and twist. */
    public record Stone(double angle, double height, double width, double lean, double twist) {}

    /**
     * The ring for a zone of {@code radius}: about one stone per 1.4 blocks of edge, irregular in spacing,
     * height and lean (from {@code seed}), so it reads as hewn, not drawn.
     */
    public static List<Stone> ring(double radius, long seed) {
        int n = (int) Math.max(6, Math.min(24, Math.round(Math.PI * 2 * radius / 1.4)));
        List<Stone> out = new ArrayList<>(n);
        long s = seed;
        for (int i = 0; i < n; i++) {
            s = mix(s + i);
            double r1 = unit(s), r2 = unit(mix(s ^ 0x9E37L)), r3 = unit(mix(s ^ 0x7F4AL)), r4 = unit(mix(s ^ 0x1234L));
            double angle = Math.PI * 2 * (i + (r1 - 0.5) * 0.5) / n;
            double height = 0.7 + r2 * 0.9;
            double width = 0.28 + r3 * 0.18;
            double lean = 0.08 + r4 * 0.18;
            out.add(new Stone(angle, height, width, lean, r1 * Math.PI));
        }
        return out;
    }

    /** How far a stone has risen, 0 to 1, {@code age} ticks into a zone that lasts {@code life}. */
    public static double risen(double age, int life) {
        if (age < 0) return 0;
        double up = Math.min(1, age / RISE_TICKS);
        up = 1 - (1 - up) * (1 - up);
        double down = Math.max(0, Math.min(1, (life - age) / CRUMBLE_TICKS));
        return Math.min(up, down);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    private static double unit(long v) {
        return (v >>> 11) * 0x1.0p-53;
    }
}
