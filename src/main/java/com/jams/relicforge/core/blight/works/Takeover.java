package com.jams.relicforge.core.blight.works;

/**
 * How a Hive takes over a place in its territory instead of building on empty ground (the Works design section 3,
 * Jams's answer 30A; step 7). A village, a mineshaft or a lone tree is converted in two passes so you can watch it:
 * first <b>transmutation</b>, every block swapped for the Blight's equivalent of the same shape (so you still know the
 * place), then <b>reorganisation</b>, where it is rebuilt into Works: a village's houses into Foundry bays and an Index
 * annex and its roads into conduits, a mineshaft into a Siphon's tunnels, a lone tree into a Mast's footing. Pure: what
 * becomes what, and the pacing. The game classifies blocks ({@link Source}) and reads the places.
 */
public final class Takeover {
    private Takeover() {}

    public enum Kind { VILLAGE, MINESHAFT, TREE }

    /** Where a takeover is: found, being transmuted, transmuted (waiting), being reorganised, done. */
    public enum Phase { FOUND, TRANSMUTING, TRANSMUTED, REORGANISING, DONE }

    /** What a block of a taken place is, as far as transmutation cares. */
    public enum Source {
        /** Left as it is: the ground, doors, crops, chests, anything not listed. */
        OTHER,
        PLANKS, LOG, STONE, STAIRS, SLAB, WALL, FENCE, GLASS, PANE, BED, WORKSTATION, BELL, LIGHT, WOOL, CARPET, HAY,
        LEAVES, RAIL, COBWEB
    }

    /** What transmutation makes of a block: the Works' block of the same shape, or nothing. */
    public enum Into { KEEP, AIR, PLATING, PILLAR, CHITIN, STAIRS, SLAB, WALL, STRUT, MEMBRANE, GRILLE, COMB, LENS, TRUSS }

    public static Into into(Source s) {
        return switch (s) {
            case OTHER -> Into.KEEP;
            case PLANKS -> Into.PLATING;
            case LOG -> Into.PILLAR;
            case STONE -> Into.CHITIN;
            case STAIRS -> Into.STAIRS;
            case SLAB -> Into.SLAB;
            case WALL -> Into.WALL;
            case FENCE -> Into.STRUT;
            case GLASS, PANE, WOOL -> Into.MEMBRANE;
            case BED, CARPET, RAIL, COBWEB -> Into.AIR;
            case WORKSTATION, HAY -> Into.COMB;
            case BELL, LIGHT -> Into.LENS;
            case LEAVES -> Into.TRUSS;
        };
    }

    /** How often a Hive looks for places to take (ticks), and the most it holds at once. */
    public static final int LOOK_EVERY = 1200, MOST = 12;
    /** Cells a takeover looks at, and blocks it changes, per builder step (every 10 ticks while watched). */
    public static final int LOOK_CELLS = 600, CHANGES = 10;
    /** Ticks a transmuted place waits before it is reorganised (long enough to be seen as it was). */
    public static final int SETTLE = 2400;
    /** A lone tree: no other trunk within this many blocks; how far its canopy is read round its trunk. */
    public static final int LONE = 7, CANOPY = 3;

    /** The phase after this one finishes. */
    public static Phase after(Phase p) {
        return switch (p) {
            case FOUND -> Phase.TRANSMUTING;
            case TRANSMUTING -> Phase.TRANSMUTED;
            case TRANSMUTED -> Phase.REORGANISING;
            case REORGANISING, DONE -> Phase.DONE;
        };
    }

    // --- reorganisation ------------------------------------------------------------------------------------------

    /** What a reorganised cell may replace: only built blocks (walls), only air (fittings), or anything (roofs, floors). */
    public enum Over { SOLID, EMPTY, ANY }

    /** A cell of a reorganised place, in world coordinates, and what it may replace. */
    public record Cell(int x, int y, int z, Part part, Over over) {}

    /**
     * A house rebuilt as a Foundry bay, or (for the village's biggest) an Index annex: its footprint kept
     * ({@code x0..x1, z0..z1}), its walls from {@code floor} to {@code top} re-laid in plating with pillars at the corners
     * and a glyph band, its roof flattened to plating one over the wall with a rotor and a lens over its middle; a bay
     * gets a print bed of glyph in its floor and a lens hung under its roof, an annex comb shelves along its walls.
     * Windows and doorways stay open (walls replace only what is built).
     */
    public static java.util.List<Cell> house(int x0, int z0, int x1, int z1, int floor, int top, boolean annex) {
        java.util.List<Cell> out = new java.util.ArrayList<>();
        int cx = Math.floorDiv(x0 + x1, 2), cz = Math.floorDiv(z0 + z1, 2);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
                if (edgeX || edgeZ) {
                    for (int y = floor; y <= top; y++) {
                        Part p = edgeX && edgeZ ? Part.PILLAR : y == floor + 2 ? Part.GLYPH : Part.PLATE;
                        out.add(new Cell(x, y, z, p, edgeX && edgeZ ? Over.ANY : Over.SOLID));
                    }
                } else if (annex) {
                    boolean byWall = x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1;
                    if (byWall) for (int y = floor + 1; y <= Math.min(top, floor + 2); y++) out.add(new Cell(x, y, z, Part.COMB, Over.EMPTY));
                }
                out.add(new Cell(x, top + 1, z, x == cx && z == cz ? Part.ROTOR : Part.PLATE, Over.ANY));
            }
        }
        out.add(new Cell(cx, top + 2, cz, Part.LENS, Over.ANY));
        if (!annex) {
            out.add(new Cell(cx, floor, cz, Part.GLYPH, Over.ANY));
            if (top - floor >= 3) out.add(new Cell(cx, top, cz, Part.LENS_DOWN, Over.EMPTY));
        }
        return out;
    }

    /** A road's middle line (along its long side), its cells (x, z): where the conduit is laid flush with the road. */
    public static java.util.List<int[]> road(int x0, int z0, int x1, int z1) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        if (x1 - x0 >= z1 - z0) {
            int z = Math.floorDiv(z0 + z1, 2);
            for (int x = x0; x <= x1; x++) out.add(new int[]{x, z});
        } else {
            int x = Math.floorDiv(x0 + x1, 2);
            for (int z = z0; z <= z1; z++) out.add(new int[]{x, z});
        }
        return out;
    }

    /** Blocks between the ribs of a Siphon's tunnel. */
    public static final int RIB = 4;

    /**
     * A mineshaft corridor ({@code x0..z1}, {@code y0} its floor, {@code y1} its ceiling) as a Siphon's tunnel: a rib
     * of grilles round the walls and ceiling every {@link #RIB} blocks with a lens hung in its middle, a glyph seam
     * along both walls at head height running on into the stone, and a conduit flush down the middle of the floor.
     */
    public static java.util.List<Cell> tunnel(int x0, int y0, int z0, int x1, int y1, int z1) {
        java.util.List<Cell> out = new java.util.ArrayList<>();
        boolean alongX = x1 - x0 >= z1 - z0;
        int a0 = alongX ? x0 : z0, a1 = alongX ? x1 : z1, w0 = alongX ? z0 : x0, w1 = alongX ? z1 : x1;
        int mid = Math.floorDiv(w0 + w1, 2), head = Math.min(y1, y0 + 2);
        for (int a = a0; a <= a1; a++) {
            boolean rib = Math.floorMod(a - a0, RIB) == 0;
            for (int w = w0 - 1; w <= w1 + 1; w++) {
                for (int y = y0; y <= y1 + 1; y++) {
                    boolean wall = w == w0 - 1 || w == w1 + 1, ceiling = y == y1 + 1;
                    Part p = null;
                    Over o = Over.SOLID;
                    if (rib && (wall || ceiling)) p = Part.GRILLE;
                    else if (wall && y == head) p = Part.GLYPH;
                    else if (rib && y == y1 && w == mid) {
                        p = Part.LENS_DOWN;
                        o = Over.EMPTY;
                    }
                    if (p != null) out.add(new Cell(alongX ? a : w, y, alongX ? w : a, p, o));
                }
            }
            out.add(new Cell(alongX ? a : mid, y0 - 1, alongX ? mid : a, Part.PIPE, Over.ANY));
        }
        return out;
    }

    /**
     * Whether a canopy cell ({@code dx, dz} from the trunk) lies on one of the Hive's spokes (its symmetry), within
     * {@code width} blocks of the spoke's line: a taken tree keeps its crown only there.
     */
    public static boolean onSpoke(int dx, int dz, int order, double turn, double width) {
        if (dx == 0 && dz == 0) return true;
        double r = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
        for (int i = 0; i < order; i++) {
            double s = turn + 2 * Math.PI * i / order;
            double off = Math.abs(Math.IEEEremainder(a - s, 2 * Math.PI));
            if (off < Math.PI / 2 && Math.abs(Math.sin(off)) * r <= width) return true;
        }
        return false;
    }
}
