package com.jams.relicforge.core.flash;

import java.util.List;

/** Which mark a flash goes to: the one nearest the bearer's look, within the cone and the reach. Pure. */
public final class FlashAim {
    private FlashAim() {}

    /** A mark that could be flashed to, where it is now (only marks in the bearer's world). */
    public record Candidate(String id, double x, double y, double z) {}

    /**
     * The id of the candidate whose direction from {@code eye} is nearest the look {@code (lx, ly, lz)}, within
     * {@code coneDeg} degrees and {@code reach} blocks; null for none.
     */
    public static String pick(List<Candidate> marks, double ex, double ey, double ez, double lx, double ly, double lz, double coneDeg, double reach) {
        double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (ll < 1e-9) return null;
        double cos = Math.cos(Math.toRadians(coneDeg));
        String best = null;
        double bestDot = cos;
        for (Candidate c : marks) {
            double dx = c.x() - ex, dy = c.y() - ey, dz = c.z() - ez;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-6 || d > reach) continue;
            double dot = (dx * lx + dy * ly + dz * lz) / (d * ll);
            if (dot >= bestDot) {
                bestDot = dot;
                best = c.id();
            }
        }
        return best;
    }
}
