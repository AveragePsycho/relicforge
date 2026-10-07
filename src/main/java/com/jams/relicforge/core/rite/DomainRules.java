package com.jams.relicforge.core.rite;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape and rules of an established domain ({@link DomainRite}, rf89), apart from the world: which
 * blocks make its shell and when each starts to close, who counts as inside, how cracked it looks, and
 * who wins when two domains clash. Distances in blocks, times in ticks.
 */
public final class DomainRules {
    private DomainRules() {}

    /** The shell closes from the ground up over this many ticks; the crown goes in last. */
    public static final int CLOSE_TICKS = 30;
    /** Above this share of the radius the shell is crystal (the crown); below it, masonry. */
    public static final double CROWN_FROM = 0.6;
    /** Two domains this close in strength both collapse (a share of the stronger). */
    public static final double CLASH_TIE = 0.05;
    /** What an explosion against the shell costs it. */
    public static final double EXPLOSION_DAMAGE = 20;
    /** What a projectile against the shell costs it. */
    public static final double PROJECTILE_DAMAGE = 4;
    /** What digging a shell block out (from outside) costs it. */
    public static final double DIG_DAMAGE = 8;
    /** Shell blocks within this distance of a blow show its cracks. */
    public static final double CRACK_SPREAD = 2.5;

    /**
     * One block of the shell: its offset from the centre (the caster's feet), the tick it starts to
     * close in, and whether it's crown crystal rather than wall masonry.
     */
    public record Cell(int dx, int dy, int dz, int delay, boolean crown) {}

    /**
     * Every block of a sphere's shell of {@code radius}: the outer skin of a ball, so nothing can slip
     * from inside to out between its blocks. Below the feet it is placed only where there is no ground
     * (caves, a cliff edge), so the ball is sealed underneath too. Walls first, the crown last.
     */
    public static List<Cell> shell(int radius) {
        List<Cell> out = new ArrayList<>();
        int r = Math.max(1, radius);
        for (int dx = -r - 1; dx <= r + 1; dx++) {
            for (int dy = -r - 1; dy <= r + 1; dy++) {
                for (int dz = -r - 1; dz <= r + 1; dz++) {
                    if (!ball(dx, dy, dz, r)) continue;
                    if (ball(dx + 1, dy, dz, r) && ball(dx - 1, dy, dz, r) && ball(dx, dy + 1, dz, r) && ball(dx, dy - 1, dz, r)
                            && ball(dx, dy, dz + 1, r) && ball(dx, dy, dz - 1, r)) continue;
                    out.add(new Cell(dx, dy, dz, closeDelay(dy, r), dy >= CROWN_FROM * r));
                }
            }
        }
        out.sort(java.util.Comparator.comparingInt(Cell::delay));
        return out;
    }

    /** Whether the block at this offset from the centre is in the shell's layer (whatever stands there). */
    public static boolean inShell(int dx, int dy, int dz, int radius) {
        int r = Math.max(1, radius);
        return ball(dx, dy, dz, r) && !(ball(dx + 1, dy, dz, r) && ball(dx - 1, dy, dz, r) && ball(dx, dy + 1, dz, r)
                && ball(dx, dy - 1, dz, r) && ball(dx, dy, dz + 1, r) && ball(dx, dy, dz - 1, r));
    }

    /** The solid ball the shell is the skin of. */
    static boolean ball(int dx, int dy, int dz, int r) {
        return dx * dx + dy * dy + dz * dz <= (r + 0.5) * (r + 0.5);
    }

    /** When a shell block {@code dy} above the feet starts to close: rising rows later, the ground at once. */
    public static int closeDelay(int dy, int radius) {
        if (dy <= 0) return 0;
        return (int) Math.round(CLOSE_TICKS * Math.min(1.0, dy / (double) Math.max(1, radius)));
    }

    /** Whether a point {@code dist} from the centre is inside the shell (not in it). */
    public static boolean inside(double dist, int radius) {
        return dist < radius - 0.5;
    }

    /** Whether a point is outside the shell (beyond it, not in it). */
    public static boolean outside(double dist, int radius) {
        return dist > radius + 0.5;
    }

    /** Whether two domains this far apart would cut into each other. */
    public static boolean overlap(double dist, int radiusA, int radiusB) {
        return dist < radiusA + radiusB + 1;
    }

    /**
     * How strong a domain is in a clash: the relic's hit, raised by the caster's element power, and
     * how much of the shell still stands.
     */
    public static double power(double damage, double elementPower, double integrity) {
        return Math.max(0, damage) * (1 + Math.max(0, elementPower)) * Math.max(0, integrity) / 75.0;
    }

    /** 1 if {@code a} wins a clash, -1 if {@code b} does, 0 if they're too close to call (both collapse). */
    public static int clash(double a, double b) {
        double top = Math.max(a, b);
        if (top <= 0 || Math.abs(a - b) <= top * CLASH_TIE) return 0;
        return a > b ? 1 : -1;
    }

    /** The vanilla crack stage (0 to 9, -1 for none) a shell this worn shows where it was struck. */
    public static int crackStage(double integrity, double max) {
        if (max <= 0) return -1;
        double worn = 1 - Math.max(0, Math.min(1, integrity / max));
        if (worn <= 0) return -1;
        return Math.max(0, Math.min(9, (int) Math.ceil(worn * 10) - 1));
    }

    /** Ticks the sure-hit beat takes, from the rite's seconds. */
    public static int beatTicks(double seconds) {
        return Math.max(10, (int) Math.round(seconds * 20));
    }
}
