package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HoldRuinTest {
    /** A box of floor from -r to r across, y0 to y1 up, with flat land round it at {@code land}. */
    private static int[] ruin(int r, int y0, int y1, int land, List<int[]> cells) {
        Map<Long, Integer> edge = new HashMap<>();
        for (int x = -r - 1; x <= r + 1; x++)
            for (int z = -r - 1; z <= r + 1; z++) {
                if (Math.abs(x) <= r && Math.abs(z) <= r) for (int y = y0; y <= y1; y++) cells.add(new int[]{x, y, z});
                else edge.put(HiveRegrade.column(x, z), land);
            }
        return HoldRuin.depths(cells, edge);
    }

    @Test
    void floorStandingInTheOpenAirComesDown() {
        // Rf550 (Jams's screenshot): a first floor under a tall Apex, all of it over the land: nothing of it stays.
        List<int[]> cells = new ArrayList<>();
        int[] d = ruin(10, 80, 92, 70, cells);
        for (int v : d) assertEquals(HoldRuin.AIR, v);
    }

    @Test
    void buriedFloorFillsBackToGround() {
        List<int[]> cells = new ArrayList<>();
        int[] d = ruin(10, 40, 52, 70, cells);
        for (int i = 0; i < d.length; i++) assertEquals(70 - cells.get(i)[1], d[i], "every cell under the land is ground again");
    }

    @Test
    void floorBreakingTheSurfaceIsCutBackToTheLandsTop() {
        List<int[]> cells = new ArrayList<>();
        int[] d = ruin(6, 60, 80, 70, cells);
        for (int i = 0; i < d.length; i++) {
            int y = cells.get(i)[1];
            if (y > 70) assertEquals(HoldRuin.AIR, d[i]);
            else assertEquals(70 - y, d[i]);
        }
    }

    @Test
    void noLandRoundItLeavesOnlyAir() {
        List<int[]> cells = List.of(new int[]{0, 64, 0}, new int[]{1, 64, 0});
        for (int v : HoldRuin.depths(cells, Map.of())) assertEquals(HoldRuin.AIR, v);
    }
}
