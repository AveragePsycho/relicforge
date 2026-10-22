package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.works.Echo;
import com.jams.relicforge.network.BlightWritingPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * A glyph wall resolving into text for one beat (rf219, the Works design section 6 "Writing"). The writing is drawn
 * flat on the wall's face in nacre; each letter starts as one of its glyphs (the enchanting table's alphabet), turns
 * into the real letter as the beat swells, and back into a glyph as it falls, each at its own moment.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWriting {
    private ClientWriting() {}

    private static final ResourceLocation GLYPHS = new ResourceLocation("minecraft", "alt");
    private static final int NACRE = 0xE6DDCB;
    private static final List<BlightWritingPacket> SHOWING = new ArrayList<>();

    public static void show(BlightWritingPacket msg) {
        if (SHOWING.size() > 16) SHOWING.remove(0);
        SHOWING.add(msg);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SHOWING.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || SHOWING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double time = mc.level.getGameTime() + event.getPartialTick();
        SHOWING.removeIf(w -> time > w.start() + Echo.SHOWN + 2);
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        Font font = mc.font;
        for (BlightWritingPacket w : SHOWING) {
            double t = time - w.start(), shown = Echo.shown(t);
            if (t < 0) continue;
            pose.pushPose();
            Vec3 c = Vec3.atCenterOf(w.pos()).add(w.face().getStepX() * 0.505, 0, w.face().getStepZ() * 0.505);
            pose.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
            pose.mulPose(Axis.YP.rotationDegrees(-w.face().toYRot()));
            float s = 0.016f;
            pose.scale(s, -s, s);
            List<String> lines = Echo.lines(w.text());
            int alpha = (int) (255 * Math.min(1, 0.35 + shown));
            for (int li = 0; li < lines.size(); li++) {
                String line = lines.get(li);
                MutableComponent text = Component.empty();
                for (int i = 0; i < line.length(); i++) {
                    // Each letter turns at its own point of the swell.
                    double at = 0.2 + 0.75 * (((line.charAt(i) * 31 + i * 17 + li * 7) & 63) / 63.0);
                    boolean real = shown >= at;
                    Style style = real ? Style.EMPTY : Style.EMPTY.withFont(GLYPHS);
                    text.append(Component.literal(String.valueOf(line.charAt(i))).withStyle(style));
                }
                float x = -font.width(text) / 2f, y = (li - lines.size() / 2f) * 10;
                font.drawInBatch(text, x, y, (alpha << 24) | NACRE, false, pose.last().pose(), buffers,
                        Font.DisplayMode.POLYGON_OFFSET, 0, 0xF000F0);
            }
            pose.popPose();
        }
        buffers.endBatch();
    }
}
