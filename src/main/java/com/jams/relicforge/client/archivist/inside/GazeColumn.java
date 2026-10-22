package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideClient;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * Ring three's Gaze as you see it (T4A): the sun-eye's stare, a column of white fire down from the glare onto the
 * pages, one sweeping each district ({@link ScriptoriumPlan#gaze}), with a scorch spreading on the page under it. Runs by
 * the rings' clock ({@link InsideClient#time}), so it needs no packets of its own; the server judges who it sears.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GazeColumn {
    private GazeColumn() {}

    private static final ResourceLocation WITNESS = RelicForge.id("witness");
    /** The stare's white, its fire at the rim, and the scorch under it. */
    private static final int WHITE = 0xFFF6DC, FIRE = 0xFFB040, SCORCH = 0xFF6A10;
    /** How high the column reaches into the glare, and how many sides it has (blocky, not round). */
    private static final int HIGH = 220, SIDES = 8;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().equals(WITNESS) || InsideClient.ring() != 3) return;
        double t = InsideClient.time() + event.getPartialTick();
        double f = InsideRules.gazeAt(t);
        if (Double.isNaN(f)) return;
        // it opens and closes over its first and last second
        double run = f * InsideRules.GAZE_RUN;
        float open = (float) Math.min(1, Math.min(run / 20, (InsideRules.GAZE_RUN - run) / 20));
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.FOG_WALL;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        float y0 = (float) (RingPlan.FLOOR + 1.05 - cam.y), y1 = (float) (RingPlan.FLOOR + HIGH - cam.y);
        float flicker = 0.85f + 0.15f * (float) Math.sin(t * 0.9);
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            double[] g = ScriptoriumPlan.gaze(d, f);
            double x = g[0] + Math.round((cam.x - g[0]) / Bands.THREE_LEN) * (double) Bands.THREE_LEN;
            double z = Bands.THREE_Z + g[1];
            if (Math.abs(x - cam.x) > 400) continue;
            float cx = (float) (x - cam.x), cz = (float) (z - cam.z), r = (float) InsideRules.GAZE_R;
            // a haze round it, the stare, and its white-hot heart
            prism(vc, pose, cx, cz, r + 3, y0, y1, FIRE, 0.10f * open);
            prism(vc, pose, cx, cz, r, y0, y1, WHITE, 0.32f * open * flicker);
            prism(vc, pose, cx, cz, r * 0.45f, y0, y1, WHITE, 0.55f * open);
            // the scorch on the page, a rim of fire round it
            disc(vc, pose, cx, cz, r, y0 + 0.02f, SCORCH, 0.35f * open);
            disc(vc, pose, cx, cz, r * 0.6f, y0 + 0.03f, WHITE, 0.5f * open * flicker);
        }
        buffers.endBatch(type);
    }

    private static void prism(VertexConsumer vc, Matrix4f pose, float cx, float cz, float r, float y0, float y1, int rgb, float a) {
        for (int i = 0; i < SIDES; i++) {
            double a0 = i * Math.PI * 2 / SIDES, a1 = (i + 1) * Math.PI * 2 / SIDES;
            float x0 = cx + (float) Math.cos(a0) * r, z0 = cz + (float) Math.sin(a0) * r;
            float x1 = cx + (float) Math.cos(a1) * r, z1 = cz + (float) Math.sin(a1) * r;
            quad(vc, pose, x0, y0, z0, x0, y1, z0, x1, y1, z1, x1, y0, z1, rgb, a);
        }
    }

    private static void disc(VertexConsumer vc, Matrix4f pose, float cx, float cz, float r, float y, int rgb, float a) {
        for (int i = 0; i < SIDES; i++) {
            double a0 = i * Math.PI * 2 / SIDES, a1 = (i + 1) * Math.PI * 2 / SIDES;
            float x0 = cx + (float) Math.cos(a0) * r, z0 = cz + (float) Math.sin(a0) * r;
            float x1 = cx + (float) Math.cos(a1) * r, z1 = cz + (float) Math.sin(a1) * r;
            quad(vc, pose, cx, y, cz, x0, y, z0, x1, y, z1, cx, y, cz, rgb, a);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, int rgb, float a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, al = Math.max(0, Math.min(255, (int) (a * 255)));
        vc.vertex(pose, ax, ay, az).color(r, g, b, al).endVertex();
        vc.vertex(pose, bx, by, bz).color(r, g, b, al).endVertex();
        vc.vertex(pose, cx, cy, cz).color(r, g, b, al).endVertex();
        vc.vertex(pose, dx, dy, dz).color(r, g, b, al).endVertex();
    }
}
