package com.jams.relicforge.core.bake;

/**
 * The quads of one part of a baked body at one detail level, final values only (horde rework W1): the renderer walks
 * {@link #q} and writes vertices, nothing looked up per frame.
 *
 * <p>Quad layout, {@link #STRIDE} floats: {@code nx, ny, nz} (part space), then four corners {@code x, y, z, u, v}
 * (pixels, part space; in the order FacsimileModel.quad emits them: a, d, c, b with u0/v0, u0/v1, u1/v1, u1/v0), then
 * the colour: {@code Float.intBitsToFloat(rgb)} with the 24-bit 0xRRGGBB in the low bits (alpha is always 255; keeping the
 * top byte zero means the bits are never a NaN pattern a JVM could rewrite). Read it with {@link #rgb}.
 */
public final class BakedMesh {
    public static final int STRIDE = 24;
    /** Offset of the colour in a quad. */
    public static final int COLOUR = 23;
    /** {@link #flags}: the box face the quad came from (0..5, FaceUv.FACES order) in the low three bits. */
    public static final int FACE_MASK = 7;
    /** {@link #flags}: drawn full-bright. */
    public static final int GLOW = 8;
    /**
     * {@link #flags}: a skin quad of a boned body (W7, {@link BonedBody}): its colour is the face's own (white, or a
     * carved wound's shade) and the drawer multiplies in the body's skin colour (its tint, or a thrall's ash).
     * Crowd meshes never set it: their skin quads carry the tint.
     */
    public static final int SKIN = 16;
    /** {@link #flags}: never culled as facing away (a face on an inverted cube axis, a carved wound's quad). W7 only. */
    public static final int NOCULL = 32;
    /**
     * {@link #flags}: a mould overlay quad (horde rework R6, {@link BodyBaker#mould}): laid over a full mesh face, so the
     * mid and far colours count it as covering that much of the face under it.
     */
    public static final int MOULD = 64;
    /**
     * {@link #flags}, with {@link #MOULD}: a face decal (a plain head's eyes and mouth, BodyBaker.Coat#decals), lifted
     * over the mould. Gore reads it apart from the mould (a decal goes with the face it is on).
     */
    public static final int DECAL = 128;

    public static final BakedMesh EMPTY = new BakedMesh(new float[0], new byte[0], new int[0], 0);

    public final float[] q;
    public final int quads;
    /** Per quad: face (low 3 bits) and GLOW. */
    public final byte[] flags;
    /**
     * Per quad, where it came from: {@code bone << 16 | cube << 3 | face} (a far-mesh quad: {@code lodBox << 3 | face},
     * bone bits all set). For gore and the hero layer, which map a quad back to the body's cubes.
     */
    public final int[] src;
    /**
     * Bounds of every corner, part space: minX, minY, minZ, maxX, maxY, maxZ (all 0 when empty). Mould patches
     * ({@link #MOULD}, lifted 0.15 px) are left out: the box is the body's own (feet, reach and IK read it).
     */
    public final float[] box;

    BakedMesh(float[] q, byte[] flags, int[] src, int quads) {
        this.q = q;
        this.flags = flags;
        this.src = src;
        this.quads = quads;
        float[] b = new float[6];
        if (quads > 0) {
            b[0] = b[1] = b[2] = Float.MAX_VALUE;
            b[3] = b[4] = b[5] = -Float.MAX_VALUE;
            boolean any = false;
            for (int i = 0; i < quads; i++) {
                if ((flags[i] & MOULD) != 0) continue;
                any = true;
                for (int k = 0; k < 4; k++) {
                    int o = i * STRIDE + 3 + k * 5;
                    for (int a = 0; a < 3; a++) {
                        b[a] = Math.min(b[a], q[o + a]);
                        b[3 + a] = Math.max(b[3 + a], q[o + a]);
                    }
                }
            }
            if (!any) java.util.Arrays.fill(b, 0);
        }
        this.box = b;
    }

    /**
     * A mesh from quads laid out as above (the hero layer's carved parts, horde rework W6). The arrays are kept, not
     * copied: the caller hands them over.
     */
    public static BakedMesh of(float[] q, byte[] flags, int[] src, int quads) {
        return quads == 0 ? EMPTY : new BakedMesh(q, flags, src, quads);
    }

    public int vertices() {
        return quads * 4;
    }

    /** The colour of quad {@code i}, 0xRRGGBB. */
    public int rgb(int i) {
        return Float.floatToRawIntBits(q[i * STRIDE + COLOUR]) & 0xFFFFFF;
    }

    public int face(int i) {
        return flags[i] & FACE_MASK;
    }

    public boolean glow(int i) {
        return (flags[i] & GLOW) != 0;
    }

    /** Growable quad list used while baking (never on a hot path). */
    static final class Builder {
        float[] q = new float[STRIDE * 16];
        byte[] flags = new byte[16];
        int[] src = new int[16];
        int n;

        void add(float nx, float ny, float nz, float[] corners, float u0, float v0, float u1, float v1, int rgb, int face,
                 boolean glow, int source) {
            if (n == flags.length) {
                q = java.util.Arrays.copyOf(q, q.length * 2);
                flags = java.util.Arrays.copyOf(flags, flags.length * 2);
                src = java.util.Arrays.copyOf(src, src.length * 2);
            }
            int o = n * STRIDE;
            q[o] = nx;
            q[o + 1] = ny;
            q[o + 2] = nz;
            float[] us = {u0, u0, u1, u1}, vs = {v0, v1, v1, v0};
            for (int k = 0; k < 4; k++) {
                int c = o + 3 + k * 5;
                q[c] = corners[k * 3];
                q[c + 1] = corners[k * 3 + 1];
                q[c + 2] = corners[k * 3 + 2];
                q[c + 3] = us[k];
                q[c + 4] = vs[k];
            }
            q[o + COLOUR] = Float.intBitsToFloat(rgb & 0xFFFFFF);
            flags[n] = (byte) ((face & FACE_MASK) | (glow ? GLOW : 0));
            src[n] = source;
            n++;
        }

        /** A quad with its own corners and texture coordinates: {@code xyzuv} holds four corners x, y, z, u, v. */
        void addRaw(float nx, float ny, float nz, float[] xyzuv, int rgb, int flag, int source) {
            grow();
            int o = n * STRIDE;
            q[o] = nx;
            q[o + 1] = ny;
            q[o + 2] = nz;
            System.arraycopy(xyzuv, 0, q, o + 3, 20);
            q[o + COLOUR] = Float.intBitsToFloat(rgb & 0xFFFFFF);
            flags[n] = (byte) flag;
            src[n] = source;
            n++;
        }

        /** Quad {@code i} of {@code m}, as it is. */
        void copy(BakedMesh m, int i) {
            grow();
            System.arraycopy(m.q, i * STRIDE, q, n * STRIDE, STRIDE);
            flags[n] = m.flags[i];
            src[n] = m.src[i];
            n++;
        }

        private void grow() {
            if (n == flags.length) {
                q = java.util.Arrays.copyOf(q, q.length * 2);
                flags = java.util.Arrays.copyOf(flags, flags.length * 2);
                src = java.util.Arrays.copyOf(src, src.length * 2);
            }
        }

        BakedMesh build() {
            if (n == 0) return EMPTY;
            return new BakedMesh(java.util.Arrays.copyOf(q, n * STRIDE), java.util.Arrays.copyOf(flags, n),
                    java.util.Arrays.copyOf(src, n), n);
        }
    }
}
