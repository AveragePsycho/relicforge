package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.facsimile.BodyPool;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf282: the Parkade's Department Head, the Attendant: its lair on the roof, its body, and its five relic entries. */
class ParkadeBossTest {
    private static final long SEED = 4242;

    // --- the lair ---------------------------------------------------------------------------------

    /** One region in each 4x4 group holds a lair, open at about 60% of its epochs; its arena is the roof inside its outer cells. */
    @Test
    void lairArenasAreSaneOverAGrid() {
        ParkadeLevel level = new ParkadeLevel(SEED);
        int span = level.span(), open = 0, groups = 0;
        for (int gx = -4; gx < 4; gx++)
            for (int gz = -4; gz < 4; gz++) {
                groups++;
                Set<String> named = new HashSet<>();
                for (int dx = 0; dx < ParkadeLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < ParkadeLevel.LAIR_GROUP; dz++)
                        for (int ep = 0; ep < 5; ep++) {
                            int rx = gx * ParkadeLevel.LAIR_GROUP + dx, rz = gz * ParkadeLevel.LAIR_GROUP + dz;
                            int[] a = level.lairArena(rx, rz, ep);
                            assertEquals(level.lair(rx, rz, ep), a != null, "an arena exactly where there's a lair");
                            if (a == null) continue;
                            open++;
                            named.add(rx + "," + rz);
                            assertEquals(6, a.length);
                            assertEquals(ParkadeLevel.ROOF_Y, a[1], "the floor is the roof deck");
                            assertTrue(a[4] >= a[1] + 5, "room to stand and jump: " + a[4]);
                            assertTrue(a[3] - a[0] >= 40 && a[5] - a[2] >= 40, "most of a region's roof");
                            assertTrue(a[0] > rx * span && a[3] < (rx + 1) * span && a[2] > rz * span && a[5] < (rz + 1) * span,
                                    "inside its region, clear of the next one's border");
                        }
                assertTrue(named.size() <= 1, "one lair region per group: " + named);
            }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "open about 60% of epochs: " + rate);
    }

    /** A lair's roof is drawn as one: the ticket booth, cars in its bays, every lamp lit, no oil; the ramp up from below. */
    @Test
    void lairsAreFoundAndDrawn() {
        ParkadeLevel level = new ParkadeLevel(SEED);
        int lairs = 0, plain = 0;
        for (int rx = -6; rx < 6 && (lairs < 5 || plain < 3); rx++)
            for (int rz = -6; rz < 6 && (lairs < 5 || plain < 3); rz++) {
                int ep = Math.floorMod(rx * 3 + rz, 3);
                boolean lair = level.lair(rx, rz, ep);
                if (lair ? lairs >= 5 : plain >= 3) continue;
                BossFixture.Region r = new BossFixture.Region(level, rx, rz, ep);
                int y0 = ParkadeLevel.ROOF_Y;
                if (lair) {
                    lairs++;
                    int[] a = level.lairArena(rx, rz, ep);
                    assertEquals(3, r.count(a, y0 + 2, y0 + 2, Tile.STOREFRONT), "the booth's three windows");
                    assertEquals(1, r.count(a, y0 + 1, a[4], Tile.SODIUM_LAMP), "the booth's lamp, the only sodium lamp up there");
                    assertTrue(r.count(a, y0 + 1, y0 + 1, Tile.CAR) >= 15 * 8, "bays full of cars: " + r.count(a, y0 + 1, y0 + 1, Tile.CAR));
                    int[] whole = {rx * level.span(), 0, rz * level.span(), (rx + 1) * level.span() - 1, 0, (rz + 1) * level.span() - 1};
                    assertTrue(r.count(a, y0 - 4, y0, Tile.CONCRETE_SLAB) > 0, "the ramp comes up into it: " + r.count(whole, y0 - 4, y0, Tile.CONCRETE_SLAB) + " " + r.count(whole, 0, 60, Tile.CONCRETE_SLAB) + " " + java.util.Arrays.toString(a));
                    // Every lamp on the deck lit, and a clean floor.
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            int lamp = r.at(x, y0 + 4, z);
                            if (Tile.kind(lamp) == Tile.CAGED_LAMP) assertEquals(Tile.LAMP_ON, (Tile.variant(lamp) >> 2) & 3, "lit at " + x + "," + z);
                            int f = r.at(x, y0, z);
                            if (Tile.kind(f) == Tile.PARKADE_FLOOR) {
                                assertTrue(Tile.variant(f) != Tile.MARK_OIL && Tile.variant(f) != Tile.MARK_CRACK, "no oil or cracks");
                            }
                        }
                    // Open enough to fight in: most of the deck is clear to walk.
                    int clear = 0, all = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) {
                            all++;
                            if (Tile.open(r.at(x, y0 + 1, z)) && Tile.open(r.at(x, y0 + 2, z))) clear++;
                        }
                    assertTrue(clear > all * 0.6, "mostly open: " + clear + "/" + all);
                    assertTrue(level.describe(a[0], y0 + 1, a[2], (x, z) -> ep).contains("lair"));
                } else {
                    plain++;
                    int[] all = {rx * level.span(), y0, rz * level.span(), (rx + 1) * level.span() - 1, y0 + 8, (rz + 1) * level.span() - 1};
                    assertEquals(0, r.count(all, y0 + 1, y0 + 4, Tile.STOREFRONT), "no booth outside a lair");
                }
            }
        assertTrue(lairs >= 3 && plain >= 3, "found " + lairs + " lairs");
    }

    // --- the boss (the rest: BossContractTest) ----------------------------------------------------

    /** The car rides on its hand-legs, a crawler. */
    @Test
    void theCarRidesACrawler() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int cars = 0;
        for (long seed = 0; seed < 40; seed++) {
            List<String> parts = BossSheet.PARKADE.startParts(seed);
            if (!parts.get(0).equals("fixture:car_shell")) continue;
            cars++;
            assertEquals("crawler", BossBodies.roll(pool, BossSheet.PARKADE, parts, seed).body().plan());
        }
        assertTrue(cars > 0);
    }

    // --- its relics (the rest: BossContractTest) --------------------------------------------------

    /** Each one's own line is there, in words: Ram Raid's ram, Pay and Display's later, Exhaust's cloud. */
    @Test
    void itsOwnLinesAreThere() {
        AxisPool axes = DefaultAxisPool.create();
        assertTrue(explained(relic("ram_raid", "burst_damage", null, "force"), axes).contains("explain.relicforge.delivery.look.ram"));
        assertTrue(explained(relic("bolt", "pay_and_display", null, "force"), axes).contains("explain.relicforge.effect.later"));
        assertTrue(explained(relic("bolt", "burst_damage", "exhaust", "force"), axes).contains("explain.relicforge.effect.cloud.self"));
    }
}
