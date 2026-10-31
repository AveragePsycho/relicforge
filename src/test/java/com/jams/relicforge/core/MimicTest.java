package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Mimic;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.pieces.MimicRoom;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Copies of players' haunts in the Lobby (rf151): placed where asked, wrong, and never a trap. */
class MimicTest {
    static final int W = Tile.of(Tile.WALL, 0), C = Tile.CARPET, A = Tile.AIR, CEIL = Tile.CEILING;

    /** A box of tiles from a function of (x, y, z). */
    interface Shape { int at(int x, int y, int z); }

    static Mimic make(long id, int sx, int sy, int sz, Shape s) {
        int[] t = new int[sx * sy * sz];
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) t[x + sx * (z + sz * y)] = s.at(x, y, z);
        return new Mimic(id, "00000000-0000-0000-0000-000000000001", sx, sy, sz, t);
    }

    /** A shut bedroom: four walls, no door, a bed (desk) and a table, a light in the ceiling. */
    static Mimic bedroom() {
        return make(1, 9, 5, 7, (x, y, z) -> {
            boolean edge = x == 0 || z == 0 || x == 8 || z == 6;
            if (y == 0) return C;
            if (y == 4) return x == 4 && z == 3 ? Tile.of(Tile.LIGHT, Tile.DOWN) : CEIL;
            if (edge) return Tile.of(y == 1 ? Tile.BASEBOARD : Tile.WALL, 0);
            if (y == 1 && x == 2 && z == 2) return Tile.of(Tile.DESK, Tile.E);
            if (y == 1 && x == 6 && z == 4) return Tile.of(Tile.CHAIR, Tile.N);
            return A;
        });
    }

    /** A mine: a tunnel stepping up from its mouth, then a shaft three deep you could drop into but not climb out of. */
    static Mimic mine() {
        return make(2, 14, 9, 5, (x, y, z) -> {
            if (z == 0 || z == 4) return W;
            if (y == 8) return CEIL;
            int floor = x <= 1 ? 0 : x == 2 ? 1 : x == 3 ? 2 : (x == 6 || x == 7) ? 0 : 3;
            return y < floor ? W : y == floor ? C : A;
        });
    }

    /** Outdoors: uneven ground up to the edge of the box, open on top. */
    static Mimic yard() {
        return make(3, 20, 8, 18, (x, y, z) -> {
            int ground = (int) (2 + 2 * Math.sin(x * 0.7) * Math.cos(z * 0.5));
            return y < ground ? W : y == ground ? C : A;
        });
    }

    @Test
    void wrongIsRecognisable() {
        Mimic b = bedroom();
        Mimic m = b.mirrored();
        assertEquals(Tile.of(Tile.DESK, Tile.W), m.tile(6, 1, 2), "a desk facing east faces west in the mirror, at the mirrored spot");
        assertEquals(b.sy + 1, b.taller().sy);
        assertEquals(b.sx + 1, b.longer(true).sx);
        assertEquals(Tile.of(Tile.DESK, Tile.W), b.turned().tile(2, 1, 2));
        Mimic d = b.extraDoor(new SeededRandom(5));
        int doors = 0;
        for (int y = 0; y < d.sy; y++) for (int z = 0; z < d.sz; z++) for (int x = 0; x < d.sx; x++) if (Tile.kind(d.tile(x, y, z)) == Tile.DOOR_LOWER) doors++;
        assertEquals(1, doors);
        for (long s = 0; s < 40; s++) {
            Mimic w = b.wrong(s);
            int changed = w.sx != b.sx || w.sy != b.sy || w.sz != b.sz ? 1 : 0;
            if (changed == 0) for (int y = 0; y < b.sy; y++) for (int z = 0; z < b.sz; z++) for (int x = 0; x < b.sx; x++) if (w.tile(x, y, z) != b.tile(x, y, z)) changed++;
            assertTrue(changed > 0, "seed " + s + " left it exactly as it was");
        }
    }

    @Test
    void shutRoomsGetADoorAndPitsGetFilled() {
        Mimic b = bedroom().opened();
        boolean way = false;
        for (int z = 0; z < b.sz; z++) for (int x = 0; x < b.sx; x++) if (x == 0 || z == 0 || x == b.sx - 1 || z == b.sz - 1)
            way |= Tile.open(b.tile(x, 1, z)) && Tile.open(b.tile(x, 2, z));
        assertTrue(way, "no doorway cut into the shut room");
        Mimic m = mine().opened().sealed();
        // The shaft is filled until you can climb out of it a block at a time.
        assertTrue(!Tile.open(m.tile(6, 1, 2)) && !Tile.open(m.tile(6, 2, 2)), "shaft still four deep");
    }

    /** Placed into a region at an epoch: the region holds the copy, and stays joined with no traps. */
    @Test
    void placedJoinedAndNoTraps() {
        Mimic[] all = {bedroom(), mine(), yard()};
        for (long seed = 1; seed <= 2; seed++) {
            for (Mimic mm : all) {
                BackroomsLayout l = new BackroomsLayout(seed);
                l.mimics((rx, rz, ep) -> rx == 0 && rz == 0 && ep == 1 ? mm : null);
                Epochs e = (rx, rz) -> rx == 0 && rz == 0 ? 1 : 0;
                LevelWalk.World w = new LevelWalk.World(l, -1, 3, e);
                LevelWalk.checkConnected(w, "seed " + seed + " mimic " + mm.id);
                BackroomsLayout.Placed p = null;
                for (BackroomsLayout.Placed q : l.placements(0, 0, 1)) if (q != null && q.piece() instanceof MimicRoom) p = q;
                assertNotNull(p, "seed " + seed + " mimic " + mm.id + ": not placed");
                // Its desk (or its ground) is there, in the piece's box.
                Mimic in = ((MimicRoom) p.piece()).mimic();
                int found = 0;
                for (int y = 0; y < BackroomsLayout.HEIGHT; y++) for (int z = p.ctx().bz0; z <= p.ctx().bz1; z++) for (int x = p.ctx().bx0; x <= p.ctx().bx1; x++) {
                    int k = Tile.kind(w.at(x, y, z));
                    if (k == Tile.DESK || k == Tile.CHAIR) found++;
                }
                if (mm.id == 1) assertTrue(found >= 1, "seed " + seed + ": the bedroom's furniture is missing");
                assertTrue(in.sx >= mm.sx && in.sz >= mm.sz);
                // And it was elsewhere before: the region at epoch 0 has no copy.
                for (BackroomsLayout.Placed q : l.placements(0, 0, 0)) assertTrue(q == null || !(q.piece() instanceof MimicRoom));
            }
        }
    }

    /** Secrets step 2: a copy dealt to someone watching lands on their storey; a dealt lair is a lair, on it too. */
    @Test
    void dealtCopiesAndLairsStandOnTheWatchersStorey() {
        Mimic mm = bedroom();
        for (long seed = 1; seed <= 3; seed++) {
            for (int storey = 0; storey < BackroomsLayout.FLOORS; storey++) {
                final int f = storey;
                BackroomsLayout l = new BackroomsLayout(seed);
                l.mimics(new com.jams.relicforge.core.backrooms.Mimics() {
                    public Mimic at(int rx, int rz, int ep) { return rx == 0 && rz == 0 && ep == 1 ? mm : null; }
                    public int floor(int rx, int rz, int ep) { return (rx == 0 || rx == 1) && rz == 0 && ep == 1 ? f : -1; }
                    public boolean lair(int rx, int rz, int ep) { return rx == 1 && rz == 0 && ep == 1; }
                });
                BackroomsLayout.Placed copy = null, lair = null;
                for (BackroomsLayout.Placed q : l.placements(0, 0, 1)) if (q != null && q.piece() instanceof MimicRoom) copy = q;
                assertNotNull(copy, "seed " + seed + " storey " + f + ": copy not placed");
                assertTrue(copy.covers(Math.min(f, BackroomsLayout.FLOORS - copy.piece().span())), "seed " + seed + " storey " + f + ": copy elsewhere");
                assertTrue(l.lair(1, 0, 1), "a dealt lair is a lair");
                for (BackroomsLayout.Placed q : l.placements(1, 0, 1))
                    if (q != null && q.piece() instanceof com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom) lair = q;
                assertNotNull(lair, "seed " + seed + " storey " + f + ": lair not placed");
                assertNotNull(l.lairArena(1, 0, 1), "seed " + seed + ": a dealt lair has its arena");
            }
        }
    }
}
