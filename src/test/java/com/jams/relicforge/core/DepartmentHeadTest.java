package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Placed;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf279: Department Heads' lairs and the Lobby's boss sheet. */
class DepartmentHeadTest {

    /** One region in each 4x4 group can hold a lair; it's open at about 60% of its epochs, and drawn when it is. */
    @Test
    void lairsAreRareAndDrawnWhereNamed() {
        BackroomsLayout layout = new BackroomsLayout(1234);
        int groups = 0, open = 0, drawn = 0, regions = 0;
        for (int gx = -6; gx < 6; gx++) {
            for (int gz = -6; gz < 6; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < BackroomsLayout.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < BackroomsLayout.LAIR_GROUP; dz++) {
                        int rx = gx * BackroomsLayout.LAIR_GROUP + dx, rz = gz * BackroomsLayout.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!layout.lair(rx, rz, ep)) continue;
                            any = true;
                            open++;
                            regions++;
                            if (hasRoom(layout.placements(rx, rz, ep))) drawn++;
                        }
                        if (any) named++;
                    }
                assertTrue(named <= 1, "at most one lair region per group");
            }
        }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "lair epochs open about 60% of the time: " + rate);
        assertTrue(drawn >= regions * 0.9, "a named lair is nearly always drawn: " + drawn + "/" + regions);
    }

    @Test
    void lairOnlyWhereNamed() {
        BackroomsLayout layout = new BackroomsLayout(99);
        for (int rx = -10; rx < 10; rx++)
            for (int rz = -10; rz < 10; rz++)
                if (!layout.lair(rx, rz, 0)) assertTrue(!hasRoom(layout.placements(rx, rz, 0)), "no lair room at " + rx + "," + rz);
    }

    private static boolean hasRoom(Placed[] ps) {
        for (Placed p : ps) if (p != null && p.piece() instanceof UnfinishedRoom) return true;
        return false;
    }

    /** Every Custodian rises with a crown, three parts and at least three moves, its signature among them. */
    @Test
    void custodianRolls() {
        BossSheet sheet = BossSheet.LOBBY;
        Set<String> crowns = new HashSet<>();
        for (long seed = 0; seed < 500; seed++) {
            List<String> parts = sheet.startParts(seed);
            assertEquals(sheet.startParts(seed), parts, "same seed, same boss");
            assertTrue(sheet.crowns().contains(parts.get(0)), "crown first");
            assertEquals(sheet.startParts(), parts.size());
            assertEquals(parts.size(), new HashSet<>(parts).size(), "no part twice");
            Set<String> moves = sheet.moves(parts);
            assertTrue(moves.contains(sheet.signature()));
            assertTrue(moves.size() >= 3, "three moves: " + parts + " " + moves);
            int heads = 0, legs = 0;
            for (String p : parts) {
                if (BossSheet.slot(p).equals("head")) heads++;
                if (BossSheet.slot(p).equals("legs")) legs++;
            }
            assertTrue(heads <= 1 && legs <= 1);
            crowns.add(parts.get(0));
            int n = sheet.titleNumber(seed);
            assertTrue(n >= 1 && n <= 99);
        }
        assertEquals(sheet.crowns().size(), crowns.size(), "every crown turns up");
    }

    /** Each stage takes a new fixture off the room, while there's one left to take. */
    @Test
    void stagesPullNewParts() {
        BossSheet sheet = BossSheet.LOBBY;
        for (long seed = 0; seed < 200; seed++) {
            List<String> has = new java.util.ArrayList<>(sheet.startParts(seed));
            for (int stage = 1; stage <= 2; stage++) {
                String p = sheet.pull(has, stage);
                if (p == null) {
                    // Only once it wears every fixture its level has.
                    for (String f : sheet.parts()) if (BossSheet.slot(f).equals("fixture")) assertTrue(has.contains(f), has + " lacks " + f);
                    break;
                }
                assertEquals("fixture", BossSheet.slot(p));
                assertTrue(!has.contains(p));
                has.add(p);
            }
        }
    }

    /** 100 Custodians: each wears every part it rolled (its crown always), and stands and fits in the Unfinished Room. */
    @Test
    void custodianBodiesWearTheirParts() throws java.io.IOException {
        BodyPool pool = FacsimileTest.pool();
        BossSheet sheet = BossSheet.LOBBY;
        int roomHeight = 2 * BackroomsLayout.STOREY - 2;
        for (long seed = 0; seed < 100; seed++) {
            List<String> want = sheet.startParts(seed);
            BossBodies.Rolled r = BossBodies.roll(pool, sheet, want, seed);
            assertNotNull(r);
            assertTrue(r.parts().contains(want.get(0)), "crown worn: " + want + " -> " + r.parts());
            assertEquals(want.size(), r.parts().size(), "every part worn: " + want + " -> " + r.parts());
            assertTrue(sheet.moves(r.parts()).size() >= 3);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, r.body());
            double h = Math.min(Mutant.MAX_HEIGHT, a.heightBlocks());
            assertTrue(h < roomHeight, "fits under the ceiling: " + h);
            // A stage's pull goes on too.
        }
    }
}
