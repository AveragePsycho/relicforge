package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HiveRegradeTest {
    /** A dug square from -r to r, its edge the ring round it at {@code height(x, z)}. */
    private static Map<Long, Integer> heal(int r, java.util.function.IntBinaryOperator height) {
        Set<Long> dug = new HashSet<>();
        Map<Long, Integer> edge = new HashMap<>();
        for (int x = -r - 1; x <= r + 1; x++)
            for (int z = -r - 1; z <= r + 1; z++) {
                if (Math.abs(x) <= r && Math.abs(z) <= r) dug.add(HiveRegrade.column(x, z));
                else edge.put(HiveRegrade.column(x, z), height.applyAsInt(x, z));
            }
        return HiveRegrade.heights(dug, edge);
    }

    @Test
    void flatLandHealsFlat() {
        Map<Long, Integer> h = heal(8, (x, z) -> 70);
        assertEquals(17 * 17, h.size());
        assertTrue(h.values().stream().allMatch(y -> y == 70));
    }

    @Test
    void aCutHillGrowsBackAsASlope() {
        // The land rises one block per block east: the healed ground follows it across the dug square.
        Map<Long, Integer> h = heal(6, (x, z) -> 64 + x);
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++)
                assertEquals(64 + x, h.get(HiveRegrade.column(x, z)), 1, "column " + x + "," + z);
    }

    @Test
    void columnKeysRoundTrip() {
        for (int[] c : new int[][]{{0, 0}, {-1, 5}, {30_000_000, -30_000_000}, {-7, -9}}) {
            long k = HiveRegrade.column(c[0], c[1]);
            assertEquals(c[0], HiveRegrade.x(k));
            assertEquals(c[1], HiveRegrade.z(k));
        }
    }

    @Test
    void noEdgeNoHeights() {
        assertTrue(HiveRegrade.heights(Set.of(HiveRegrade.column(0, 0)), Map.of()).isEmpty());
    }

    @Test
    void theSeamIsMostlyOreAndSometimesRich() {
        Random rng = new Random(539);
        Map<HiveRegrade.Ore, Integer> seen = new EnumMap<>(HiveRegrade.Ore.class);
        int n = 20_000;
        for (int i = 0; i < n; i++) seen.merge(HiveRegrade.ore(rng.nextDouble(), false), 1, Integer::sum);
        assertTrue(seen.getOrDefault(HiveRegrade.Ore.ROCK, 0) < n / 2, "more ore than rock");
        assertTrue(seen.containsKey(HiveRegrade.Ore.DIAMOND) && seen.containsKey(HiveRegrade.Ore.EMERALD));
        assertFalse(seen.containsKey(HiveRegrade.Ore.QUARTZ), "no Nether ore in the overworld");
        assertEquals(HiveRegrade.Ore.ROCK, HiveRegrade.ore(0, true));
        assertEquals(HiveRegrade.Ore.ANCIENT_DEBRIS, HiveRegrade.ore(0.9999, true));
    }
}
