package com.jams.relicforge.core.crowd.gpu;

import com.jams.relicforge.core.bake.BakedBody;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * The Direct path's data (round 7c), packed on the CPU for client/crowd/direct and its shader
 * {@code assets/relicforge/shaders/core/crowd_direct.vsh}.
 *
 * <p>A model vertex, {@link #VERTEX_BYTES} bytes: position 3 floats (pixels, part space), uv 2 floats, colour rgba8
 * (alpha 0 marks a glow quad: full light), normal 3 signed bytes, tag 1 byte ({@link GpuMesh}: part, stump, mould,
 * decal). The same vertices as the Flywheel path's model, vertex for vertex.
 *
 * <p>A body row, {@link #ROW_TEXELS} RGBA32F texels in the bodies texture buffer: the palette (36 rows, {@link Palette}),
 * then (fold point xyz, lift), (hidden mask, stump mask, dither mask 0..1, 0), (block light, sky light, overlay u,
 * overlay v). Masks and light are small whole numbers held exactly as floats.
 */
public final class DirectPack {
    public static final int VERTEX_BYTES = 28;
    public static final int ROW_TEXELS = Palette.MAX_PARTS * 3 + 3;
    public static final int ROW_FLOATS = ROW_TEXELS * 4;

    private DirectPack() {}

    /** Writes a model's vertices at {@code out}'s position (advancing it); returns the count. Not thread safe. */
    public static int writeModel(BakedBody body, int tier, ByteBuffer out) {
        WRITER.b = out;
        WRITER.base = out.position();
        int n = GpuMesh.write(body, tier, WRITER);
        out.position(WRITER.base + n * VERTEX_BYTES);
        WRITER.b = null;
        return n;
    }

    private static final Writer WRITER = new Writer();

    private static final class Writer implements GpuMesh.Out {
        ByteBuffer b;
        int base;

        @Override
        public void vertex(int i, float x, float y, float z, int rgb, float u, float v, int part, boolean glow,
                           float nx, float ny, float nz) {
            int o = base + i * VERTEX_BYTES;
            ByteBuffer b = this.b;
            b.putFloat(o, x).putFloat(o + 4, y).putFloat(o + 8, z).putFloat(o + 12, u).putFloat(o + 16, v);
            b.put(o + 20, (byte) (rgb >> 16)).put(o + 21, (byte) (rgb >> 8)).put(o + 22, (byte) rgb).put(o + 23, glow ? 0 : (byte) 255);
            b.put(o + 24, snorm(nx)).put(o + 25, snorm(ny)).put(o + 26, snorm(nz)).put(o + 27, (byte) part);
        }
    }

    private static byte snorm(float f) {
        return (byte) Math.round(Math.max(-1, Math.min(1, f)) * 127);
    }

    /**
     * Writes one body's row at row {@code row} of {@code out} (absolute, floats): its {@link Palette} rows, fold point and
     * lift, masks, light ({@code light} packed as vanilla: block | sky << 16) and overlay (u | v << 16).
     */
    public static void writeRow(FloatBuffer out, int row, float[] palette, int parts, float foldX, float foldY, float foldZ,
                                float lift, int hidden, int stumps, float mask, int light, int overlay) {
        int o = row * ROW_FLOATS;
        int n = Math.min(parts, Palette.MAX_PARTS) * 12;
        for (int i = 0; i < n; i++) out.put(o + i, palette[i]);
        int e = o + Palette.FLOATS;
        out.put(e, foldX).put(e + 1, foldY).put(e + 2, foldZ).put(e + 3, lift);
        out.put(e + 4, hidden).put(e + 5, stumps).put(e + 6, mask).put(e + 7, 0);
        out.put(e + 8, light & 0xFFFF).put(e + 9, light >>> 16).put(e + 10, overlay & 0xFFFF).put(e + 11, overlay >>> 16);
    }
}
