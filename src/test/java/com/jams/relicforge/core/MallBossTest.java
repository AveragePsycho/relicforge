package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.Puppets;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf289: the Mall's Department Head, the Floorwalker: its lair in an atrium, its knot and puppets, and its five relic entries. */
class MallBossTest {
    private static final long SEED = 4242;

    // --- the lair ---------------------------------------------------------------------------------

    /** One region in each 4x4 group holds a lair, open at about 60% of its epochs; its arena is a three-storey atrium. */
    @Test
    void lairArenasAreSaneOverAGrid() {
        MallLevel level = new MallLevel(SEED);
        int span = level.span(), open = 0, groups = 0;
        for (int gx = -4; gx < 4; gx++)
            for (int gz = -4; gz < 4; gz++) {
                groups++;
                Set<String> named = new HashSet<>();
                for (int dx = 0; dx < MallLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < MallLevel.LAIR_GROUP; dz++)
                        for (int ep = 0; ep < 5; ep++) {
                            int rx = gx * MallLevel.LAIR_GROUP + dx, rz = gz * MallLevel.LAIR_GROUP + dz;
                            int[] a = level.lairArena(rx, rz, ep);
                            assertEquals(level.lair(rx, rz, ep), a != null, "an arena exactly where there's a lair");
                            if (a == null) continue;
                            open++;
                            named.add(rx + "," + rz);
                            assertEquals(6, a.length);
                            assertEquals(level.base(0), a[1], "the floor is the ground storey's");
                            assertEquals(a[1] + MallLevel.FLOORS * MallLevel.STOREY - 1, a[4], "up to the skylight, three storeys");
                            int w = a[3] - a[0], d = a[5] - a[2];
                            assertTrue(Math.min(w, d) >= 2 * MallLevel.MIN_CELL, "two cells across at least: " + w + "x" + d);
                            assertTrue(Math.min(w, d) - 2 - 2 * MallLevel.GALLERY >= 6, "an open middle for the knot: " + w + "x" + d);
                            assertTrue(a[0] >= rx * span && a[3] < (rx + 1) * span && a[2] >= rz * span && a[5] < (rz + 1) * span,
                                    "inside its region");
                        }
                assertTrue(named.size() <= 1, "one lair region per group: " + named);
            }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "open about 60% of epochs: " + rate);
    }

    /**
     * A lair's atrium is drawn for it: mannequins along its walls and round the middle on the ground floor, the middle open
     * from the first gallery up to the skylight (the knot's track), and the place says it's a lair.
     */
    @Test
    void lairsAreFoundAndDrawn() {
        MallLevel level = new MallLevel(SEED);
        int lairs = 0, plain = 0;
        for (int rx = -8; rx < 8 && (lairs < 6 || plain < 3); rx++)
            for (int rz = -8; rz < 8 && (lairs < 6 || plain < 3); rz++) {
                int ep = Math.floorMod(rx * 3 + rz, 3);
                boolean lair = level.lair(rx, rz, ep);
                if (lair ? lairs >= 6 : plain >= 3) continue;
                BossFixture.Region r = new BossFixture.Region(level, rx, rz, ep);
                if (lair) {
                    lairs++;
                    int[] a = level.lairArena(rx, rz, ep);
                    int y = a[1] + 1;
                    int feet = 0, tops = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            int t = r.at(x, y, z);
                            if (Tile.kind(t) != Tile.MALL_FIXTURE || Tile.piecePart(t) != Tile.FIX_MANNEQUIN) continue;
                            feet++;
                            int top = r.at(x, y + 1, z);
                            if (Tile.kind(top) == Tile.MALL_FIXTURE && Tile.piecePart(top) == Tile.FIX_MANNEQUIN_TOP) tops++;
                        }
                    assertTrue(feet >= Puppets.MOST, "enough mannequins to string up: " + feet);
                    assertEquals(feet, tops, "every mannequin whole");
                    // The knot's track: the middle open from the first gallery's level up to the skylight.
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int yy = a[1] + MallLevel.STOREY + 1; yy < a[4]; yy++) {
                        assertTrue(Tile.open(r.at(cx, yy, cz)), "open over the atrium at " + yy + " " + java.util.Arrays.toString(a));
                    }
                    // Open enough to fight in on the ground floor.
                    int clear = 0, all = 0;
                    for (int x = a[0] + 1; x < a[3]; x++)
                        for (int z = a[2] + 1; z < a[5]; z++) {
                            all++;
                            if (Tile.open(r.at(x, y, z)) && Tile.open(r.at(x, y + 1, z))) clear++;
                        }
                    assertTrue(clear > all * 0.5, "mostly open: " + clear + "/" + all);
                    assertTrue(level.describe(a[0] + 1, y, a[2] + 1, (x, z) -> ep).contains("lair"));
                } else {
                    plain++;
                    assertFalse(level.describe(rx * level.span() + 1, 1, rz * level.span() + 1, (x, z) -> ep).contains("lair"));
                }
            }
        assertTrue(lairs >= 3 && plain >= 3, "found " + lairs + " lairs");
    }

    // --- the boss (the rest: BossContractTest) ----------------------------------------------------

    /** Whatever track it rides, the Floorwalker is a mannequin: its skin and its blank head. */
    @Test
    void floorwalkersAreMannequins() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 40; seed++) {
            BodyGenome g = BossBodies.roll(pool, BossSheet.MALL, BossSheet.MALL.startParts(seed), seed).body();
            assertEquals("mannequin", g.skin());
            assertEquals("mannequin_head", g.head());
        }
    }

    // --- the puppets ------------------------------------------------------------------------------

    /** Four to six to start, one more a stage, eight at most; each a share of its health; half damage behind three. */
    @Test
    void puppetNumbers() {
        Set<Integer> starts = new HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            int c = Puppets.count(seed, 0);
            starts.add(c);
            assertTrue(c >= Puppets.FEWEST && c <= Puppets.MOST_AT_START, "start " + c);
            assertEquals(Math.min(Puppets.MOST, c + 1), Puppets.count(seed, 1));
            assertEquals(Math.min(Puppets.MOST, c + 2), Puppets.count(seed, 2));
            assertTrue(Puppets.count(seed, 5) <= Puppets.MOST);
        }
        assertEquals(Set.of(4, 5, 6), starts);
        assertEquals(10f, Puppets.knotHurt(20, 3));
        assertEquals(20f, Puppets.knotHurt(20, 2));
        assertTrue(Puppets.low(2) && !Puppets.low(3));
        assertTrue(Puppets.health(420) >= Puppets.MIN_HEALTH && Puppets.health(420) < 420 * 0.1);
        assertTrue(Puppets.regrowTicks(2) < Puppets.regrowTicks(0));
    }

    /** A puppet is one of the Mall's mannequins on legs: person-sized, its blank head, mannequin skin, dressed or bare. */
    @Test
    void puppetBodies() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<Integer> dressed = new HashSet<>();
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome g = BossBodies.puppet(pool, seed);
            assertEquals("mannequin", g.skin());
            assertEquals("mannequin_head", g.head());
            dressed.add(g.fixtures().size());
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            assertTrue(a.heightBlocks() > 1.7 && a.heightBlocks() < 2.6, "person-sized: " + a.heightBlocks());
        }
        assertTrue(dressed.contains(0) && dressed.contains(1), "some bare, some dressed: " + dressed);
    }

    // --- its relics (the rest: BossContractTest) --------------------------------------------------

    /** Window Display's mannequin is explained, and the Floorwalker's PA has its words. */
    @Test
    void itsOwnWordsAreThere() {
        assertTrue(explained(relic("window_display", "burst_damage", null, "force"), DefaultAxisPool.create())
                .contains("explain.relicforge.delivery.look.mannequin"));
        TestLang.assertHas("message.relicforge.backrooms.boss.floorwalker.closing", "message.relicforge.backrooms.boss.floorwalker.clearance",
                "message.relicforge.backrooms.boss.floorwalker.marked");
    }
}
