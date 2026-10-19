package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.Hearing;
import com.jams.relicforge.core.cast.ProjectileSpec;
import org.junit.jupiter.api.Test;

import static com.jams.relicforge.core.BossFixture.at;
import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.*;

/**
 * rf291: the Library's Department Head, the Archivist: its lair (the reading hall under a dome), its sheet and body, how
 * it hears, and its five relic entries.
 */
class LibraryBossTest {

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its reading hall is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirHall() {
        LibraryLevel level = new LibraryLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < LibraryLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < LibraryLevel.LAIR_GROUP; dz++) {
                        int rx = gx * LibraryLevel.LAIR_GROUP + dx, rz = gz * LibraryLevel.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!level.lair(rx, rz, ep)) {
                                assertNull(level.lairArena(rx, rz, ep), "an arena where there's no lair");
                                continue;
                            }
                            any = true;
                            open++;
                            if (level.lairArena(rx, rz, ep) != null) drawn++;
                        }
                        if (any) named++;
                    }
                assertTrue(named <= 1, "at most one lair region per group");
            }
        }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.4 && rate < 0.8, "lair epochs open about 60% of the time: " + rate);
        assertEquals(open, drawn, "a lair's hall is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the reading hall, floor to dome, inside its region; its floor is
     * whole; its middle is open from head height to the top of the dome; the dome is drawn (coffers or pendants up in
     * the level's last block), and there are bookcases at floor level for Avalanche.
     */
    @Test
    void arenasAreTheHallUnderItsDome() {
        LibraryLevel level = new LibraryLevel(77);
        int checked = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * LibraryLevel.MIN_CELL - 2 && w <= 3 * LibraryLevel.MAX_CELL + 2 && d >= 3 * LibraryLevel.MIN_CELL - 2
                            && d <= 3 * LibraryLevel.MAX_CELL + 2, "a hall three cells a side: " + w + " x " + d);
                    assertEquals(level.base(0), a[1], "the hall floor");
                    assertEquals(LibraryLevel.HEIGHT - 1, a[4], "the top of the dome");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the hall floor at " + x + "," + z);
                        }
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 5; y < a[4]; y++) {
                        assertEquals(Tile.AIR, Tile.kind(level.tile(cx, y, cz, e)), "open under the dome at y " + y);
                    }
                    int top = Tile.kind(level.tile(cx, a[4], cz, e));
                    assertTrue(top == Tile.LIBRARY_WALL || top == Tile.PENDANT, "the dome's crown: " + top);
                    int shelves = 0;
                    for (int x = a[0]; x <= a[3]; x++)
                        for (int z = a[2]; z <= a[5]; z++) if (Tile.kind(level.tile(x, a[1] + 1, z, e)) == Tile.BOOKSHELF) shelves++;
                    assertTrue(shelves >= 20, "bookcases to pull down: " + shelves);
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
    }

    /** The dome is the lair's alone: everywhere else the level's last two blocks are filler. */
    @Test
    void ordinaryHallsHaveNoDome() {
        LibraryLevel level = new LibraryLevel(91);
        Epochs e = at(0);
        for (int rx = -4; rx < 4; rx++)
            for (int rz = -4; rz < 4; rz++) {
                if (level.lair(rx, rz, 0)) continue;
                for (int x = rx * level.span(); x < (rx + 1) * level.span(); x += 3)
                    for (int z = rz * level.span(); z < (rz + 1) * level.span(); z += 3) {
                        assertEquals(Tile.FILLER, level.tile(x, LibraryLevel.HEIGHT - 1, z, e));
                    }
            }
    }

    // --- hearing ------------------------------------------------------------------------------------------------

    /** Sprinting gets you heard in a second or two; sneaking, or standing still, you go quiet; it keeps its quarry longer. */
    @Test
    void itHearsTheLoudAndLosesTheQuiet() {
        double m = 0;
        int ticks = 0;
        while (!Hearing.hears(m, 10, false) && ticks < 200) {
            m = Hearing.step(m, Hearing.moving(true, true, false));
            ticks++;
        }
        assertTrue(ticks > 10 && ticks < 50, "sprinting is heard from 10 blocks in a second or two: " + ticks);
        // Walking or sneaking never builds up.
        double w = 0;
        for (int i = 0; i < 400; i++) w = Hearing.step(w, Hearing.moving(false, true, false));
        assertEquals(0, w);
        assertEquals(0, Hearing.moving(true, true, true));
        // One cast is heard close by but not across the hall.
        double c = Hearing.step(0, Hearing.CAST);
        assertTrue(Hearing.hears(c, 6, false));
        assertFalse(Hearing.hears(c, 20, false));
        // Its quarry, gone quiet, is let go within a few seconds; heard again only above the full line.
        double q = Hearing.MAX;
        int lost = 0;
        while (Hearing.hears(q, 8, true) && lost < 400) {
            q = Hearing.step(q, 0);
            lost++;
        }
        assertTrue(lost > 40 && lost < 120, "lost after a few quiet seconds: " + lost);
        assertTrue(Hearing.threshold(8) * Hearing.KEEP < Hearing.threshold(8));
        // Right next to it, it finds you anyway.
        assertTrue(Hearing.hears(0, 2, false));
        assertTrue(Hearing.loudness(50, 5) > Hearing.loudness(50, 20));
        assertEquals(10, Hearing.bars(Hearing.MAX, 10));
        assertEquals(0, Hearing.bars(0, 10));
        // rf291: striking it gives you away across its hall, and it keeps you a second or more after.
        for (double d = 3; d <= LibraryRoomNumbers.LISTEN; d += 1) {
            double g = Hearing.givenAway(d);
            assertTrue(Hearing.hears(g, d, false), "heard after striking it from " + d);
            int kept = 0;
            while (Hearing.hears(g, d, true) && kept < 400) {
                g = Hearing.step(g, 0);
                kept++;
            }
            assertTrue(kept >= 20, "kept a second from " + d + ": " + kept);
        }
    }

    /** rf291: LibraryRoom's listening reach (it's package-private there). */
    private static final class LibraryRoomNumbers {
        static final double LISTEN = 40;
    }

    // --- the five entries (the rest: BossContractTest) ---------------------------------------------------------

    /** Card Fan throws a fan of cards; Shush silences, Overdue marks and leaves open, Marginalia leaves afterimages; the motifs read. */
    @Test
    void theirNewPhrasesComeUp() {
        AxisPool axes = DefaultAxisPool.create();
        ProjectileSpec spec = ProjectileSpec.of(relic("card_fan", "burst_damage", null, "force"), axes);
        assertEquals(ProjectileSpec.Look.CARD, spec.look());
        assertTrue(spec.count() > 1 && spec.pierce() >= 1, "a fan that cuts through");
        assertTrue(explained(relic("bolt", "shush", null, "force"), axes).contains("explain.relicforge.effect.silence"));
        String late = explained(relic("bolt", "overdue", null, "force"), axes);
        assertTrue(late.contains("explain.relicforge.effect.vulnerable") && late.contains("explain.relicforge.effect.mark"), late);
        assertTrue(explained(relic("bolt", "burst_damage", "marginalia", "force"), axes).contains("explain.relicforge.do.afterimage"));
        explained(relic("bolt", "burst_damage", "quiet_study", "force"), axes);
        TestLang.assertHas("explain.relicforge.do.quiet", "message.relicforge.library.noise", "message.relicforge.library.overdue",
                "message.relicforge.library.fine", "message.relicforge.library.paid");
    }
}
