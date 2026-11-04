package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactAwlItem;
import com.jams.relicforge.network.WorksOverlayPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The awl overlay (Runeworks step 5, rf354): holding an awl, each module near you shows a tag over its keystone
 * face, its name, what it's doing (green working, red stalled or unformed, grey idle) and its pace and Mana. The
 * server sends what's near each cycle; the tags fade if it stops.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWorksOverlay {
    private ClientWorksOverlay() {}

    private static final int NAME = 0xE8C27A, GOOD = 0x7FD46A, BAD = 0xE86A5A, IDLE = 0xB8B0A0, LINE = 0x9A9284;
    /** How long a cycle's tags last without the next (a cycle is a second). */
    private static final int LASTS = 50;
    private static List<WorksOverlayPacket.Entry> showing = List.of();
    private static long at;

    public static void show(WorksOverlayPacket msg) {
        showing = msg.entries();
        Minecraft mc = Minecraft.getInstance();
        at = mc.level == null ? 0 : mc.level.getGameTime();
    }

    /** What the server last sent, while it's fresh; empty once it's stale. */
    public static List<WorksOverlayPacket.Entry> fresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.getGameTime() - at > LASTS) return List.of();
        return showing;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) showing = List.of();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || showing.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof ArtifactAwlItem) && !(mc.player.getOffhandItem().getItem() instanceof ArtifactAwlItem)) return;
        long age = mc.level.getGameTime() - at;
        if (age > LASTS) return;
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        Font font = mc.font;
        for (WorksOverlayPacket.Entry e : showing) {
            Direction face = Direction.from3DDataValue(e.face());
            Vec3 c = Vec3.atCenterOf(BlockPos.of(e.pos())).add(face.getStepX() * 0.6, face.getStepY() * 0.6 + 0.85, face.getStepZ() * 0.6);
            double dist = c.distanceTo(cam);
            if (dist > 32) continue;
            pose.pushPose();
            pose.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
            pose.mulPose(event.getCamera().rotation());
            float s = 0.022f;
            pose.scale(-s, -s, s);
            boolean problem = e.status().startsWith("works.relicforge.problem.") || STALLS.contains(e.status().substring(e.status().lastIndexOf('.') + 1));
            boolean working = e.status().endsWith(".working") || e.status().endsWith(".anchoring");
            String key = e.status();
            int colour = problem ? BAD : working ? GOOD : IDLE;
            Component[] lines = {
                    Component.translatable("works.relicforge.module." + e.kind()),
                    Component.translatable(key),
                    Component.translatable("works.relicforge.overlay.line", e.perMinute(), e.mana())};
            int[] colours = {NAME, colour, LINE};
            int back = (int) (mc.options.getBackgroundOpacity(0.25f) * 255) << 24;
            for (int i = 0; i < lines.length; i++) {
                float x = -font.width(lines[i]) / 2f, y = (i - 1.5f) * 10;
                font.drawInBatch(lines[i], x, y, 0xFF000000 | colours[i], false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, back, 0xF000F0);
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** Statuses that mean it's stuck until someone does something (works.relicforge.status.*). */
    private static final java.util.Set<String> STALLS = java.util.Set.of("blocked", "no_mana", "cold", "hot", "full", "tank_full", "pot_full",
            "cracked", "bore_stuck", "bore_tough", "bore_protected");
}
