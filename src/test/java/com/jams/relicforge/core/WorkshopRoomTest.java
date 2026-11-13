package com.jams.relicforge.core;

import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.WorkshopRoom;
import com.jams.relicforge.core.workshop.WorkshopRoom.P;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Workshop rooms (Jams 2026-11-07, K1-K4 A): the room a station stands in, its floor's grade, bolted and room parts. */
class WorkshopRoomTest {
    /** A toy world: every block listed is solid with that floor answer; everything else is air. */
    static final class Box implements WorkshopRoom.World {
        final Map<P, Integer> solid = new HashMap<>();

        void put(int x, int y, int z, int floor) {
            solid.put(new P(x, y, z), floor);
        }

        @Override
        public boolean air(int x, int y, int z) {
            return !solid.containsKey(new P(x, y, z));
        }

        @Override
        public int floor(int x, int y, int z) {
            Integer g = solid.get(new P(x, y, z));
            return g == null ? -1 : g;
        }
    }

    /** A closed room x,z in [0,n), air y 1..h, floor at y 0 of {@code floor}, walls and roof of grade 0. */
    static Box room(int n, int h, int floor) {
        Box b = new Box();
        for (int x = -1; x <= n; x++) {
            for (int z = -1; z <= n; z++) {
                b.put(x, 0, z, floor);
                b.put(x, h + 1, z, 0);
                for (int y = 1; y <= h; y++) if (x < 0 || z < 0 || x >= n || z >= n) b.put(x, y, z, 0);
            }
        }
        return b;
    }

    @Test
    void aClosedRoomsFloorIsTheFooting() {
        Box b = room(6, 3, 3);
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(2, 1, 2)), Set.of());
        assertTrue(r.closed());
        assertEquals(36, r.floor().size());
        assertEquals(3, r.grade());
    }

    @Test
    void aQuarterOfTrimDoesntBreakTheGradeButMoreDoes() {
        Box b = room(4, 2, 5);
        // 4 of 16 floor blocks are wood: three in four still resonant.
        for (int x = 0; x < 4; x++) b.put(x, 0, 0, 0);
        assertEquals(5, WorkshopRoom.read(b, List.of(new P(1, 1, 1)), Set.of()).grade());
        b.put(0, 0, 1, 0);
        assertEquals(0, WorkshopRoom.read(b, List.of(new P(1, 1, 1)), Set.of()).grade(), "a stone-only floor would grade; this one is mixed");
    }

    @Test
    void furnitureAndRugsAreSeenThrough() {
        Box b = room(4, 3, 1);
        // A bench (looked through) standing on the floor, and a rug on it.
        b.put(1, 1, 1, -1);
        b.put(2, 1, 2, -1);
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(0, 1, 0)), Set.of());
        assertTrue(r.closed());
        assertEquals(16, r.floor().size());
        assertTrue(r.floor().containsKey(new P(1, 0, 1)), "the floor under the bench is found");
        assertEquals(1, r.grade());
    }

    @Test
    void anOpenRoomIsntClosed() {
        Box b = room(4, 2, 1);
        // A wall missing three wide (more than a doorway): the flood runs out into the world.
        for (int z = 0; z <= 2; z++) for (int y = 1; y <= 2; y++) b.solid.remove(new P(-1, y, z));
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(1, 1, 1)), Set.of());
        assertFalse(r.closed());
    }

    @Test
    void theOpenAirGradesTheFloorUnderAndRoundTheBody() {
        Box b = new Box();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) b.put(x, 0, z, 3);
        assertEquals(3, WorkshopRoom.openGrade(b, List.of(new P(0, 1, 0))));
        // Three of the nine round the core are dirt: still three in four? 6 of 9 isn't.
        b.put(-1, 0, -1, 0);
        b.put(0, 0, -1, 0);
        b.put(1, 0, -1, 0);
        assertEquals(0, WorkshopRoom.openGrade(b, List.of(new P(0, 1, 0))));
    }

    @Test
    void blockedCellsStayOutOfTheRoom() {
        Box b = room(4, 2, 1);
        Set<P> hollow = Set.of(new P(3, 1, 3), new P(3, 2, 3));
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(0, 1, 0)), hollow);
        assertFalse(r.air().contains(new P(3, 1, 3)));
        assertTrue(r.surfaces().contains(new P(3, 1, 3)), "the kiln's hollow is a surface of the room, not part of it");
    }

    @Test
    void boltedPartsCountBeforeRoomParts() {
        StationBody.Spec anvil = StationBody.of("forge_anvil");
        assertFalse(anvil.part("horn").room());
        assertTrue(anvil.part("hammer_rack").room());
        assertTrue(StationBody.of("inlay_bench").part("bookshelf").room());
        assertTrue(StationBody.of("relic_forge").part("forge_shelf").room());
        assertFalse(StationBody.of("relic_forge").part("bellows").room());
        // Crude: two slots. The bolted horn takes one before the nearer room parts.
        Rig rig = StationBody.assemble(anvil, 1, 1, List.of("horn"), List.of("hammer_rack", "brazier"));
        assertEquals(1, rig.count("horn"));
        assertEquals(1, rig.count("hammer_rack"));
        assertEquals(0, rig.count("brazier"));
    }

    /** Workshop review (2026-11-13): an open doorway or a window doesn't make a room open air; a missing wall does. */
    @Test
    void doorwaysAndWindowsDontOpenARoom() {
        Box b = room(6, 3, 3);
        // A doorway two tall in the x = -1 wall, and a window in the z = 6 wall.
        b.solid.remove(new P(-1, 1, 2));
        b.solid.remove(new P(-1, 2, 2));
        b.solid.remove(new P(3, 2, 6));
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(2, 1, 2)), Set.of());
        assertTrue(r.closed(), "a doorway and a window");
        assertEquals(3, r.grade());
        assertTrue(r.air().contains(new P(-1, 1, 2)), "the doorway's own air is the room's");
        assertFalse(r.air().contains(new P(-2, 1, 2)), "nothing past it");
        // Double doors are still a doorway.
        b.solid.remove(new P(-1, 1, 3));
        b.solid.remove(new P(-1, 2, 3));
        assertTrue(WorkshopRoom.read(b, List.of(new P(2, 1, 2)), Set.of()).closed(), "double doors");
        // A wall missing three wide is not.
        b.solid.remove(new P(-1, 1, 4));
        b.solid.remove(new P(-1, 2, 4));
        assertFalse(WorkshopRoom.read(b, List.of(new P(2, 1, 2)), Set.of()).closed(), "a gap three wide");
    }

    @Test
    void aStationInANookKeepsTheHallItOpensOnto() {
        // A hall with a doorway out, and a nook one wide off its far wall where the station stands.
        Box b = room(6, 3, 1);
        b.solid.remove(new P(-1, 1, 2));
        b.solid.remove(new P(-1, 2, 2));
        b.solid.remove(new P(6, 1, 3));
        b.solid.remove(new P(6, 2, 3));
        b.put(7, 1, 3, 0);
        b.put(7, 2, 3, 0);
        b.put(6, 0, 3, 1);
        b.put(6, 3, 3, 0);
        for (int y = 1; y <= 2; y++) {
            b.put(6, y, 2, 0);
            b.put(6, y, 4, 0);
        }
        WorkshopRoom.Room r = WorkshopRoom.read(b, List.of(new P(6, 1, 3)), Set.of());
        assertTrue(r.closed());
        assertTrue(r.air().contains(new P(2, 1, 2)), "the hall is the nook's room");
        assertFalse(r.air().contains(new P(-2, 1, 2)));
    }
}
