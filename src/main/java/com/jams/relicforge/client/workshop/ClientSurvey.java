package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.network.WorkshopSurveyPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * rf775: what the Smith's Square read, drawn for the player who used it ({@link WorkshopSurveyPacket}): free spots in green
 * with what fits there written over them (cycling), what counts in gold, what doesn't in red with why, the kiln's hollow
 * faint and the pour's run in ember: the Forge Kit's lens colours. The card beside the crosshair is a Kit card. It fades after {@link #SHOW} ticks, or once the
 * player walks away.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientSurvey {
    private ClientSurvey() {}

    static final int SHOW = 20 * 20;
    static final double LEAVE = 32, LABELS = 12;

    private static WorkshopSurveyPacket shown;
    private static long at;

    public static void take(WorkshopSurveyPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        shown = p;
        at = level == null ? 0 : level.getGameTime();
    }

    private static boolean live(ClientLevel level) {
        if (shown == null || level == null) return false;
        var player = Minecraft.getInstance().player;
        if (level.getGameTime() - at > SHOW || level.getGameTime() < at
                || player == null || player.position().distanceToSqr(Vec3.atCenterOf(shown.core())) > LEAVE * LEAVE) {
            shown = null;
            return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) shown = null;
    }

    /** A straight thread from a room part's centre to its station's core. */
    private static void thread(PoseStack pose, VertexConsumer lines, Vec3 cam, BlockPos from, BlockPos to, int colour, float a) {
        float r = (colour >> 16 & 0xFF) / 255f, g = (colour >> 8 & 0xFF) / 255f, b = (colour & 0xFF) / 255f;
        float x0 = (float) (from.getX() + 0.5 - cam.x), y0 = (float) (from.getY() + 0.5 - cam.y), z0 = (float) (from.getZ() + 0.5 - cam.z);
        float x1 = (float) (to.getX() + 0.5 - cam.x), y1 = (float) (to.getY() + 0.5 - cam.y), z1 = (float) (to.getZ() + 0.5 - cam.z);
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-3f) return;
        dx /= len;
        dy /= len;
        dz /= len;
        var m = pose.last();
        lines.vertex(m.pose(), x0, y0, z0).color(r, g, b, a).normal(m.normal(), dx, dy, dz).endVertex();
        lines.vertex(m.pose(), x1, y1, z1).color(r, g, b, a).normal(m.normal(), dx, dy, dz).endVertex();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!live(level)) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float t = level.getGameTime() + event.getPartialTick();
        float pulse = 0.65f + 0.3f * (float) Math.sin(t / 8.0);
        float fade = Math.min(1f, (SHOW - (level.getGameTime() - at)) / 40f);
        for (WorkshopSurveyPacket.Mark k : shown.marks()) {
            BlockPos p = BlockPos.of(k.pos());
            AABB box = new AABB(p);
            int colour;
            float a;
            switch (k.kind()) {
                case WorkshopSurveyPacket.FREE -> {
                    box = box.deflate(0.12);
                    colour = ForgeKit.FREE;
                    a = pulse;
                }
                case WorkshopSurveyPacket.COUNTS -> {
                    box = box.inflate(0.005);
                    colour = ForgeKit.COUNTS;
                    a = 0.7f;
                }
                case WorkshopSurveyPacket.WRONG -> {
                    box = box.inflate(0.01);
                    colour = ForgeKit.NOT_COUNTING;
                    a = pulse;
                }
                case WorkshopSurveyPacket.ROOM -> {
                    // Workshop rooms: a room part that counts, with a thread to the station it serves.
                    box = box.inflate(0.005);
                    colour = ForgeKit.COUNTS;
                    a = 0.7f;
                    thread(pose, lines, cam, p, shown.core(), colour, 0.45f * fade);
                }
                case WorkshopSurveyPacket.FLOOR -> {
                    // Workshop rooms: the floor that grades the station, a faint wash in its grade's colour.
                    box = new AABB(p.getX() + 0.06, p.getY() + 1.0, p.getZ() + 0.06, p.getX() + 0.94, p.getY() + 1.015, p.getZ() + 0.94);
                    String g = k.labels().isEmpty() ? "1" : k.labels().get(0);
                    colour = g.equals("5") ? 0xFFB98BE8 : g.equals("3") ? 0xFFC8605A : 0xFFB8B0A2;
                    a = 0.3f;
                }
                case WorkshopSurveyPacket.HOLLOW -> {
                    box = box.deflate(0.35);
                    colour = ForgeKit.ACCENT;
                    a = 0.35f;
                }
                default -> {
                    box = box.deflate(0.25);
                    colour = ForgeKit.ACCENT;
                    a = 0.8f;
                }
            }
            float r = (colour >> 16 & 0xFF) / 255f, g = (colour >> 8 & 0xFF) / 255f, b = (colour & 0xFF) / 255f;
            LevelRenderer.renderLineBox(pose, lines, box.move(-cam.x, -cam.y, -cam.z), r, g, b, a * fade);
        }
        buffers.endBatch(RenderType.lines());
        // The words over the free spots (what fits there) and the ones that don't count (why), near ones only.
        Font font = mc.font;
        MultiBufferSource.BufferSource text = mc.renderBuffers().bufferSource();
        int cycle = (int) (t / 30);
        for (WorkshopSurveyPacket.Mark k : shown.marks()) {
            if ((k.kind() != WorkshopSurveyPacket.FREE && k.kind() != WorkshopSurveyPacket.WRONG) || k.labels().isEmpty()) continue;
            BlockPos p = BlockPos.of(k.pos());
            Vec3 c = Vec3.atCenterOf(p);
            if (c.distanceToSqr(cam) > LABELS * LABELS) continue;
            Component line = Component.translatable(k.labels().get(Math.floorMod(cycle + p.hashCode(), k.labels().size())));
            pose.pushPose();
            pose.translate(c.x - cam.x, c.y - cam.y + (k.kind() == WorkshopSurveyPacket.FREE ? 0.1 : 0.7), c.z - cam.z);
            pose.mulPose(event.getCamera().rotation());
            pose.scale(-0.02f, -0.02f, 0.02f);
            float x = -font.width(line) / 2f;
            int colour = k.kind() == WorkshopSurveyPacket.FREE ? ForgeKit.FREE : ForgeKit.NOT_COUNTING;
            font.drawInBatch(line, x, 0, colour, false, pose.last().pose(), text, Font.DisplayMode.SEE_THROUGH, 0x60000000,
                    LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        text.endBatch();
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!live(mc.level) || mc.options.hideGui || mc.screen != null) return;
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        List<Component> card = shown.card();
        if (card.isEmpty()) return;
        int w = 0;
        for (Component c : card) w = Math.max(w, font.width(c));
        int x = g.guiWidth() / 2 + 16, h = card.size() * 10 + 6, y = Math.max(4, g.guiHeight() / 2 - h / 2);
        x = Math.min(x, g.guiWidth() - w - 10);
        g.fill(x - 4, y - 3, x + w + 4, y + h - 3, ForgeKit.ghost(ForgeKit.CARD, 0.85));
        g.fill(x - 4, y - 3, x + w + 4, y - 2, ForgeKit.BRASS);
        for (int i = 0; i < card.size(); i++) g.drawString(font, card.get(i), x, y + i * 10, ForgeKit.TEXT, true);
    }
}
