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
    /** The weathering's own period, much longer so its marks don't visibly repeat; a multiple of {@link #REPEAT}. */
    public static final int WEAR = 4096;
    /** The plinth course at the foot, and where the pipes run. */
    public static final int PLINTH = 4, PIPE_LOW = 18, PIPE_HIGH = 20;

    public enum Part implements StringRepresentable {
        CONCRETE(0x636561, 0, 0), BAND(0x50514E, 0, 0), PILASTER(0x6B6E69, 0, 0), LOUVRE(0x303133, 0, 0),
        PIPE(0x545049, 0, 0), STAIN(0x67625B, 0, 0), PLINTH(0x5B5D59, 0, 0), SLIT(0x6E675B, 0xC89A60, 7),
        LAMP(0x666053, 0xFFE7C0, 15), LEDGE(0x1F2125, 0, 0),
        // rf348 weathering (see wear)
        DAMP(0x4A4B4A, 0, 0), WET(0x3C3D3C, 0, 0), RUST(0x705643, 0, 0), SPALL(0x514C47, 0, 0);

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

    /** The part at {@code u} along the wall and {@code v} above the apron, on a wall {@code top} rows tall, weathered. */
    public static Part at(int u, int v, int top) {
        Part face = face(u, v, top);
        if (face == Part.CONCRETE || face == Part.BAND || face == Part.PILASTER || face == Part.PLINTH) {
            Part worn = wear(u, v, top);
            if (worn != null) return worn;
        }
        return face;
    }

    /**
     * The weathering at {@code u}, {@code v} (rf348), or null where the face is clean; the paint lays it over
     * {@link #face} as its own layer. Rain runs off the lamp band in broad curtains, darkest at their heart and ragged at
     * the foot, rusty at the head; thin runs anywhere; rust bleeds down from the pipe brackets to the plinth; and low
     * down where the splash hits, the odd spalled patch with a wet ring. Some stretches of wall are weathered hard and
     * others nearly clean. Repeats every {@link #WEAR} blocks.
     */
    public static Part wear(int u, int v, int top) {
        if (v < 0 || v >= top - 6 || v == PIPE_LOW || v == PIPE_HIGH) return null;
        int w = Math.floorMod(u, WEAR);
        float zone = noise1(w, 512, 101);
        int down = top - 7 - v;
        // rain curtains
        int c = w / 12;
        if (hash(c, 3, 105) < 0.12f + 0.55f * zone * zone) {
            float length = (40 + 200 * (float) Math.pow(hash(c, 4, 106), 1.5)) * (0.6f + 0.6f * zone);
            float col = length * (0.55f + 0.45f * hash(w, 9, 109));
            if (down >= 0 && down < col) {
                boolean core = Math.abs((w % 12) - 5.5f) < 3.5f * hash(c, 6, 110) + 1;
                if (down < col * 0.12f && hash(w / 2, 5, 107) < 0.35f) return Part.RUST;
                return core && down < col * 0.6f ? Part.WET : Part.DAMP;
            }
        }
        // thin runs
        if (hash(w / 2, 7, 111) < 0.04f + 0.08f * zone) {
            float h = hash(w / 2, 8, 112);
            if (down >= 0 && down < 20 + 120 * h * h) return Part.DAMP;
        }
        // rust from the pipe brackets
        int m = w % 16;
        if (v < PIPE_LOW && (m == 8 || m == 9) && hash(w / 16, 1, 103) < 0.6f && v >= PIPE_LOW - 2 - (int) (13 * hash(w / 16, 2, 104))) return Part.RUST;
        // spalls in the splash zone
        if (v < 40) {
            float n = noise2(w, v, 10, 6, 102), thr = 0.93f - 0.1f * zone;
            if (n > thr) return Part.SPALL;
            if (n > thr - 0.05f) return Part.WET;
        }
        return null;
    }

    /** The face without its weathering: what repeats every {@link #REPEAT} blocks. */
    public static Part face(int u, int v, int top) {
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

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    /** Smooth noise along the wall, repeating every {@link #WEAR}. */
    static float noise1(int w, int cell, int seed) {
        int n = WEAR / cell, i = w / cell;
        float t = smooth((float) w / cell - i);
        return hash(i % n, 0, seed) * (1 - t) + hash((i + 1) % n, 0, seed) * t;
    }

    /** Smooth noise over the face, repeating every {@link #WEAR} along it. */
    static float noise2(int w, int v, int cu, int cv, int seed) {
        int n = WEAR / cu, i = w / cu, j = v / cv;
        float tx = smooth((float) w / cu - i), ty = smooth((float) v / cv - j);
        float a = hash(i % n, j, seed), b = hash((i + 1) % n, j, seed), c = hash(i % n, j + 1, seed), d = hash((i + 1) % n, j + 1, seed);
        return (a + (b - a) * tx) * (1 - ty) + (c + (d - c) * tx) * ty;
    }

    static float hash(int a, int b, int seed) {
        long h = (a * 374761393L + b * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
