package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The gate round a Hold's seal (rf227): so the way down (or back up) reads from across a room. A star of lit glyphs set
 * into the floor round the pit, four pillars at its corners and a crown of plating over it, a lens at its middle
 * shining down into the pit. Cells are relative to the seal, which sits in the floor (y 0); the pillars stand from the
 * room's floor (y 1) up.
 */
public final class SealFrame {
    private SealFrame() {}

    /** One block of the gate; {@code floor} cells replace the floor, the rest only ever go into open air. */
    public record Cell(int dx, int dy, int dz, Part part, boolean floor) {}

    /** Pillar height, and the crown's level over the seal. */
    public static final int PILLAR = 3, CROWN = PILLAR + 1;

    private static final List<Cell> CELLS;

    static {
        List<Cell> c = new ArrayList<>();
        // The floor: a ring of glyphs round the pit, and the star's four points.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) c.add(new Cell(x, 0, z, Part.GLYPH, true));
        for (int[] d : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) c.add(new Cell(d[0], 0, d[1], Part.GLYPH, true));
        // The corner pillars (walk in from any side).
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) for (int y = 1; y <= PILLAR; y++) c.add(new Cell(x, y, z, Part.PILLAR, false));
        // The crown: glyph corners over the pillars, plating between them, the lens shining down in the middle.
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Part p = x == 0 && z == 0 ? Part.LENS_DOWN : x != 0 && z != 0 ? Part.GLYPH : Part.PLATE;
                c.add(new Cell(x, CROWN, z, p, false));
            }
        }
        CELLS = Collections.unmodifiableList(c);
    }

    public static List<Cell> cells() {
        return CELLS;
    }

    /** Where a floor's seal down may go, round its Knot's pedestal (dx, dz), nearest first. */
    public static final int[][] AROUND_KNOT = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {3, 3}, {-3, -3}, {3, -3}, {-3, 3}, {4, 1}, {-4, -1}, {2, 2}, {-2, -2}};

    /** Whether a cell is free for the seal or its gate. */
    public interface Free {
        /** {@code floor}: solid floor not carrying a conduit; otherwise: open air. */
        boolean free(int x, int y, int z, boolean floor);
    }

    /**
     * The seal down beside a Knot standing on its pedestal at (kx, ky, kz): the first spot round it whose pit and the
     * headroom over it are clear and whose gate stands whole (pillars in open air), else the first spot with headroom,
     * else the plain spot beside it. Returns {x, y, z}, y one under the pedestal (in the floor).
     */
    public static int[] down(int kx, int ky, int kz, Free free) {
        int[] fallback = null;
        for (int[] d : AROUND_KNOT) {
            int x = kx + d[0], y = ky - 1, z = kz + d[1];
            if (!free.free(x, y, z, true) || !free.free(x, y + 1, z, false) || !free.free(x, y + 2, z, false)) continue;
            if (fallback == null) fallback = new int[]{x, y, z};
            boolean whole = true;
            for (Cell c : CELLS) {
                if (c.part() == Part.PILLAR && !free.free(x + c.dx(), y + c.dy(), z + c.dz(), false)) {
                    whole = false;
                    break;
                }
            }
            if (whole) return new int[]{x, y, z};
        }
        return fallback != null ? fallback : new int[]{kx + 3, ky - 1, kz};
    }
}
