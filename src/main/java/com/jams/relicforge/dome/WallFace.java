package com.jams.relicforge.dome;

import net.minecraft.util.StringRepresentable;

/**
 * The pattern on the dome wall's face below the build limit, by place along the wall ({@code u}, blocks of arc) and
 * height above the apron ({@code v}). The worldgen builds it in blocks and the sky paints the same pattern where the
 * blocks are past render distance, so it hands over without a seam: 8-block storeys, a pilaster every 32, a slit
 * window every 8 on every third storey (some lit), a service door with a green sign over it every 128, and along
 * the top a lamp-lit band under a dark ledge.
 */
public final class WallFace {
    private WallFace() {}

    /** Doors and the window pattern repeat every this many blocks along the wall. */
    public static final int REPEAT = 128;

    public enum Part implements StringRepresentable {
        CONCRETE(0x4B4F57, 0, 0), BAND(0x3A3D43, 0, 0), PILASTER(0x3E4249, 0, 0), WINDOW(0x333740, 0, 0),
        LIT_WINDOW(0x4A3E30, 0xFFD9A0, 10), DOOR(0x3F3E3B, 0, 0), SIGN(0x1E4A30, 0x40C070, 10), LAMP(0x3A3834, 0xFFE7C0, 15),
        LEDGE(0x1F2125, 0, 0);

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

    /** The part at {@code u} along the wall and {@code v} above the apron, on a wall {@code top} rows tall. */
    public static Part at(int u, int v, int top) {
        if (v < 0) return Part.CONCRETE;
        if (v >= top - 4) return Part.LEDGE;
        if (v == top - 5) return Part.BAND;
        if (v == top - 6) {
            int l = Math.floorMod(u, 16);   // (every pattern's period divides REPEAT, so the painted copy tiles)
            return l == 7 || l == 8 ? Part.LAMP : Part.BAND;
        }
        int du = Math.floorMod(u, REPEAT);
        if (du >= 60 && du < 68 && v < 7) return Part.DOOR;
        if (du >= 62 && du < 66 && v == 8) return Part.SIGN;
        if (Math.floorMod(u, 32) < 3) return Part.PILASTER;
        if (Math.floorMod(v, 8) == 0) return Part.BAND;
        int wu = Math.floorMod(u, 8), wv = Math.floorMod(v, 24);
        if (wu >= 3 && wu <= 5 && (wv == 14 || wv == 15) && v > 20 && v < top - 12) {
            return lit(du / 8, v / 24) ? Part.LIT_WINDOW : Part.WINDOW;
        }
        return Part.CONCRETE;
    }

    /** About one window in eight is lit, the same ones whether built or painted. */
    static boolean lit(int col, int row) {
        long h = (col * 374761393L + row * 668265263L + 12 * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f < 0.12f;
    }
}
