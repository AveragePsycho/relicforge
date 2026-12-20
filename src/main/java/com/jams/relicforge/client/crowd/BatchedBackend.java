package com.jams.relicforge.client.crowd;

import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The baseline crowd backend (horde rework W2): every body's vertices, transformed on the CPU by {@link BodyEmitter},
 * into one {@code entityCutoutNoCull} batch on the Facsimile atlas (one texture, one draw call for the whole horde),
 * faint bodies into a small {@code entityTranslucent} batch after it. Buffers from {@link ShaderPacks#levelBuffers()},
 * so shader packs light the crowd like any mob, and its batches are drawn in the stage they belong to.
 */
public final class BatchedBackend implements CrowdBackend, BodyEmitter.VertexSink {
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE);
    /** entityTranslucent without sorting on upload (sorting allocates a vector a quad every frame). */
    private static final RenderType FAINT = com.jams.relicforge.client.vfx.RelicRenderTypes.crowdFaint(FacsimileRenderer.TEXTURE);
    /** Nearer than this (squared blocks) both sides of every quad are drawn: 1-px strips show their backs. */
    private static final double CULL_FROM2 = 6 * 6;

    public final BodyEmitter emitter = new BodyEmitter();
    private final float[] m34 = new float[12], n33 = new float[9];
    private MultiBufferSource.BufferSource buffers;
    private VertexConsumer vc;
    private boolean solidOpen, faintOpen, shadow;
    private int verts;

    @Override
    public void begin(RenderLevelStageEvent event, boolean shadowPass) {
        shadow = shadowPass;
        verts = 0;
        solidOpen = faintOpen = false;
        vc = null;
        buffers = ShaderPacks.levelBuffers();
        PoseStack.Pose last = event.getPoseStack().last();
        Matrix4f m = last.pose();
        // Row-major 3x4 (JOML's mXY is column X, row Y).
        m34[0] = m.m00(); m34[1] = m.m10(); m34[2] = m.m20(); m34[3] = m.m30();
        m34[4] = m.m01(); m34[5] = m.m11(); m34[6] = m.m21(); m34[7] = m.m31();
        m34[8] = m.m02(); m34[9] = m.m12(); m34[10] = m.m22(); m34[11] = m.m32();
        Matrix3f n = last.normal();
        n33[0] = n.m00(); n33[1] = n.m10(); n33[2] = n.m20();
        n33[3] = n.m01(); n33[4] = n.m11(); n33[5] = n.m21();
        n33[6] = n.m02(); n33[7] = n.m12(); n33[8] = n.m22();
        emitter.view(m34, n33);
    }

    @Override
    public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int packedLight,
                     int overlay, float alpha, float mask, int lostMask) {
        open(alpha);
        boolean cull = x * x + z * z > CULL_FROM2;
        verts += emitter.body(this, body, tier, world, x, y, z, yaw, packedLight, overlay, alpha, lostMask, cull, !shadow);
    }

    @Override
    public void wounds(int[] pos, int[] aux, int off, int n) {
        emitter.decals(pos, aux, off, n);
    }

    /** Caps and decals only (set by {@link #wounds} first) for a body whose meshes the GPU path draws. */
    public void extras(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int packedLight,
                       int overlay, float alpha, int lostMask) {
        open(alpha);
        verts += emitter.extras(this, body, tier, world, x, y, z, yaw, packedLight, overlay, alpha, lostMask);
    }

    private void open(float alpha) {
        if (alpha < 1) {
            if (!faintOpen) {
                if (solidOpen) { buffers.endBatch(SOLID); solidOpen = false; }
                vc = buffers.getBuffer(FAINT);
                faintOpen = true;
            }
        } else if (!solidOpen) {
            vc = buffers.getBuffer(SOLID);
            solidOpen = true;
        }
    }

    @Override
    public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                       float nx, float ny, float nz) {
        // One-call entity-format vertex (client.FastVertex: the chained writes cost ~4x as much).
        vc.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
    }

    @Override
    public void end() {
        if (solidOpen) buffers.endBatch(SOLID);
        if (faintOpen) buffers.endBatch(FAINT);
        solidOpen = faintOpen = false;
        vc = null;
    }

    @Override
    public int vertices() {
        return verts;
    }
}
