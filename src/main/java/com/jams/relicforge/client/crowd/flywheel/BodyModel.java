package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.IndexSequence;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.api.material.CutoutShader;
import dev.engine_room.flywheel.lib.material.SimpleCutoutShader;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.QuadIndexSequence;
import dev.engine_room.flywheel.lib.vertex.FullVertexView;
import dev.engine_room.flywheel.lib.vertex.VertexView;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.List;

/**
 * One body's meshes at one tier as a Flywheel model (horde rework W3): a single mesh of every part ({@link GpuMesh}),
 * each vertex tagged with its part in the overlay slot, glow quads full-bright in the light slot. Uploaded once by
 * Flywheel when an instance first uses it; the vertices are written straight from the baked mesh, no copy is kept.
 */
public final class BodyModel implements Model {
    /**
     * The crowd's cutout (R4): the atlas's clear texels go, and a body's fade (its instance colour's alpha,
     * CrowdFrame.maskAlpha) drops pixels by an ordered 4x4 dither, so two tiers of one body cross-dissolve and bodies
     * fade in and out without blending.
     */
    public static final CutoutShader DITHER = new SimpleCutoutShader(RelicForge.id("cutout/crowd_dither.glsl"));

    /**
     * As the batched path's entityCutoutNoCull: the Facsimile atlas, cutout (dithered, {@link #DITHER}), no mipmaps,
     * both sides (1-px clothing strips show their backs), entity diffuse light, overlay on.
     */
    public static final Material MATERIAL = SimpleMaterial.builder()
            .texture(FacsimileRenderer.TEXTURE)
            .mipmap(false)
            .cutout(DITHER)
            .backfaceCulling(false)
            .build();

    final BakedBody body;
    final int tier;
    final int vertices;
    private final List<ConfiguredMesh> meshes;
    private final Vector4f sphere;

    public BodyModel(BakedBody body, int tier) {
        this.body = body;
        this.tier = tier;
        this.vertices = GpuMesh.vertices(body, tier);
        // Model space is pixels in part space: a loose sphere round the rest pose's parts (Flywheel's own culling
        // uses the instance's sphere, from the cull shader, not this).
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (BakedMesh m : BodyEmitter.meshes(body, tier)) {
            if (m.quads == 0) continue;
            minX = Math.min(minX, m.box[0]); minY = Math.min(minY, m.box[1]); minZ = Math.min(minZ, m.box[2]);
            maxX = Math.max(maxX, m.box[3]); maxY = Math.max(maxY, m.box[4]); maxZ = Math.max(maxZ, m.box[5]);
        }
        if (minX > maxX) { minX = minY = minZ = maxX = maxY = maxZ = 0; }
        float dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
        sphere = new Vector4f((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2,
                (float) Math.sqrt(dx * dx + dy * dy + dz * dz) / 2 + 2);
        meshes = List.of(new ConfiguredMesh(MATERIAL, new BodyMesh()));
    }

    @Override
    public List<ConfiguredMesh> meshes() {
        return meshes;
    }

    @Override
    public Vector4fc boundingSphere() {
        return sphere;
    }

    private final class BodyMesh implements Mesh {
        @Override
        public int vertexCount() {
            return vertices;
        }

        /**
         * The mesh packed once in Flywheel's vertex layout (round 7): Flywheel rewrites its whole mesh pool whenever any
         * mesh comes or goes, calling write() on every mesh, so later writes are one copy instead of a vertex at a time.
         * A direct buffer, freed with the model.
         */
        private java.nio.ByteBuffer packed;

        @Override
        public void write(MutableVertexList out) {
            if (out.getClass() == FullVertexView.class) {
                VertexView view = (VertexView) out;
                long bytes = (long) vertices * view.stride();
                if (packed == null) {
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect((int) bytes).order(java.nio.ByteOrder.nativeOrder());
                    FullVertexView mine = new FullVertexView();
                    mine.ptr(org.lwjgl.system.MemoryUtil.memAddress(b));
                    mine.vertexCount(vertices);
                    writeEach(mine);
                    packed = b;
                }
                org.lwjgl.system.MemoryUtil.memCopy(org.lwjgl.system.MemoryUtil.memAddress(packed), view.ptr(), bytes);
                return;
            }
            writeEach(out);
        }

        private void writeEach(MutableVertexList out) {
            GpuMesh.write(body, tier, (i, x, y, z, rgb, u, v, part, glow, nx, ny, nz) -> {
                out.x(i, x);
                out.y(i, y);
                out.z(i, z);
                out.r(i, (rgb >> 16 & 255) / 255f);
                out.g(i, (rgb >> 8 & 255) / 255f);
                out.b(i, (rgb & 255) / 255f);
                out.a(i, 1f);
                out.u(i, u);
                out.v(i, v);
                // The part tag rides in the overlay slot (the shader reads it, then puts the instance's overlay there).
                out.overlay(i, part);
                out.light(i, glow ? BodyEmitter.FULL_BRIGHT : 0);
                out.normalX(i, nx);
                out.normalY(i, ny);
                out.normalZ(i, nz);
            });
        }

        @Override
        public IndexSequence indexSequence() {
            return QuadIndexSequence.INSTANCE;
        }

        @Override
        public int indexCount() {
            return vertices / 4 * 6;
        }

        @Override
        public Vector4fc boundingSphere() {
            return sphere;
        }
    }
}
