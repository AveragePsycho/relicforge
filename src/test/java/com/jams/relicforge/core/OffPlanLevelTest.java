package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Secrets step 5: the Off-Plan floors roll from the secret and depth, and every piece meets the seam halls. */
class OffPlanLevelTest {
    static final long WORLD = 1234L;
    static final Map<String, LevelPlan> PLANS = new HashMap<>();

    static {
        PLANS.put("lobby", new BackroomsLayout(WORLD));
        PLANS.put("parkade", new ParkadeLevel(WORLD));
        PLANS.put("boiler_rooms", new BoilerLevel(WORLD));
        PLANS.put("pool_rooms", new PoolLevel(WORLD));
        PLANS.put("mall", new MallLevel(WORLD));
        PLANS.put("hotel", new HotelLevel(WORLD));
        PLANS.put("school", new SchoolLevel(WORLD));
        PLANS.put("library", new LibraryLevel(WORLD));
    }

    static final Function<String, LevelPlan> P = PLANS::get;

    @Test
    void floorsRollFromSecretAndDepth() {
        OffPlanLevel.Floor a = OffPlanLevel.roll(7L, 3, P), b = OffPlanLevel.roll(7L, 3, P);
        assertEquals(a.describe(), b.describe());
        boolean differs = false;
        for (long s = 1; s < 12 && !differs; s++) differs = !OffPlanLevel.roll(s, 3, P).describe().equals(a.describe());
        assertTrue(differs, "another world's B3 is another floor");
        assertTrue(OffPlanLevel.roll(7L, 1, P).mutations.isEmpty(), "B1 is plain");
        assertEquals(3, OffPlanLevel.roll(7L, 4, P).sources.size(), "three levels from B4");
        assertTrue(OffPlanLevel.roll(7L, 12, P).mutations.size() >= 3, "mutations stack with depth");
    }

    @Test
    void bossFloorsHoldALairArena() {
        for (long s = 1; s <= 4; s++) {
            for (int d = 5; d <= 20; d += 5) {
                OffPlanLevel.Floor f = OffPlanLevel.roll(s, d, P);
                assertTrue(f.boss);
                assertNotNull(f.arena, "B" + d + " found a lair for " + f.bossSource);
                assertNotEquals("lobby", f.bossSource);
                OffPlanLevel.Patch mid = f.patches.get(OffPlanLevel.SIDE * OffPlanLevel.SIDE / 2);
                assertEquals(f.bossSource, mid.source());
                assertTrue(f.arena[0] >= mid.wx() && f.arena[3] < mid.wx() + mid.size(), "arena inside its window");
            }
        }
    }

    @Test
    void everyPieceMeetsTheSeams() {
        for (long s = 1; s <= 3; s++) {
            for (int d = 1; d <= 10; d++) {
                OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(d, s);
                OffPlanLevel level = new OffPlanLevel(P, slot -> slot == 0 ? info : null);
                OffPlanLevel.Floor f = level.floor(0);
                for (OffPlanLevel.Patch p : f.patches) {
                    int[][] sides = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                    for (int[] side : sides) {
                        boolean open = false;
                        for (int k = 0; k < p.size() && !open; k++) {
                            int x = side[0] < 0 ? p.wx() : side[0] > 0 ? p.wx() + p.size() - 1 : p.wx() + k;
                            int z = side[1] < 0 ? p.wz() : side[1] > 0 ? p.wz() + p.size() - 1 : p.wz() + k;
                            open = walk(level, x, z) && walk(level, x + side[0], z + side[1]);
                        }
                        assertTrue(open, "B" + d + " seed " + s + ": " + p.source() + " piece " + p.index() + " opens to the seam on side "
                                + side[0] + "," + side[1]);
                    }
                }
                // The lifts sit in the outer wall; you step out onto the floor.
                assertEquals(Tile.AIR, Tile.kind(level.tile(f.arrival[0], 1, f.arrival[2], Epochs.NONE)) == Tile.WATER ? Tile.AIR
                        : Tile.kind(level.tile(f.arrival[0], 1, f.arrival[2], Epochs.NONE)));
                assertFalse(Tile.open(level.tile(f.entry[0], 1, f.entry[2], Epochs.NONE)));
                assertFalse(Tile.open(level.tile(f.exit[0], 1, f.exit[2], Epochs.NONE)));
                assertTrue(Tile.open(level.tile(f.exit[0], 1, f.exit[2] + 1, Epochs.NONE)));
            }
        }
    }

    /** Feet and head clear at y 1 and 2 (the ground storey). */
    static boolean walk(OffPlanLevel level, int x, int z) {
        return Tile.open(level.tile(x, 1, z, Epochs.NONE)) && Tile.open(level.tile(x, 2, z, Epochs.NONE));
    }

    @Test
    void emptySlotsAreSolid() {
        OffPlanLevel level = new OffPlanLevel(P, slot -> null);
        assertEquals(Tile.FILLER, level.tile(5, 1, 5, Epochs.NONE));
        assertEquals(1, OffPlanLevel.slotOf(OffPlanLevel.SLOT + 3, 3));
        assertEquals(OffPlanLevel.ROW, OffPlanLevel.slotOf(3, OffPlanLevel.SLOT + 3));
    }

    /** Strange side step 5: Redacted floors black out bands of some pieces (never the lifts' arrival), and only those. */
    @Test
    void redactedFloorsHaveBlackBars() {
        int bars = 0;
        for (long s = 1; s <= 4; s++) {
            for (int d : new int[] {31, 32, 33, 34, 36}) {
                OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(d, s, OffPlanLevel.VERSION);
                OffPlanLevel level = new OffPlanLevel(P, slot -> slot == 0 ? info : null);
                OffPlanLevel.Floor f = level.floor(0);
                assertEquals(OffPlanLevel.Stratum.REDACTED, f.stratum);
                for (OffPlanLevel.Patch p : f.patches) {
                    int[] bar = f.bar(p);
                    if (bar == null) continue;
                    bars++;
                    assertTrue(bar[1] >= 2 && bar[2] <= p.size() - 2 && bar[2] - bar[1] >= 4, "a band inside the piece");
                    int x = bar[0] == 0 ? p.size() / 2 : (bar[1] + bar[2]) / 2, z = bar[0] == 0 ? (bar[1] + bar[2]) / 2 : p.size() / 2;
                    int lx = f.base + p.wx() + x, lz = f.base + p.wz() + z;
                    assertEquals(Tile.REDACTED, level.tile(lx, 1, lz, Epochs.NONE), "drawn black");
                    OffPlanLevel.UNBARRED.set(true);
                    try {
                        assertNotEquals(Tile.REDACTED, level.tile(lx, 1, lz, Epochs.NONE), "and as it was without it");
                    } finally {
                        OffPlanLevel.UNBARRED.set(false);
                    }
                }
                assertNotEquals(Tile.REDACTED, level.tile(f.arrival[0], 1, f.arrival[2], Epochs.NONE));
            }
        }
        assertTrue(bars > 5, "bars: " + bars);
        for (long s = 1; s <= 3; s++) {
            OffPlanLevel.Floor shallow = OffPlanLevel.roll(s, 22, OffPlanLevel.VERSION, P);
            for (OffPlanLevel.Patch p : shallow.patches) assertNull(shallow.bar(p), "Unfinished floors have none");
        }
    }

    /** Strange side OP2e: Clockwork floors from B10, never wrapping; a shifted piece is drawn from another region. */
    @Test
    void clockworkPiecesShift() {
        int clockwork = 0;
        OffPlanLevel.Floor found = null;
        long foundSeed = 0;
        int foundDepth = 0;
        for (long s = 1; s <= 12; s++) {
            for (int d = 1; d <= 26; d++) {
                OffPlanLevel.Floor f = OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, P);
                if (!f.mutations.contains(OffPlanLevel.Mutation.CLOCKWORK)) continue;
                clockwork++;
                assertTrue(d >= OffPlanLevel.MISFILED, "Misfiled and deeper only");
                assertFalse(f.wraps(), "never on a wrapping floor");
                if (found == null && !f.boss) {
                    found = f;
                    foundSeed = s;
                    foundDepth = d;
                }
            }
            assertFalse(OffPlanLevel.roll(s, 12, 1, P).mutations.contains(OffPlanLevel.Mutation.CLOCKWORK), "old slots never");
        }
        assertTrue(clockwork > 5, "clockwork floors: " + clockwork);
        OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(foundDepth, foundSeed, OffPlanLevel.VERSION);
        OffPlanLevel level = new OffPlanLevel(P, slot -> slot == 0 ? info : null);
        OffPlanLevel.Floor f = level.floor(0);
        OffPlanLevel.Patch p = f.patches.get(0);
        int[] before = column(level, f, p);
        var was = OffPlanLevel.SHIFTS;
        try {
            OffPlanLevel.SHIFTS = (slot, index) -> index == p.index() ? 1 : 0;
            int[] after = column(level, f, p);
            assertFalse(java.util.Arrays.equals(before, after), "the shifted piece is drawn otherwise");
        } finally {
            OffPlanLevel.SHIFTS = was;
        }
    }

    /** Every tile of a piece's window at y 1 and 2, in order. */
    static int[] column(OffPlanLevel level, OffPlanLevel.Floor f, OffPlanLevel.Patch p) {
        int[] out = new int[p.size() * p.size() * 2];
        int i = 0;
        for (int x = 0; x < p.size(); x++) for (int z = 0; z < p.size(); z++) for (int y = 1; y <= 2; y++)
            out[i++] = level.tile(f.base + p.wx() + x, y, f.base + p.wz() + z, Epochs.NONE);
        return out;
    }
}
