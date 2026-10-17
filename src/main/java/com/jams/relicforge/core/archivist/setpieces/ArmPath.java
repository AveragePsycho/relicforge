package com.jams.relicforge.core.archivist.setpieces;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Reach's arm as real blocks (design 6.2: "where you climb, real blocks that shift once per beat"): a walkable
 * ridge three wide from the wrist on the ground up toward the tear, rising a block for every one and a half along,
 * swaying sideways on the Blight's beat, more the higher it goes, so its foot stays planted. The thread-seams sit at
 * fixed shares of its length. Pure: the server builds it and the tests walk it.
 */
public final class ArmPath {
    private ArmPath() {}

    /** How far along each block of rise, how wide the ridge is either side of its spine, and its thickness. */
    public static final double RUN = 1.5;
    public static final int HALF = 1, THICK = 2;
    /** Most sway at the top, in blocks. */
    public static final int SWAY = 3;
    /** Where the seams sit along the arm (share of its rise). */
    public static final double[] SEAMS = {0.3, 0.55, 0.8};
    public static final int SHELL = 0, LIT = 1;

    /** A block of the arm: where, and whether it is shell or a lit band. */
    public record Voxel(int x, int y, int z, int kind) {}

    /**
     * The spine point {@code step} blocks up an arm of {@code rise} blocks from the wrist (wx, wy, wz) heading
     * toward (tx, tz), at beat {@code beat}: {x, y, z} as doubles.
     */
    public static double[] spine(int wx, int wy, int wz, int tx, int tz, int rise, int step, long beat) {
        double dx = tx - wx, dz = tz - wz, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-6) {
            dx = 1;
            dz = 0;
            len = 1;
        }
        double ux = dx / len, uz = dz / len;
        double along = step * RUN;
        double f = rise <= 0 ? 0 : step / (double) rise;
        double side = sway(beat) * f;
        return new double[] {wx + 0.5 + ux * along - uz * side, wy + 1 + step, wz + 0.5 + uz * along + ux * side};
    }

    /** The sideways lean at the top this beat, -SWAY to SWAY, a slow uneven swing. */
    public static double sway(long beat) {
        return Math.round(SWAY * Math.sin(beat * 0.9) * 0.7 + SWAY * 0.3 * Math.sin(beat * 2.3));
    }

    /** Every block of the arm this beat, without repeats (a lit band every sixth step). */
    public static List<Voxel> blocks(int wx, int wy, int wz, int tx, int tz, int rise, long beat) {
        Map<Long, Voxel> out = new LinkedHashMap<>();
        double dx = tx - wx, dz = tz - wz, len = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        double px = len < 1e-3 ? 0 : -dz / len, pz = len < 1e-3 ? 1 : dx / len;
        for (int step = 0; step <= rise; step++) {
            double[] c = spine(wx, wy, wz, tx, tz, rise, step, beat);
            int kind = step % 6 == 3 ? LIT : SHELL;
            for (int w = -HALF; w <= HALF; w++) {
                for (int t = 0; t < THICK; t++) {
                    int x = (int) Math.floor(c[0] + px * w), y = (int) Math.floor(c[1]) - 1 - t, z = (int) Math.floor(c[2] + pz * w);
                    // half a step on, so the ridge has no gaps where it rises
                    out.putIfAbsent(key(x, y, z), new Voxel(x, y, z, kind));
                    int x2 = (int) Math.floor(c[0] + px * w + (dx / len) * RUN * 0.5), z2 = (int) Math.floor(c[2] + pz * w + (dz / len) * RUN * 0.5);
                    out.putIfAbsent(key(x2, y, z2), new Voxel(x2, y, z2, kind));
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Where seam {@code i} stands this beat (on top of the ridge). */
    public static double[] seam(int wx, int wy, int wz, int tx, int tz, int rise, int i, long beat) {
        int step = (int) Math.round(SEAMS[i] * rise);
        return spine(wx, wy, wz, tx, tz, rise, step, beat);
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
