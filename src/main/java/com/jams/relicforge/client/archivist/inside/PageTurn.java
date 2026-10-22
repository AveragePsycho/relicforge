package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideClient;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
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
 * Ring two's Page-turn as you see it (R4A): a wall of vellum white, ruled with its writing, sweeping round the Stacks from
 * wall to wall and floor to vault, with a pale wash trailing behind it. Runs by the rings' clock ({@link InsideClient#time}),
 * so it needs no packets of its own; the server judges who it wipes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PageTurn {
    private PageTurn() {}

    private static final ResourceLocation WITNESS = RelicForge.id("witness");
    /** The page's white, and its ink. */
    private static final int PAPER = 0xF4EEDC, INK = 0x2A2018;
    /** How tall it stands, and how far its wash trails. */
    private static final int HIGH = RingPlan.WALL + 4, TRAIL = 36;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().equals(WITNESS) || InsideClient.ring() != 2) return;
        double t = InsideClient.time() + event.getPartialTick();
        double front = InsideRules.pageX((long) Math.floor(t));
        if (Double.isNaN(front)) return;
        front += (t - Math.floor(t)) * InsideRules.PAGE_SPEED;
        Vec3 cam = event.getCamera().getPosition();
        double x = front + Math.round((cam.x - front) / Bands.TWO_LEN) * (double) Bands.TWO_LEN;
        if (Math.abs(x - cam.x) > 320) return;
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.FOG_WALL;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        float z0 = (float) (Bands.TWO_Z - Bands.TWO_HALF - cam.z), z1 = (float) (Bands.TWO_Z + Bands.TWO_HALF - cam.z);
        float y0 = (float) (RingPlan.FLOOR - cam.y), y1 = (float) (RingPlan.FLOOR + HIGH - cam.y);
        float fx = (float) (x - cam.x);
        // the wash trailing behind, thinning out
        for (int k = TRAIL; k >= 2; k -= 2) {
            float a = 0.22f * (1 - k / (float) TRAIL);
            wall(vc, pose, fx - k, z0, z1, y0, y1, PAPER, a);
        }
        // the page itself, a sheet thick, ruled with its writing on both faces
        wall(vc, pose, fx - 0.6f, z0, z1, y0, y1, PAPER, 0.9f);
        wall(vc, pose, fx, z0, z1, y0, y1, PAPER, 0.95f);
        for (float face : new float[] {fx - 0.62f, fx + 0.02f}) {
            for (int line = 3; line < HIGH - 2; line += 3) {
                float ly = y0 + line;
                // each line written partway across, as a hand would
                float len = 0.45f + 0.5f * (float) Math.abs(Math.sin(line * 12.9898));
                float from = (float) Math.abs(Math.sin(line * 78.233)) * (1 - len);
                float a0 = z0 + (z1 - z0) * from, a1 = a0 + (z1 - z0) * len;
                quad(vc, pose, face, a0, a1, ly, ly + 0.35f, INK, 0.55f);
            }
        }
        buffers.endBatch(type);
    }

    private static void wall(VertexConsumer vc, Matrix4f pose, float x, float z0, float z1, float y0, float y1, int rgb, float a) {
        quad(vc, pose, x, z0, z1, y0, y1, rgb, a);
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, float x, float z0, float z1, float y0, float y1, int rgb, float a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, al = Math.max(0, Math.min(255, (int) (a * 255)));
        vc.vertex(pose, x, y0, z0).color(r, g, b, al).endVertex();
        vc.vertex(pose, x, y1, z0).color(r, g, b, al).endVertex();
        vc.vertex(pose, x, y1, z1).color(r, g, b, al).endVertex();
        vc.vertex(pose, x, y0, z1).color(r, g, b, al).endVertex();
    }
}
