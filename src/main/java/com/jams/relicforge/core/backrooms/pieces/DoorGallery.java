package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Two long corridors lined with office doors on both sides, a door every other block as far as the
 * light goes, joined by one passage partway along. All of them locked; in one gallery in three, one of
 * them isn't.
 */
public final class DoorGallery implements Piece {
    @Override public String id() { return "door_gallery"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 16; }
    @Override public int minDepth() { return 9; }
    @Override public int maxWidth() { return 44; }
    @Override public int maxDepth() { return 16; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, 0), new Entrance(0, Tile.W, -1), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return switch (mood) {
            case MAZE, CRAMPED -> 1.2;
            case HALLS -> 0.9;
            default -> 0.4;
        };
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 1, c.base(0) + 1, c.rowZ(0)};
    }

    /** The two corridors' first z (each two wide), and the passage between them: its first x. */
    private static int north(Ctx c) { return c.rowZ(0); }

    private static int south(Ctx c) { return c.rowZ(-1); }

    private static int passage(Ctx c) {
        return c.ix0 + 3 + (int) Math.floor(c.roll(0, 0, 1) * (c.width - 7));
    }

    private static boolean open(Ctx c, int x, int z) {
        if (x < c.ix0 || x > c.ix1 || z < c.iz0 || z > c.iz1) return false;
        int n = north(c), s = south(c), p = passage(c);
        return z == n || z == n + 1 || z == s || z == s + 1 || ((x == p || x == p + 1) && z > n && z < s);
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int ly = y - c.base(0);
        if (c.perimeter(x, z) && (ly == 0 || ly == 5 || c.doorway(x, y, z))) return c.shell(x, y, z);
        if (open(c, x, z)) {
            if (ly == 0) return Tile.CARPET;
            if (ly == 5) {
                boolean lamp = Math.floorMod(x - c.ix0 - 1, 4) == 0 && (z == north(c) || z == south(c));
                if (!lamp) return Tile.CEILING;
                double r = c.roll(x, z, 2);
                return Tile.of(r < 0.2 ? Tile.LIGHT_DEAD : r < 0.3 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
            }
            return Tile.AIR;
        }
        // A wall block beside a corridor: every other one holds a door facing into it (not at the passage's corners).
        int facing = open(c, x, z + 1) ? Tile.S : open(c, x, z - 1) ? Tile.N : -1;
        if (facing >= 0 && ly >= 1 && ly <= 2) {
            int front = z + (facing == Tile.S ? 1 : -1);
            boolean slot = Math.floorMod(x - c.ix0 + (facing == Tile.N ? 1 : 0), 2) == 0
                    && open(c, x - 1, front) && open(c, x + 1, front) && !open(c, x - 1, z) && !open(c, x + 1, z);
            if (slot) return Tile.door(ly == 2, facing, isExit(c, x, z), c.pattern, false);
        }
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        if (ly == 0 || ly == 5) return Tile.FILLER;
        boolean faced = open(c, x, z + 1) || open(c, x, z - 1) || open(c, x + 1, z) || open(c, x - 1, z);
        if (!faced) return Tile.FILLER;
        return Tile.of(ly == 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern);
    }

    /** Whether the door at (x, z) is the one that opens: in a third of galleries, one door picked at random. */
    private static boolean isExit(Ctx c, int x, int z) {
        if (c.roll(0, 0, 3) >= 0.33) return false;
        int[] walls = {north(c) - 1, north(c) + 2, south(c) - 1, south(c) + 2};
        int pick = (int) Math.floor(c.roll(0, 0, 4) * 4);
        if (walls[pick] != z) return false;
        // Walls 0 and 2 face south, doors at even offsets from the west end; 1 and 3 face north, at odd ones.
        int k = (int) Math.floor(c.roll(0, 0, 5) * ((c.width - 4) / 2));
        return x == c.ix0 + 2 + 2 * k + pick % 2;
    }
}
