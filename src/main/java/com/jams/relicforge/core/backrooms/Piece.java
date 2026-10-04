package com.jams.relicforge.core.backrooms;

import java.util.List;

/**
 * A set piece: something strange the floor plan makes room for. The layout reserves a rectangle of
 * cells on one or more floors and asks the piece what's in every block of it. Pieces are pure
 * functions of their {@link Ctx}, so any chunk can draw its share of one alone.
 *
 * <p>To add one, implement this and list it in {@link Pieces}.
 */
public interface Piece {
    String id();

    /** How many floors it spans, from the one it's placed on up. */
    int span();

    /** Interior size bounds in blocks (x = width, z = depth). The layout grows the rectangle cell by cell until both minimums fit. */
    int minWidth();

    int minDepth();

    int maxWidth();

    int maxDepth();

    /** Doorways into it, which the maze on each floor connects to. */
    List<Entrance> entrances();

    /** Relative odds of rolling it in a region of this mood (0 = never). */
    double weight(BackroomsLayout.Mood mood);

    /** The tile at a block inside the piece's box (perimeter included) and span. */
    int tile(Ctx c, int x, int y, int z);

    /** A spot to stand inside it (feet: x, y, z), for the debug command that takes you to one. */
    default int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 1, c.iz0};
    }

    /** Seamless jumps: walk into a trigger box and you're moved, with nothing in view changing. */
    default void folds(Ctx c, List<Fold> out) {}

    /**
     * A doorway two wide and three high in the piece's outer wall, on a floor of its span
     * ({@code floor} is an offset from the bottom). {@code side}: a {@link Tile} direction N, E, S or W.
     * {@code row}: which cell along that side, from the west or north end; negative counts from the
     * other end (-1 = last).
     */
    record Entrance(int floor, int side, int row) {}

    /**
     * A trigger box (feet position, min inclusive, max exclusive) and how far whoever stands in it is
     * moved. The piece guarantees both ends look alike, and that the landing spot isn't itself a trigger.
     */
    record Fold(double x0, double y0, double z0, double x1, double y1, double z1, int dx, int dy, int dz) {
        public boolean contains(double x, double y, double z) {
            return x >= x0 && x < x1 && y >= y0 && y < y1 && z >= z0 && z < z1;
        }
    }

    /** Where a piece was put and what it needs to draw itself. */
    final class Ctx {
        public final long seed;
        public final BackroomsLayout.Mood mood;
        /** Wallpaper pattern. */
        public final int pattern;
        public final int floor, span;
        /** The box, perimeter walls included (inclusive). */
        public final int bx0, bz0, bx1, bz1;
        /** The interior (inclusive). */
        public final int ix0, iz0, ix1, iz1;
        /** Interior size. */
        public final int width, depth;
        /** For each cell row (z) and column (x) of the rectangle, the first open block in it. */
        final int[] rowZ, colX;
        final List<Entrance> entrances;

        Ctx(long seed, BackroomsLayout.Mood mood, int pattern, int floor, int span, int bx0, int bz0, int bx1, int bz1,
            int[] colX, int[] rowZ, List<Entrance> entrances) {
            this.seed = seed;
            this.mood = mood;
            this.pattern = pattern;
            this.floor = floor;
            this.span = span;
            this.bx0 = bx0;
            this.bz0 = bz0;
            this.bx1 = bx1;
            this.bz1 = bz1;
            this.ix0 = bx0 + 1;
            this.iz0 = bz0 + 1;
            this.ix1 = bx1 - 1;
            this.iz1 = bz1 - 1;
            this.width = ix1 - ix0 + 1;
            this.depth = iz1 - iz0 + 1;
            this.colX = colX;
            this.rowZ = rowZ;
            this.entrances = entrances;
        }

        /** The y of the carpet on a floor of the span (0 = the bottom one). */
        public int base(int floorOffset) {
            return BackroomsLayout.base(floor + floorOffset);
        }

        /** The top of the span: the last ceiling block. */
        public int top() {
            return base(span - 1) + BackroomsLayout.STOREY - 1;
        }

        public boolean perimeter(int x, int z) {
            return x == bx0 || x == bx1 || z == bz0 || z == bz1;
        }

        public int wall(int y) {
            return Tile.of(Tile.WALL, pattern);
        }

        /** Whether (x, y, z) is the open part of a doorway in the perimeter. */
        public boolean doorway(int x, int y, int z) {
            for (Entrance e : entrances) {
                int b = base(e.floor());
                if (y < b + 1 || y > b + 3) continue;
                if (e.side() == Tile.W || e.side() == Tile.E) {
                    int edge = e.side() == Tile.W ? bx0 : bx1;
                    int r = e.row() < 0 ? rowZ.length + e.row() : e.row();
                    if (x == edge && (z == rowZ[r] || z == rowZ[r] + 1)) return true;
                } else {
                    int edge = e.side() == Tile.N ? bz0 : bz1;
                    int r = e.row() < 0 ? colX.length + e.row() : e.row();
                    if (z == edge && (x == colX[r] || x == colX[r] + 1)) return true;
                }
            }
            return false;
        }

        /** The first open z of an entrance row (or x of a column), for pieces that line things up with their doors. */
        public int rowZ(int row) {
            return rowZ[row < 0 ? rowZ.length + row : row];
        }

        public int colX(int col) {
            return colX[col < 0 ? colX.length + col : col];
        }

        /**
         * The default: the outer wall as the maze outside sees it (carpet, baseboard, wallpaper and
         * ceiling on every floor, gaps for doorways), solid filler inside.
         */
        public int shell(int x, int y, int z) {
            if (!perimeter(x, z)) return Tile.FILLER;
            int ly = Math.floorMod(y, BackroomsLayout.STOREY);
            if (ly == 0) return Tile.CARPET;
            if (ly == BackroomsLayout.STOREY - 1) return Tile.CEILING;
            if (doorway(x, y, z)) return Tile.AIR;
            return Tile.of(ly == 1 ? Tile.BASEBOARD : Tile.WALL, pattern);
        }

        /** The direction a perimeter block faces into the piece (for wall lamps), or -1 at a corner. */
        public int inward(int x, int z) {
            boolean w = x == bx0, e = x == bx1, n = z == bz0, s = z == bz1;
            if ((w || e) && (n || s)) return -1;
            return w ? Tile.E : e ? Tile.W : n ? Tile.S : s ? Tile.N : -1;
        }

        /** A stable 0..1 roll for a spot inside the piece. */
        public double roll(int a, int b, int c) {
            long h = com.jams.relicforge.core.random.Seeds.combine(seed,
                    com.jams.relicforge.core.random.Seeds.combine(com.jams.relicforge.core.random.Seeds.combine(a, b), c));
            return (h >>> 11) * 0x1.0p-53;
        }
    }
}
