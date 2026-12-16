package com.jams.relicforge.core.facsimile;

/**
 * Where a Facsimile cube's face sits on the atlas (client.facsimile.FacsimileModel draws with it, and the carved wounds
 * of client.gore.FacsCarve take their skin from the same spot, so a wound's edge carries on the texture round it).
 */
public final class FaceUv {
    private FaceUv() {}

    /** Faces in FacsimileModel's order. */
    public static final String[] FACES = {"north", "south", "west", "east", "up", "down"};

    /** The region a face draws from: the skin material for a skin (or unknown) material, else its own. */
    public static FacsimileAtlas.Region region(String skinMaterial, String mat) {
        boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
        FacsimileAtlas.Region reg = FacsimileAtlas.get(skin ? skinMaterial : mat);
        if (reg == null) reg = FacsimileAtlas.get("skin_waxy");
        return reg;
    }

    /**
     * {u0, v0, u1, v1} (0..1 over the atlas) of face {@code f} (FACES order) of a cube {@code w} x {@code h} pixels across
     * that face: a tiled region shows a patch the face's size, picked by {@code salt}; another region is shown whole.
     */
    public static float[] rect(FacsimileAtlas.Region reg, int f, float w, float h, long salt) {
        float u0, v0, u1, v1;
        if (reg.tiled()) {
            int tw = Math.max(1, Math.min(reg.w(), Math.round(w))), th = Math.max(1, Math.min(reg.h(), Math.round(h)));
            long hsh = com.jams.relicforge.core.random.Seeds.mix(salt * 7 + f);
            int ox = (int) Math.floorMod(hsh, (long) (reg.w() - tw + 1));
            int oy = (int) Math.floorMod(hsh >>> 20, (long) (reg.h() - th + 1));
            u0 = reg.x() + ox;
            v0 = reg.y() + oy;
            u1 = u0 + tw;
            v1 = v0 + th;
        } else {
            u0 = reg.x();
            v0 = reg.y();
            u1 = reg.x() + reg.w();
            v1 = reg.y() + reg.h();
        }
        float inv = 1f / FacsimileAtlas.SIZE;
        return new float[]{u0 * inv, v0 * inv, u1 * inv, v1 * inv};
    }

    /** A face's size across (its u and v extents), pixels, the cube stretched by {@code stretch} along Y. */
    public static float[] size(BodyPart.Cube c, int f, double stretch) {
        float dx = (float) (c.to()[0] - c.from()[0]), dy = (float) ((c.to()[1] - c.from()[1]) * stretch), dz = (float) (c.to()[2] - c.from()[2]);
        return switch (f) {
            case 0, 1 -> new float[]{dx, dy};
            case 2, 3 -> new float[]{dz, dy};
            default -> new float[]{dx, dz};
        };
    }

    /**
     * Texture coordinates of point {@code (x, y, z)} (the cube's frame) on face {@code f}, the way FacsimileModel lays
     * the face's corners (top-left first, as seen from outside).
     */
    public static float[] at(BodyPart.Cube c, int f, float[] rect, double x, double y, double z) {
        double x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        double s, t;
        switch (f) {
            case 0 -> { s = (x1 - x) / (x1 - x0); t = (y1 - y) / (y1 - y0); }
            case 1 -> { s = (x - x0) / (x1 - x0); t = (y1 - y) / (y1 - y0); }
            case 2 -> { s = (z - z0) / (z1 - z0); t = (y1 - y) / (y1 - y0); }
            case 3 -> { s = (z1 - z) / (z1 - z0); t = (y1 - y) / (y1 - y0); }
            case 4 -> { s = (x - x0) / (x1 - x0); t = (z - z0) / (z1 - z0); }
            default -> { s = (x1 - x) / (x1 - x0); t = (z - z0) / (z1 - z0); }
        }
        if (!Double.isFinite(s)) s = 0;
        if (!Double.isFinite(t)) t = 0;
        return new float[]{(float) (rect[0] + s * (rect[2] - rect[0])), (float) (rect[1] + t * (rect[3] - rect[1]))};
    }
}
