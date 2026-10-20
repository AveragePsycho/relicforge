package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;

import static com.jams.relicforge.core.archivist.inside.Bands.HEART_HIGH;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_R;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_X;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;

/**
 * The Heart's chamber inside the sun-eye (blight/archivist-inside-design.md I12A; its details wait on H1-H8): for now a
 * plain round hall {@link Bands#HEART_R} round and {@link Bands#HEART_HIGH} high, its floor the eye's iris seen from
 * behind (rings of gold plate round a dark pupil), walled and vaulted in its tissue. Not looping: one hall, round
 * ({@link Bands#HEART_X}, {@link Bands#HEART_Z}). Pure.
 */
public final class HeartPlan {
    private HeartPlan() {}

    /** The pupil's radius, and how far apart the iris's rings of plate are. */
    public static final int PUPIL = 14, IRIS_RING = 12;

    /** How far (x, z) is from the chamber's middle, across the floor. */
    public static double reach(double x, double z) {
        return Math.hypot(x - HEART_X - 0.5, z - HEART_Z - 0.5);
    }

    static void column(int x, int z, int minY, int maxY, Sink s) {
        double r = reach(x + 0.5, z + 0.5);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1, top = FLOOR + HEART_HIGH;
        if (r > HEART_R + 3) return;
        if (r > HEART_R + 2) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        if (r > HEART_R) {
            // the wall, its ribs every so often round it
            boolean rib = Math.floorMod((int) Math.round(Math.atan2(z - HEART_Z, x - HEART_X) * 60), 12) == 0;
            for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, top); y++) s.put(x, y, z, rib ? Fill.PLATE_RIB : Fill.TISSUE_DEEP, 0);
            return;
        }
        // the floor: the iris from behind, rings of plate round the pupil
        if (FLOOR >= lo && FLOOR <= hi) {
            Fill f = r < PUPIL - 1 ? Fill.LENS : r < PUPIL ? Fill.LENS_RIM : Math.floorMod((int) r, IRIS_RING) == 0 ? Fill.PLATE_RIB : Fill.PLATE;
            s.put(x, FLOOR, z, f, 0);
        }
        for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, r < PUPIL ? Fill.PUPIL : Fill.PLATE_DARK, 0);
        // the vault, a dome down from the top
        double dome = top - (HEART_HIGH * 0.35) * (r / HEART_R) * (r / HEART_R);
        int vault = (int) Math.floor(dome);
        for (int y = Math.max(lo, vault); y <= Math.min(hi, top); y++) s.put(x, y, z, y == vault ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
        for (int y = Math.max(lo, top + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
    }
}
