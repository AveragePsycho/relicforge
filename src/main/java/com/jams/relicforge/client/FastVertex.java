package com.jams.relicforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Whole-vertex writes for entity-format geometry (outbreak brief B, from Jams's 2026-12-15 Spark profile): the chained
 * {@code vertex().color().uv().overlayCoords().uv2().normal()} calls each look up the format's next element in a map,
 * which was over a fifth of the render thread with a crowd and 40 Bloomed in view. BufferBuilder's one-call
 * {@code vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz)} writes the entity format straight through.
 * Render thread only (shared scratch vectors).
 */
public final class FastVertex {
    private FastVertex() {}

    private static final Vector4f P = new Vector4f();
    private static final Vector3f N = new Vector3f();

    /** Transforms a quad's normal once; read it back with {@link #nx()}, {@link #ny()}, {@link #nz()}. */
    public static void normal(Matrix3f n, float nx, float ny, float nz) {
        n.transform(N.set(nx, ny, nz));
    }

    public static float nx() { return N.x; }
    public static float ny() { return N.y; }
    public static float nz() { return N.z; }

    /** One vertex, position through {@code m}, normal already transformed (see {@link #normal}). */
    public static void put(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a,
                           float u, float v, int overlay, int light, float nx, float ny, float nz) {
        m.transform(P.set(x, y, z, 1f));
        vc.vertex(P.x, P.y, P.z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
    }
}
