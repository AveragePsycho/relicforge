package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Column;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Light;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Mood;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Solid;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Level 0's floor plan: connected everywhere, the same whichever way it's sampled, and varied. */
class BackroomsTest {
    static final int SPAN = BackroomsLayout.SPAN;

    /** Every walkable column in a block of whole regions (negative coordinates included) reaches every other. */
    @Test
    void everyFloorBlockConnects() {
        for (long seed = 0; seed < 6; seed++) {
            BackroomsLayout.Sampler s = new BackroomsLayout(seed).sampler();
            int x0 = -2 * SPAN, size = 4 * SPAN;
            boolean[] walk = new boolean[size * size];
            int total = 0, start = -1;
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    Column c = s.at(x0 + x, x0 + z);
                    if (c.solid() == Solid.AIR) {
                        walk[x + z * size] = true;
                        total++;
                        if (start < 0) start = x + z * size;
                    }
                }
            }
            boolean[] seen = new boolean[walk.length];
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(start);
            seen[start] = true;
            int reached = 0;
            while (!q.isEmpty()) {
                int i = q.poll();
                reached++;
                int x = i % size, z = i / size;
                int[][] nb = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
                for (int[] n : nb) {
                    if (n[0] < 0 || n[1] < 0 || n[0] >= size || n[1] >= size) continue;
                    int j = n[0] + n[1] * size;
                    if (walk[j] && !seen[j]) { seen[j] = true; q.add(j); }
                }
            }
            assertEquals(total, reached, "seed " + seed + ": unreachable floor");
        }
    }

    /** A chunk generated alone sees exactly what a neighbour's sampler sees: no seams. */
    @Test
    void samplingOrderNeverChangesAColumn() {
        BackroomsLayout layout = new BackroomsLayout(42);
        BackroomsLayout.Sampler shared = layout.sampler();
        for (int z = -SPAN - 20; z < SPAN + 20; z += 7) {
            for (int x = -SPAN - 20; x < SPAN + 20; x += 5) {
                assertEquals(layout.at(x, z), shared.at(x, z), "column " + x + "," + z);
            }
        }
    }

    @Test
    void everyMoodAndLightShowsUp() {
        BackroomsLayout layout = new BackroomsLayout(7);
        Set<Mood> moods = EnumSet.noneOf(Mood.class);
        for (int rz = -6; rz < 6; rz++) for (int rx = -6; rx < 6; rx++) moods.add(layout.mood(rx, rz));
        assertEquals(EnumSet.allOf(Mood.class), moods);

        BackroomsLayout.Sampler s = layout.sampler();
        Set<Light> lights = EnumSet.noneOf(Light.class);
        int air = 0, n = 0;
        for (int z = 0; z < 2 * SPAN; z++) {
            for (int x = 0; x < 2 * SPAN; x++) {
                Column c = s.at(x, z);
                lights.add(c.light());
                if (c.solid() == Solid.AIR) air++;
                n++;
            }
        }
        assertEquals(EnumSet.allOf(Light.class), lights);
        double open = air / (double) n;
        assertTrue(open > 0.6 && open < 0.95, "open share " + open);
    }
}
