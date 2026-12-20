package com.jams.relicforge.client.crowd.direct;

import com.google.common.collect.ImmutableMap;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.client.crowd.CrowdBackend;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.perf.PerfProbe;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.io.IOException;

/**
 * The crowd's "Direct" drawing (round 7c, Crowd drawing = Direct): our own vertex buffer and one multi-draw a frame,
 * no Flywheel ({@link DirectBackend}, {@link DirectGl}). The shader {@code relicforge:crowd_direct} is a vanilla
 * ShaderInstance, so fog, the two entity lights, the lightmap, the hurt overlay and the colour modulator are set as for
 * {@code rendertype_entity_cutout_no_cull}, whose render state ({@link RenderType#entityCutoutNoCull}) it draws under.
 *
 * <p>Off under a shader pack (the batched path draws then). Where the context lacks GL 4.3, the shader didn't load, or
 * a GL error follows our first draws, the crowd goes back to the batched path for the session and says why once in
 * the log.
 */
public final class DirectCrowd {
    private DirectCrowd() {}

    /** Bodies texture buffer's unit (vanilla binds Sampler0..2 only here; the unit's 2D binding is left alone). */
    static final int BODIES_UNIT = 7;

    public static final int UPLOAD = PerfProbe.section("horde.render.direct.upload");
    public static final int DRAW = PerfProbe.section("horde.render.direct.draw");
    public static final int COUNT_UPLOAD_KB = PerfProbe.counter("count.crowd.direct.uploadkb");
    public static final int COUNT_MADE = PerfProbe.counter("count.crowd.direct.made");
    public static final int COUNT_CPU = PerfProbe.counter("count.crowd.direct.cpu");
    public static final int COUNT_MODELS = PerfProbe.counter("count.crowd.direct.modelverts");
    public static final int COUNT_GROWN = PerfProbe.counter("count.crowd.direct.grown");

    /**
     * The vertex format the shader binds its attributes by (the VAO itself is ours, {@link DirectGl}, which reads the
     * locations back from the linked program). Every element is index 0: 1.20.1's VertexFormatElement refuses any
     * other index but on UV elements. Made when the shader loads, not in a static initializer: a mistake here must
     * not stop the class (and the crowd) from loading.
     */
    public static VertexFormat formatForTest() {
        return format();
    }

    static VertexFormat format() {
        VertexFormatElement.Usage g = VertexFormatElement.Usage.GENERIC;
        return new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
                .put("Position", new VertexFormatElement(0, VertexFormatElement.Type.FLOAT, g, 3))
                .put("UV0", new VertexFormatElement(0, VertexFormatElement.Type.FLOAT, g, 2))
                .put("Color", new VertexFormatElement(0, VertexFormatElement.Type.UBYTE, g, 4))
                .put("Normal", new VertexFormatElement(0, VertexFormatElement.Type.BYTE, g, 3))
                .put("Tag", new VertexFormatElement(0, VertexFormatElement.Type.UBYTE, g, 1))
                .put("Row", new VertexFormatElement(0, VertexFormatElement.Type.UINT, g, 1))
                .build());
    }

    private static ShaderInstance shader, glFor;
    private static DirectBackend backend;
    private static final Matrix4f VIEW = new Matrix4f();
    /** Why Direct can't draw this session (logged once), else null. */
    private static String broken;
    private static int checkedFrames;

    /** Whether this frame can draw the Direct way; else why not (logged once). Render thread. */
    public static String unavailable() {
        if (broken != null) return broken;
        if (ShaderPacks.inUse()) return "a shader pack is on";
        if (shader == null) return "its shader didn't load";
        return null;
    }

    /** The backend for this frame (GL objects made on first use and again after a resource reload). */
    public static CrowdBackend backend(CrowdFrame frame, BatchedBackend batched) {
        if (backend == null) backend = new DirectBackend(frame, batched);
        if (glFor != shader) {
            if (backend.gl.created()) backend.gl.delete();
            backend.clear();
            String why = DirectGl.unsupported();
            if (why != null) {
                fail(why);
                return batched;
            }
            backend.gl.create(DirectBackend.START_VERTS, shader.getId());
            backend.fresh();
            glFor = shader;
            checkedFrames = 0;
        }
        return backend;
    }

    /** After the crowd's frame ({@link CrowdBackend#end}): the one multi-draw. */
    public static void draw(RenderLevelStageEvent event) {
        DirectBackend be = backend;
        if (be == null || be.nRows == 0 || shader == null) {
            counters(be);
            return;
        }
        PerfProbe probe = PerfProbe.CLIENT;
        probe.begin(DRAW);
        boolean check = checkedFrames < 60;
        if (check) while (GL11.glGetError() != GL11.GL_NO_ERROR) { /* not ours */ }
        RenderType rt = RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE);
        rt.setupRenderState();
        ShaderInstance sh = shader;
        for (int i = 0; i < 3; i++) sh.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
        if (sh.MODEL_VIEW_MATRIX != null) sh.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
        if (sh.PROJECTION_MATRIX != null) sh.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        var view = sh.getUniform("ViewMat");
        if (view != null) view.set(VIEW.set(event.getPoseStack().last().pose()));
        if (sh.COLOR_MODULATOR != null) sh.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
        if (sh.FOG_START != null) sh.FOG_START.set(RenderSystem.getShaderFogStart());
        if (sh.FOG_END != null) sh.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (sh.FOG_COLOR != null) sh.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        if (sh.FOG_SHAPE != null) sh.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        RenderSystem.setupShaderLights(sh);
        sh.apply();
        int bodies = GL20.glGetUniformLocation(sh.getId(), "Bodies");
        if (bodies >= 0) GL20.glUniform1i(bodies, BODIES_UNIT);
        be.draw(BODIES_UNIT);
        sh.clear();
        rt.clearRenderState();
        BufferUploader.invalidate();
        if (check) {
            checkedFrames++;
            int err = GL11.glGetError();
            if (err != GL11.GL_NO_ERROR) fail("GL error 0x" + Integer.toHexString(err) + " after its draw");
        }
        probe.end(DRAW);
        counters(be);
    }

    private static void counters(DirectBackend be) {
        PerfProbe p = PerfProbe.CLIENT;
        if (be == null || !p.enabled()) return;
        p.add(UPLOAD, be.uploadNs);
        p.add(COUNT_UPLOAD_KB, be.uploadBytes >> 10);
        p.add(COUNT_MADE, be.made);
        p.add(COUNT_CPU, be.cpuBodies);
        p.add(COUNT_MODELS, be.ledger.poolVerts);
        p.add(COUNT_GROWN, be.gl.grown);
        be.gl.grown = 0;
    }

    private static void fail(String why) {
        if (broken != null) return;
        broken = why;
        RelicForge.LOGGER.warn("Bloom crowd: Direct drawing is off for this session, {}; drawn the batched way instead", why);
        if (backend != null) {
            if (backend.gl.created()) backend.gl.delete();
            backend.clear();
        }
    }

    /** A new level: models start over (the GL objects stay). */
    public static void unload() {
        if (backend != null) backend.clear();
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) {
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), RelicForge.id("crowd_direct"), format()), s -> shader = s);
            } catch (IOException | RuntimeException | LinkageError e) {
                RelicForge.LOGGER.warn("Bloom crowd: the Direct drawing shader didn't load", e);
                shader = null;
            }
        }
    }
}
