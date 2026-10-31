package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.ActingHead;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Secrets step 5: every Acting Head rolled passes its guard rails, and covers for real. */
class ActingHeadTest {
    @Test
    void everyRollPassesTheRails() {
        Set<ActingHead.Quirk> seen = EnumSet.noneOf(ActingHead.Quirk.class);
        for (String primary : ActingHead.LEVELS) {
            for (long seed = 0; seed < 300; seed++) {
                List<String> also = List.of(ActingHead.LEVELS.get((int) (seed % 8)), ActingHead.LEVELS.get((int) ((seed / 8) % 8)));
                ActingHead.Roll r = ActingHead.roll(seed, primary, also);
                assertEquals(List.of(), ActingHead.rails(r), primary + " seed " + seed);
                Set<String> moves = ActingHead.moves(r, r.parts());
                assertTrue(moves.size() <= ActingHead.BUDGET);
                assertTrue(moves.contains(BossSheet.of(primary).signature()), "it keeps its own signature");
                assertFalse(r.covers().isEmpty());
                assertFalse(r.covers().contains(primary));
                for (String m : moves) assertNotNull(ActingHead.ownerOfMove(r, m));
                assertTrue(ActingHead.title(r).startsWith("the Acting Head of "));
                seen.add(r.quirk());
                if (r.quirk() == ActingHead.Quirk.STOLEN_STAGE) {
                    assertNotNull(r.stolen());
                    String p = ActingHead.pull(r, r.parts(), 1);
                    assertNotNull(p);
                    assertEquals(r.stolen(), ActingHead.ownerOfPart(r, p), "its stage pulls from the stolen level");
                }
            }
        }
        assertEquals(EnumSet.allOf(ActingHead.Quirk.class), seen);
    }

    @Test
    void coversTheFloorsOtherLevels() {
        ActingHead.Roll r = ActingHead.roll(5L, "pool_rooms", List.of("pool_rooms", "parkade"));
        assertEquals(List.of("parkade"), r.covers());
        assertEquals("the Acting Head of Pools and Parking", ActingHead.title(r));
        assertTrue(ActingHead.roll(5L, "pool_rooms", List.of("pool_rooms", "lobby")).covers().contains("lobby"));
    }

    @Test
    void roomBoundMovesNeverTravel() {
        for (String m : ActingHead.ROOM_BOUND) {
            for (String l : ActingHead.LEVELS) assertFalse(ActingHead.travels(l, m));
        }
        for (String l : ActingHead.LEVELS) assertFalse(ActingHead.grafts(l).isEmpty(), l + " has a fitting whose move travels");
    }
}
