package com.jams.relicforge.dome;

import net.minecraft.util.StringRepresentable;

/**
 * The pattern on the dome wall's face below the build limit, by place along the wall ({@code u}, blocks of arc) and
 * height above the apron ({@code v}). The worldgen builds it in blocks and the sky paints the same pattern where the
 * blocks are past render distance, so it hands over without a seam.
 *
 * <p>rf335 made it brutalist: board-formed concrete in 8-block lifts with recessed joints, a heavy fin every 32 (the
 * bays between them are set back a block, see {@link #recessed}), a plinth course at the foot, two service pipes
 * along the wall, and along the top a lamp-lit band under a dark ledge. No doors and no windows. rf347 took off the
 * louvred vent banks: from afar they read as windows (Jams). {@code LOUVRE} still seals the stair pillars' doors.
 */
public final class WallFace {
    private WallFace() {}

    /** Every period in the pattern divides this, so the painted copy tiles. */
    public static final int REPEAT = 128;
    /** The plinth course at the foot, and where the pipes run. */
    public static final int PLINTH = 4, PIPE_LOW = 18, PIPE_HIGH = 20;

    public enum Part implements StringRepresentable {
        CONCRETE(0x636561, 0, 0), BAND(0x50514E, 0, 0), PILASTER(0x6B6E69, 0, 0), LOUVRE(0x303133, 0, 0),
        PIPE(0x545049, 0, 0), STAIN(0x67625B, 0, 0), PLINTH(0x5B5D59, 0, 0), SLIT(0x6E675B, 0xC89A60, 7),
        LAMP(0x666053, 0xFFE7C0, 15), LEDGE(0x1F2125, 0, 0);

        /** The colour it reads as from afar (its texture's average, tools/gen_premises_wall.py), what it glows, and the light it gives. */
        public final int colour, glow, light;

        Part(int colour, int glow, int light) {
            this.colour = colour;
            this.glow = glow;
            this.light = light;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Whether {@code u} is on a fin. */
    public static boolean fin(int u) {
        return Math.floorMod(u, 32) < 3;
    }

    /** Whether the face at {@code u}, {@code v} is a bay set back a block between the fins (above the plinth, under the lamps). */
    public static boolean recessed(int u, int v, int top) {
        return !fin(u) && v >= PLINTH && v < top - 6;
    }

    /** The part at {@code u} along the wall and {@code v} above the apron, on a wall {@code top} rows tall. */
    public static Part at(int u, int v, int top) {
        if (v < 0) return Part.CONCRETE;
        if (v >= top - 4) return Part.LEDGE;
        if (v == top - 5) return Part.BAND;
        if (v == top - 6) {
            int l = Math.floorMod(u, 16);
            return l == 7 || l == 8 ? Part.LAMP : Part.BAND;
        }
        if (v < PLINTH) return Part.PLINTH;
        if (fin(u)) return Part.PILASTER;
        if (v == PIPE_LOW || v == PIPE_HIGH) return Part.PIPE;
        if (Math.floorMod(v, 8) == 0) return Part.BAND;
        return Part.CONCRETE;
    }

    static float hash(int a, int b, int seed) {
        long h = (a * 374761393L + b * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
