package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.rank.EmpyreanArray.House;

import java.util.ArrayList;
import java.util.List;

/**
 * Fallen Ladders (Transcendent lore, "teaches the way"): rare worldgen ruins of the one Array that was ever built. Each is
 * the stump of an old Ladder over a burnt-out crucible, and far out from it, one in each quarter at the distance a Witness
 * must stand, a broken old Witness Spire with a mural of its house's trophy. Finding one and following its sight-lines
 * teaches the layout by eye. Laid out on a fixed grid from the world seed, each piece inside one chunk (its middle), so a
 * chunk can build its own piece without touching its neighbours. Pure; the game side is transcend.FallenLadderFeature.
 */
public final class FallenLadders {
    private FallenLadders() {}

    /** The grid's cell (blocks), how far a ruin sits from its cell's edge, and the chance a cell has one. */
    public static final int CELL = 4096, MARGIN = 1200;
    public static final double CHANCE = 0.35;
    /** How far out its old Witnesses stand: from the least an Array allows, a little further. */
    public static final int MIN_OUT = Transcendence.SPIRE_DISTANCE + 20, MAX_OUT = Transcendence.SPIRE_DISTANCE + 220;

    public enum Kind { LADDER, WITNESS }

    /** One piece, built in the chunk whose middle is (x, z): its kind, its house (a Witness's), and its quarter. */
    public record Piece(Kind kind, int x, int z, House house, int quarter) {}

    /** A ruin: its Ladder's chunk middle, and its four old Witnesses'. */
    public record Site(Piece ladder, List<Piece> witnesses) {
        public List<Piece> all() {
            List<Piece> out = new ArrayList<>(witnesses);
            out.add(0, ladder);
            return out;
        }
    }

    private static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }

    private static double unit(long h) {
        return (mix(h) >>> 11) * 0x1.0p-53;
    }

    /** A block x or z snapped to the middle of its chunk. */
    static int middle(int v) {
        return (v >> 4 << 4) + 8;
    }

    /** The ruin in grid cell (cx, cz), or null; only those whose every piece lies within {@code reach} of 0,0. */
    public static Site site(long worldSeed, int cx, int cz, int reach) {
        long h = worldSeed * 0x9E3779B97F4A7C15L + cx * 0x632BE59BD9B4E019L + cz * 0x85157AF5L;
        if (unit(h) >= CHANCE) return null;
        int span = CELL - 2 * MARGIN;
        int x = cx * CELL + MARGIN + (int) (unit(h + 1) * span), z = cz * CELL + MARGIN + (int) (unit(h + 2) * span);
        Piece ladder = new Piece(Kind.LADDER, middle(x), middle(z), null, -1);
        List<House> houses = new ArrayList<>(List.of(House.values()));
        // Which house stands in which quarter varies, as it may for players.
        for (int i = houses.size() - 1; i > 0; i--) java.util.Collections.swap(houses, i, (int) (unit(h + 10 + i) * (i + 1)));
        List<Piece> ws = new ArrayList<>();
        int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int q = 0; q < 4; q++) {
            int out = MIN_OUT + (int) (unit(h + 20 + q) * (MAX_OUT - MIN_OUT));
            int side = (int) ((unit(h + 30 + q) - 0.5) * 300);
            int wx = x + dirs[q][0] * out + dirs[q][1] * side, wz = z + dirs[q][1] * out + dirs[q][0] * side;
            ws.add(new Piece(Kind.WITNESS, middle(wx), middle(wz), houses.get(q), q));
        }
        Site s = new Site(ladder, ws);
        for (Piece p : s.all()) if (Math.hypot(p.x, p.z) > reach) return null;
        return s;
    }

    /** The piece to build in the chunk at (chunkX, chunkZ), or null. */
    public static Piece pieceIn(long worldSeed, int chunkX, int chunkZ, int reach) {
        int mx = chunkX * 16 + 8, mz = chunkZ * 16 + 8;
        // Pieces lie at most MAX_OUT + 300 from their ruin, which lies in its cell: look at the cells near enough.
        int r = MAX_OUT + 400;
        for (int cx = Math.floorDiv(mx - r, CELL); cx <= Math.floorDiv(mx + r, CELL); cx++) {
            for (int cz = Math.floorDiv(mz - r, CELL); cz <= Math.floorDiv(mz + r, CELL); cz++) {
                Site s = site(worldSeed, cx, cz, reach);
                if (s == null) continue;
                for (Piece p : s.all()) if (p.x == mx && p.z == mz) return p;
            }
        }
        return null;
    }

    /**
     * Every piece whose chunk middle lies within {@code radius} blocks (across) of (x, z): what a player standing there
     * could have in sight, for building pieces into chunks made before the ruins were (transcend.FallenLadderRetrofit).
     */
    public static List<Piece> near(long worldSeed, int x, int z, int radius, int reach) {
        List<Piece> out = new ArrayList<>();
        int r = MAX_OUT + 400 + radius;
        for (int cx = Math.floorDiv(x - r, CELL); cx <= Math.floorDiv(x + r, CELL); cx++) {
            for (int cz = Math.floorDiv(z - r, CELL); cz <= Math.floorDiv(z + r, CELL); cz++) {
                Site s = site(worldSeed, cx, cz, reach);
                if (s == null) continue;
                for (Piece p : s.all()) if (Math.hypot(p.x - x, p.z - z) <= radius) out.add(p);
            }
        }
        return out;
    }

    /** The mural of a house's trophy, 3 by 3, top row first: letters name the block (see the feature). */
    public static String[] mural(House h) {
        return switch (h) {
            case STACKS -> new String[] {"YYY", "YKY", "YKY"};   // a badge, a figure in an office
            case DEEP -> new String[] {"TBT", "B.B", "TTT"};     // a jaw in dark water
            case HIVE -> new String[] {"PCP", "CRC", "PCP"};     // a Kernel in a Hive
            case ANNEX -> new String[] {"G.G", "GGG", "KKK"};    // a throne over a pit
        };
    }
}
