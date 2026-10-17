package com.jams.relicforge.core.archivist.setpieces;

import java.util.ArrayList;
import java.util.List;

/**
 * One of the Witness's rings as an arena (design Act 3, the Wheels): a flat band of pale gold and stone high over the
 * tear, a low parapet round both edges, its sealed eyes set round it. The ring turns: its eyes travel round it on the
 * Blight's beat. Pure: the server builds it and the tests check it closes.
 */
public final class RingArena {
    private RingArena() {}

    public static final int FLOOR = 0, TRIM = 1, PARAPET = 2;

    public record Voxel(int dx, int dy, int dz, int kind) {}

    /** The ring's blocks, as offsets from its centre at floor level. */
    public static List<Voxel> blocks(int in, int out) {
        List<Voxel> v = new ArrayList<>();
        for (int dx = -out - 1; dx <= out + 1; dx++) {
            for (int dz = -out - 1; dz <= out + 1; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r < in - 1 || r >= out + 1) continue;
                boolean edge = r < in || r >= out;
                if (edge) {
                    v.add(new Voxel(dx, 0, dz, TRIM));
                    v.add(new Voxel(dx, 1, dz, PARAPET));
                } else {
                    // a gold seam every so often round the band
                    double a = Math.atan2(dz, dx);
                    boolean seam = Math.abs(Math.sin(a * 12)) < 0.06;
                    v.add(new Voxel(dx, 0, dz, seam ? TRIM : FLOOR));
                }
                v.add(new Voxel(dx, -1, dz, TRIM));
            }
        }
        return v;
    }

    /** Where eye {@code i} of {@code n} sits on a ring at beat {@code beat}: {dx, dz} from the centre, the ring turning. */
    public static double[] eye(int in, int out, int i, int n, long beat, int ring) {
        double turn = (ring % 2 == 0 ? 1 : -1) * beat * 0.035;
        double a = 2 * Math.PI * i / n + turn + ring * 0.6;
        double r = (in + out) / 2.0;
        return new double[] {Math.cos(a) * r, Math.sin(a) * r};
    }

    /** Whether a column offset (dx, dz) from the centre is on the band you stand on. */
    public static boolean onBand(double dx, double dz, int in, int out) {
        double r = Math.sqrt(dx * dx + dz * dz);
        return r >= in && r < out;
    }
}
