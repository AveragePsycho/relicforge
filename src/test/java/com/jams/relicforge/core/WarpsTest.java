package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.Warps;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side, generator warps: Misfiled floors warp their pieces, old slots don't, and every floor stays one place. */
class WarpsTest {
    static final int SIZE = 3 * OffPlanLevel.BOX + 4 * 15;

    @Test
    void misfiledFloorsWarpOnlyNewSlots() {
        for (long s = 1; s <= 4; s++) {
            for (int d = 1; d < OffPlanLevel.MISFILED; d++)
                assertTrue(OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, OffPlanLevelTest.P).patches.stream().allMatch(p -> p.warps().isEmpty()),
                        "B" + d + " is Annexed, unwarped");
            for (int d = OffPlanLevel.MISFILED; d < OffPlanLevel.MISFILED + 6; d++) {
                OffPlanLevel.Floor old = OffPlanLevel.roll(s, d, 1, OffPlanLevelTest.P);
                OffPlanLevel.Floor now = OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, OffPlanLevelTest.P);
                assertTrue(old.patches.stream().allMatch(p -> p.warps().isEmpty()), "a version 1 slot never warps");
                assertEquals(old.sources, now.sources, "warps leave the rest of the roll alone");
                Set<OffPlanLevel.Mutation> kept = EnumSet.copyOf(now.mutations);
                kept.removeIf(m -> m.ordinal() > OffPlanLevel.Mutation.FLICKER.ordinal());
                assertEquals(old.mutations, kept, "the old mutations roll as before; the strange ones come on top");
                for (int i = 0; i < old.patches.size(); i++) {
                    assertEquals(old.patches.get(i).rx(), now.patches.get(i).rx());
                    assertEquals(old.patches.get(i).epoch(), now.patches.get(i).epoch());
                }
                if (now.boss) assertTrue(now.patches.get(OffPlanLevel.SIDE * OffPlanLevel.SIDE / 2).warps().isEmpty(), "the arena is never warped");
            }
        }
    }

    @Test
    void everyKindRolls() {
        Set<Warps.Kind> seen = EnumSet.noneOf(Warps.Kind.class);
        for (long s = 1; s <= 30; s++)
            for (int d = OffPlanLevel.MISFILED; d < 32; d += 2)
                for (OffPlanLevel.Patch p : OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, OffPlanLevelTest.P).patches) {
                    long space = p.warps().stream().filter(w -> w.kind().space).count();
                    long tile = p.warps().stream().filter(w -> !w.kind().space && !w.kind().overlay()).count();
                    assertTrue(p.warps().stream().filter(w -> w.kind().odd()).count() <= 1, "one odd overlay at most");
                    assertTrue(space <= 1 && tile <= 1, "one of each family at most");
                    p.warps().forEach(w -> seen.add(w.kind()));
                }
        assertEquals(EnumSet.allOf(Warps.Kind.class), seen);
    }

    /**
     * From the arrival, the ground storey reaches the far lift and every piece; and no door, stair or furniture is left
     * cut in half (a lower door half with no upper half over it).
     */
    @Test
    void warpedFloorsStayOnePlace() {
        for (long s = 1; s <= 3; s++) {
            for (int d : new int[] {10, 11, 12, 13, 14, 17, 21, 22, 26, 31, 34}) {
                OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(d, s, OffPlanLevel.VERSION);
                OffPlanLevel level = new OffPlanLevel(OffPlanLevelTest.P, slot -> slot == 0 ? info : null);
                OffPlanLevel.Floor f = level.floor(0);
                int n = f.size, b = f.base;
                int[][][] t = new int[n][4][n];
                level.fill(b, b, n, n, Epochs.NONE, (x, y, z, c) -> { if (y < 4) t[x - b][y][z - b] = c; });
                boolean[][] seen = new boolean[n][n];
                ArrayDeque<int[]> q = new ArrayDeque<>();
                q.add(new int[] {f.arrival[0] - b, f.arrival[2] - b});
                seen[f.arrival[0] - b][f.arrival[2] - b] = true;
                while (!q.isEmpty()) {
                    int[] c = q.poll();
                    int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] st : steps) {
                        int x = c[0] + st[0], z = c[1] + st[1];
                        if (f.wraps()) {
                            // Off one edge, in at the other (an Escher floor's far side a piece over).
                            if (z < 0) { z += n; x += f.shear; } else if (z >= n) { z -= n; x -= f.shear; }
                            x = Math.floorMod(x, n);
                        }
                        if (x < 0 || z < 0 || x >= n || z >= n || seen[x][z]) continue;
                        if (!Tile.open(t[x][1][z]) || !Tile.open(t[x][2][z]) || Tile.open(t[x][0][z])) continue;
                        seen[x][z] = true;
                        q.add(new int[] {x, z});
                    }
                }
                assertTrue(seen[f.exit[0] - b][f.exit[2] - b + 1], "B" + d + " seed " + s + ": the far lift is reachable " + f.describe());
                for (OffPlanLevel.Patch p : f.patches) {
                    if (!p.warps().isEmpty())
                        for (int x = p.wx(); x < p.wx() + p.size(); x++)
                            for (int z = p.wz(); z < p.wz() + p.size(); z++)
                                assertFalse(Tile.open(t[x][0][z]), "no hole in a warped piece's ground floor " + p.warps());
                    int reached = 0, open = 0;
                    for (int x = p.wx() + 1; x < p.wx() + p.size() - 1; x++)
                        for (int z = p.wz() + 1; z < p.wz() + p.size() - 1; z++) {
                            if (Tile.open(t[x][1][z]) && Tile.open(t[x][2][z]) && !Tile.open(t[x][0][z])) {
                                open++;
                                if (seen[x][z]) reached++;
                            }
                        }
                    assertTrue(open == 0 || reached * 2 >= open, "B" + d + " seed " + s + " piece " + p.index() + " " + p.warps()
                            + ": most of its ground storey is reachable (" + reached + "/" + open + ")");
                }
                for (int x = 0; x < n; x++)
                    for (int z = 0; z < n; z++)
                        for (int y = 0; y < 3; y++)
                            if (Tile.kind(t[x][y][z]) == Tile.DOOR_LOWER)
                                assertEquals(Tile.DOOR_UPPER, Tile.kind(t[x][y + 1][z]), "no half doors at " + x + "," + y + "," + z);
            }
        }
    }

    @Test
    void plainTilesAreSafeToResample() {
        assertTrue(Warps.plain(Tile.of(Tile.CARPET, 0)));
        assertTrue(Warps.plain(Tile.of(Tile.LIGHT, Tile.DOWN)));
        assertFalse(Warps.plain(Tile.of(Tile.LIGHT, Tile.N)), "a wall light faces a way");
        assertFalse(Warps.plain(Tile.door(false, Tile.N, false, 0, false)));
        assertFalse(Warps.plain(Tile.of(Tile.CAR, 0)));
    }

    /** A wrapping floor's copies match it, and stepping past an edge moves you to the same spot on the floor. */
    @Test
    void wrapsAreSeamless() {
        int found = 0;
        for (long s = 1; s <= 40 && found < 3; s++) {
            for (int d = 10; d < 30 && found < 3; d++) {
                OffPlanLevel.Floor rolled = OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, OffPlanLevelTest.P);
                if (!rolled.wraps()) continue;
                found++;
                OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(d, s, OffPlanLevel.VERSION);
                OffPlanLevel level = new OffPlanLevel(OffPlanLevelTest.P, slot -> slot == 0 ? info : null);
                OffPlanLevel.Floor f = level.floor(0);
                int n = f.size, b = f.base;
                for (int k = 0; k < 400; k++) {
                    int x = b + (k * 37) % n, z = b + (k * 53) % n;
                    // The copy north of the floor and the spot a fold sends you to show the same blocks.
                    for (int y = 0; y < 6; y++) {
                        int here = level.tile(x, y, z, Epochs.NONE);
                        assertEquals(here, level.tile(x + f.shear, y, z + n, Epochs.NONE), "copy south of " + x + "," + y + "," + z);
                        assertEquals(here, level.tile(x - f.shear, y, z - n, Epochs.NONE), "copy north of " + x + "," + y + "," + z);
                        assertEquals(level.tile(x, y, z, Epochs.NONE), level.tile(x + n, y, z, Epochs.NONE));
                    }
                }
                var fold = level.foldAt(b + 10.5, 1, b - 3.5, Epochs.NONE);
                assertNotNull(fold, "past the north edge");
                assertEquals(n, fold.dz());
                assertEquals(f.shear, fold.dx());
                assertNull(level.foldAt(b + 10.5, 1, b + 5.5, Epochs.NONE));
            }
        }
        assertTrue(found > 0, "some floor wraps");
    }

    /** GW9-GW13: only version 3 Redacted floors carry them, never the arena, one model a floor, and the rest rolls as it did. */
    @Test
    void oddOverlaysOnlyOnNewRedactedSlots() {
        int odd = 0;
        for (long s = 1; s <= 12; s++) {
            for (int d : new int[] {22, 27, 31, 32, 33, 35, 38}) {
                OffPlanLevel.Floor old = OffPlanLevel.roll(s, d, 2, OffPlanLevelTest.P);
                OffPlanLevel.Floor now = OffPlanLevel.roll(s, d, OffPlanLevel.VERSION, OffPlanLevelTest.P);
                assertTrue(old.patches.stream().flatMap(p -> p.warps().stream()).noneMatch(w -> w.kind().odd()), "a version 2 slot has none");
                assertEquals(old.mutations, now.mutations);
                long models = 0;
                for (int i = 0; i < now.patches.size(); i++) {
                    OffPlanLevel.Patch a = old.patches.get(i), b = now.patches.get(i);
                    assertEquals(a.epoch(), b.epoch());
                    assertEquals(a.warps(), b.warps().stream().filter(w -> !w.kind().odd()).toList(), "the other warps roll as before");
                    long here = b.warps().stream().filter(w -> w.kind().odd()).count();
                    if (here > 0) assertEquals(OffPlanLevel.Stratum.REDACTED, now.stratum);
                    odd += here;
                    models += b.warps().stream().filter(w -> w.kind() == Warps.Kind.RECURSION).count();
                }
                assertTrue(models <= 1, "one model a floor");
                if (now.boss) assertTrue(now.patches.get(OffPlanLevel.SIDE * OffPlanLevel.SIDE / 2).warps().isEmpty());
            }
        }
        assertTrue(odd > 20, "Redacted pieces carry them: " + odd);
    }

    /** Each odd overlay draws as it says, and never opens the ground storey's floor. */
    @Test
    void oddOverlaysDraw() {
        Set<Warps.Kind> drawn = EnumSet.noneOf(Warps.Kind.class);
        for (long s = 1; s <= 40 && drawn.size() < Warps.ODD.size(); s++) {
            for (int d : new int[] {31, 32, 33, 34, 36, 37}) {
                OffPlanLevel.SlotInfo info = new OffPlanLevel.SlotInfo(d, s, OffPlanLevel.VERSION);
                OffPlanLevel level = new OffPlanLevel(OffPlanLevelTest.P, slot -> slot == 0 ? info : null);
                OffPlanLevel.Floor f = level.floor(0);
                for (OffPlanLevel.Patch p : f.patches) {
                    Warps.Kind k = p.warps().stream().map(Warps.Warp::kind).filter(Warps.Kind::odd).findFirst().orElse(null);
                    if (k == null || !drawn.add(k)) continue;
                    int n = p.size(), x0 = f.base + p.wx(), z0 = f.base + p.wz();
                    int[][][] t = new int[n][OffPlanLevel.HEIGHT][n];
                    level.fill(x0, z0, n, n, Epochs.NONE, (x, y, z, c) -> t[x - x0][y][z - z0] = c);
                    for (int x = 1; x < n - 1; x++)
                        for (int z = 1; z < n - 1; z++) assertFalse(Tile.open(t[x][0][z]), k + ": the ground storey's floor is never a hole");
                    int c = n / 2;
                    switch (k) {
                        case OUTSIDE -> {
                            assertEquals(Tile.GRASS, t[c + 1][0][c], "grass underfoot");
                            assertEquals(Tile.LOG, t[c][1][c], "an oak in the middle");
                        }
                        case RECURSION -> {
                            int walls = 0;
                            int[] mb = OffPlanLevel.modelBox(p);
                            for (int x = 0; x < mb[2]; x++)
                                for (int z = 0; z < mb[2]; z++) if (!Tile.open(t[mb[0] + x][2][mb[1] + z])) walls++;
                            assertTrue(walls > 0 && walls < mb[2] * mb[2], "the model shows walls and rooms: " + walls);
                        }
                        case GRAFT -> {
                            int main = 0;
                            for (int x = 1; x < n - 1; x++)
                                for (int z = 1; z < n - 1; z++)
                                    for (int y = 0; y < OffPlanLevel.HEIGHT; y++) if (t[x][y][z] == Tile.MAIN || t[x][y][z] == Tile.MAIN_BAND) {
                                        main++;
                                        assertTrue(y >= 3, "the Main stays over head height");
                                    }
                            assertTrue(main > n * 10, "the Main runs through the piece");
                        }
                        case TIDE -> {
                            int wet = 0;
                            for (int x = 1; x < n - 1; x++) for (int z = 1; z < n - 1; z++) if (Tile.kind(t[x][1][z]) == Tile.WATER) wet++;
                            assertTrue(wet > n, "water over the floor");
                        }
                        case ERODED -> {
                            int shafts = 0;
                            for (int x = 1; x < n - 1; x++) for (int z = 1; z < n - 1; z++) if (t[x][0][z] == Tile.REDACTED) shafts++;
                            assertTrue(shafts > 0, "shafts onto the nothing");
                        }
                        default -> {}
                    }
                }
            }
        }
        assertEquals(EnumSet.copyOf(Warps.ODD), drawn);
    }
}
