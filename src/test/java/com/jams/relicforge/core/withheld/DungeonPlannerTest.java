package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Kind;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlanner;
import com.jams.relicforge.core.withheld.dungeon.Facing;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Vault dungeons step 3: the wing grower. */
class DungeonPlannerTest {
    private static final DungeonKit KIT = DungeonKit.standIn();

    @Test
    void turningABoxKeepsItsCellsInside() {
        assertArrayEquals(new int[] {4, 0}, DungeonPlan.turned(0, 0, 3, 5, 1), "the north-west corner goes north-east");
        assertArrayEquals(new int[] {2, 4}, DungeonPlan.turned(0, 0, 3, 5, 2));
        assertArrayEquals(new int[] {0, 0}, DungeonPlan.turned(0, 0, 3, 5, 4), "four turns go all the way round");
        assertEquals(Facing.EAST, Facing.NORTH.turn(1));
        assertEquals(Facing.NORTH, Facing.WEST.turn(1));
        assertEquals(Facing.UP, Facing.UP.turn(3));
        // A north socket turned a quarter faces east and sits on the east face.
        DungeonPlan.Placed p = new DungeonPlan.Placed(0, KIT.of(Kind.ENTRY).get(0), 1, 0, 0, 0);
        int north = 0;
        assertEquals(Facing.EAST, p.facing(north));
        assertEquals(p.sx() - 1, p.cell(north)[0]);
    }

    @Test
    void wingsAreWholeSolvableAndTheRightSize() {
        int made = 0;
        for (long seed = 1; seed <= 60; seed++) {
            DungeonPlan p = DungeonPlanner.grow(KIT, seed, DungeonPlanner.Shape.WING);
            if (p == null) continue;
            made++;
            String what = "seed " + seed;
            assertFalse(p.overlapping(), what + " overlaps");
            assertTrue(p.joinsMeet(), what + " has a join that doesn't meet");
            assertTrue(p.solvable(), what + " can't be walked whole");
            assertTrue(p.roomCount() >= 15 && p.roomCount() <= 30, what + " has " + p.roomCount() + " rooms");
            assertTrue(p.main().size() >= 8 && p.main().size() <= 14, what + " main path " + p.main().size());
            assertEquals(Kind.ENTRY, p.room(p.main().get(0)).kind());
            assertEquals(Kind.ARENA, p.room(p.main().get(p.main().size() - 1)).kind());
            assertEquals(1, p.of(Kind.CABINET).size(), what);
            assertEquals(1, p.of(Kind.CONSERVATOR).size(), what);
            assertEquals(1, p.of(Kind.FONT).size(), what);
            assertTrue(p.links().stream().anyMatch(DungeonPlan.Link::secret), what + ": the Conservator hides behind a secret join");
            assertEquals(p.of(Kind.LOCK).size(), p.keys().size(), what + ": a key for every lock");
            for (DungeonPlan.Link l : p.links()) if (l.lock() != null) assertTrue(p.keys().containsKey(l.lock()), what);
            int[] b = p.bounds();
            assertTrue(b[3] - b[0] < 340 && b[5] - b[2] < 340, what);
        }
        assertTrue(made >= 55, "the stand-in kit grows almost every seed: " + made);
    }

    @Test
    void aLockedDoorIsShutWithoutItsKey() {
        DungeonPlan p = null;
        for (long seed = 1; p == null || p.keys().isEmpty(); seed++) p = DungeonPlanner.grow(KIT, seed, DungeonPlanner.Shape.WING);
        // Without keys: the arena isn't reached.
        DungeonPlan keyless = new DungeonPlan(p.seed(), p.rooms(), p.links(), p.main(), java.util.Map.of(), p.sealed());
        Set<Integer> reach = keyless.reach();
        assertFalse(reach.contains(p.main().get(p.main().size() - 1)), "the arena lies past a lock");
        assertTrue(reach.contains(p.keys().get("key_0")), "the first key lies before the first lock");
    }

    @Test
    void theSameSeedGrowsTheSameWingAndWeeksDiffer() {
        DungeonPlan a = DungeonPlanner.grow(KIT, 42, DungeonPlanner.Shape.WING), b = DungeonPlanner.grow(KIT, 42, DungeonPlanner.Shape.WING);
        assertNotNull(a);
        assertEquals(a.rooms(), b.rooms());
        assertEquals(a.links(), b.links());
        Set<Long> seeds = new HashSet<>();
        for (int week = 0; week < 20; week++) seeds.add(DungeonPlanner.seed(7, 1, week));
        assertEquals(20, seeds.size());
        assertNotEquals(DungeonPlanner.seed(7, 1, 3), DungeonPlanner.seed(7, 2, 3));
    }

    @Test
    void socketsMustSitOnTheirFace() {
        assertThrows(IllegalArgumentException.class, () -> new DungeonKit.Room("bad", Kind.REST, 5, 5, 5,
                List.of(new DungeonKit.Socket(2, 1, 2, Facing.NORTH, "door_1x2", DungeonKit.Tag.MAIN)), false));
        assertThrows(IllegalArgumentException.class, () -> new DungeonKit.Socket(0, 0, 0, Facing.NORTH, "door_2x2", DungeonKit.Tag.MAIN));
        assertArrayEquals(new int[] {5, 4}, DungeonKit.size("hall_5x4"));
        assertNull(DungeonKit.size("hall"));
    }

    @Test
    void anEmptyKitGrowsNothing() {
        assertNull(DungeonPlanner.grow(new DungeonKit(), 1, DungeonPlanner.Shape.WING));
    }
}
