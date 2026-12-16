package com.jams.relicforge.core.dressing;

import com.jams.relicforge.core.horde.VoxelTerrain;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.Random;

/**
 * A city of building shells in memory, for the dressing tests and benchmark: storeys with floors and roofs, inner walls
 * with doorways, window holes and a basement tunnel run. Covered = some solid block above within 40.
 */
public final class BoxCity implements DressView {
    public final VoxelTerrain t;
    public final LongOpenHashSet guarded = new LongOpenHashSet();
    private final int[] roof;

    public BoxCity(int size, long seed) {
        t = new VoxelTerrain(0, -16, 0, size, 80, size);
        Random r = new Random(seed);
        t.fill(0, -16, 0, size - 1, 0, size - 1, true);                 // ground
        t.fill(2, -12, 2, size - 3, -8, size - 3, false);               // a long tunnel under it all
        for (int bx = 0; bx + 24 <= size; bx += 32) for (int bz = 0; bz + 24 <= size; bz += 32) {
            int w = 16 + r.nextInt(9), d = 16 + r.nextInt(9), storeys = 1 + r.nextInt(5);
            int x0 = bx + 4, z0 = bz + 4, x1 = x0 + w, z1 = z0 + d;
            if (bx == 0 && bz == 0) {   // a lobby: one open hall, 7 high (the v3 hall pieces' test bed)
                t.fill(x0, 1, z0, x1, 8, z1, true);
                t.fill(x0 + 1, 1, z0 + 1, x1 - 1, 7, z1 - 1, false);
                t.fill(x0 + 2, 1, z1, x0 + 3, 2, z1, false);
                continue;
            }
            for (int s = 0; s < storeys; s++) {
                int y0 = 1 + s * 5;
                t.fill(x0, y0, z0, x1, y0 + 4, z1, true);
                t.fill(x0 + 1, y0, z0 + 1, x1 - 1, y0 + 3, z1 - 1, false);
                int mx = x0 + w / 2;                                    // inner wall with a doorway
                t.fill(mx, y0, z0 + 1, mx, y0 + 3, z1 - 1, true);
                t.fill(mx, y0, z0 + 3, mx, y0 + 1, z0 + 3, false);
                for (int wx = x0 + 3; wx < x1 - 2; wx += 4) t.fill(wx, y0 + 1, z0, wx + 1, y0 + 2, z0, false);  // windows
            }
            t.fill(x0 + 2, 1, z1, x0 + 3, 2, z1, false);                 // front door
        }
        roof = new int[size * size];
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) roof[x * size + z] = t.top(x, z);
    }

    @Override public boolean solid(int x, int y, int z) {
        return t.solid(x, y, z);
    }

    @Override public boolean air(int x, int y, int z) {
        return y >= t.minY() && y <= t.maxY() && x >= 0 && z >= 0 && x < t.sx && z < t.sz && !t.solid(x, y, z);
    }

    @Override public boolean covered(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= t.sx || z >= t.sz) return false;
        return roof[x * t.sz + z] > y;
    }

    @Override public boolean guarded(int x, int y, int z) {
        return guarded.contains(Dresser.key(x, y, z));
    }
}
