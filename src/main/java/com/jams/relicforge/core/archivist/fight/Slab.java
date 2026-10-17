package com.jams.relicforge.core.archivist.fight;

import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.Arrays;

/**
 * The one storey of a Backrooms level that a bleed lays across the Grounds: its bottom storey, from the floor block to
 * the ceiling. Found by looking down a handful of columns of the level's plan for where open room first starts above
 * solid floor and where it stops, and taking the commonest answer. Pure.
 */
public record Slab(int floor, int ceiling) {
    /** Blocks from the floor block up to the ceiling block, both included. */
    public int height() {
        return ceiling - floor + 1;
    }

    /** The storey of {@code plan}, sampled round (x, z). */
    public static Slab of(LevelPlan plan, int x, int z, Epochs epochs) {
        int n = 0;
        int[] floors = new int[25], ceilings = new int[25];
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                int[] col = new int[plan.height()];
                plan.fill(x + i * 7, z + j * 7, 1, 1, epochs, (bx, by, bz, tile) -> {
                    if (by >= 0 && by < col.length) col[by] = tile;
                });
                int[] got = storey(col);
                if (got == null) continue;
                floors[n] = got[0];
                ceilings[n] = got[1];
                n++;
            }
        }
        if (n == 0) return new Slab(0, Math.min(plan.height() - 1, 5));
        return new Slab(mode(Arrays.copyOf(floors, n)), mode(Arrays.copyOf(ceilings, n)));
    }

    /** In one column of tiles: the floor block under the first open air, and the first solid block above it. */
    static int[] storey(int[] col) {
        for (int y = 0; y + 1 < col.length; y++) {
            if (Tile.kind(col[y]) == Tile.AIR || Tile.kind(col[y + 1]) != Tile.AIR) continue;
            for (int c = y + 2; c < col.length; c++) {
                if (Tile.kind(col[c]) != Tile.AIR) return c - y >= 3 && c - y <= 16 ? new int[]{y, c} : null;
            }
            return null;
        }
        return null;
    }

    static int mode(int[] v) {
        Arrays.sort(v);
        int best = v[0], bestRun = 0, run = 0;
        for (int i = 0; i < v.length; i++) {
            run = i > 0 && v[i] == v[i - 1] ? run + 1 : 1;
            if (run > bestRun) {
                bestRun = run;
                best = v[i];
            }
        }
        return best;
    }
}
