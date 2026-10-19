package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.BlockShapes;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf204: summon, set_block, attribute, teleport and recall. */
class WorldPrimitivesTest {
    private static Set<String> keys(List<int[]> offsets) {
        Set<String> out = new HashSet<>();
        for (int[] o : offsets) out.add(o[0] + "," + o[1] + "," + o[2]);
        return out;
    }

    @Test
    void wallsStandAcrossTheAim() {
        // Aiming north (-z): the wall runs east-west, 5 wide, 3 tall, centred.
        List<int[]> wall = BlockShapes.offsets("wall", 2, 5, 3, 0, -1);
        assertEquals(15, wall.size());
        for (int[] o : wall) {
            assertEquals(0, o[2], "a wall across a northward aim has no depth");
            assertTrue(Math.abs(o[0]) <= 2 && o[1] >= 0 && o[1] < 3);
        }
        assertArrayEquals(new int[]{0, 0, 0}, wall.get(0), "the middle comes first");
        // Aimed on the diagonal, the wall stays closed: every step touches the last on an edge or a corner.
        List<int[]> diagonal = BlockShapes.offsets("wall", 2, 7, 1, 1, 1);
        for (int[] a : diagonal) {
            boolean touches = diagonal.stream().anyMatch(b -> b != a && Math.abs(a[0] - b[0]) <= 1 && Math.abs(a[2] - b[2]) <= 1);
            assertTrue(touches);
        }
    }

    @Test
    void ringsDomesFloorsAndPillars() {
        Set<String> ring = keys(BlockShapes.offsets("ring", 2, 1, 1, 0, 1));
        assertFalse(ring.contains("0,0,0"), "a ring leaves its middle open (that's where the cage holds you)");
        assertTrue(ring.contains("2,0,0") && ring.contains("-2,0,0") && ring.contains("0,0,2") && ring.contains("0,0,-2"));

        Set<String> dome = keys(BlockShapes.offsets("dome", 3, 1, 1, 0, 1));
        assertTrue(dome.contains("0,3,0"), "a dome has a roof");
        assertFalse(dome.contains("0,0,0") || dome.contains("0,1,0"), "and a hollow inside");

        List<int[]> floor = BlockShapes.offsets("floor", 3, 1, 1, 0, 1);
        assertArrayEquals(new int[]{0, 0, 0}, floor.get(0), "floors grow from the middle out");
        assertTrue(floor.stream().allMatch(o -> o[1] == 0));
        assertTrue(BlockShapes.follows("floor") && !BlockShapes.follows("wall"));

        assertEquals(4, BlockShapes.offsets("pillar", 1, 1, 4, 0, 1).size());
        assertEquals(1, BlockShapes.offsets("spot", 9, 9, 9, 0, 1).size());
    }

    @Test
    void shapesAreCapped() {
        assertTrue(BlockShapes.offsets("dome", 99, 1, 1, 0, 1).size() <= BlockShapes.MAX_BLOCKS);
        assertTrue(BlockShapes.offsets("wall", 1, 99, 99, 0, 1).size() <= BlockShapes.MAX_WIDTH * BlockShapes.MAX_HEIGHT);
    }
}
