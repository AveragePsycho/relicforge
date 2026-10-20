package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.HudCorners;
import com.jams.relicforge.core.archivist.beyond.BeyondClient;
import com.jams.relicforge.core.archivist.inside.InsideClient;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The HUD inside the Archivist (blight/archivist-inside-design.md I7A, I9A): a plaque at the top left with the Font you
 * carry (a white bar to your cap), the ring you're on and its batteries lit against how many its spoke inward needs at once
 * (or, once a ring's spoke is open, when its lift next rises), and its great eyes open; ring two's Page-turn and ring
 * three's Gaze coming; a warning across the top while you are Marked; and, in any dimension, the white the view fades to
 * as you board and as you are put back ({@link InsideClient#white}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class InsideHud {
    private InsideHud() {}

    private static final ResourceLocation WITNESS = RelicForge.id("witness");
    /** The Font's white, the Archivist's gold, the Annex's blue, and the Marked warning's red. */
    private static final int FONT = 0xFFF6DF, GOLD = 0xE6CF96, BLUE = 0x2E9BFF, MARKED = 0xFF5A4A;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "archivist_inside", InsideHud::render);
        event.registerAboveAll("archivist_white", InsideHud::white);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.options.renderDebug) return;
        if (!mc.level.dimension().location().equals(WITNESS)) return;
        if (mc.screen == null) plaque(g, mc, width, height);
        if (InsideClient.marked()) marked(g, mc, width);
        if (InsideClient.ring() == 2) page(g, mc, width, height);
        if (InsideClient.ring() == 3) gaze(g, mc, width, height);
        int fever = InsideClient.fever();
        if (fever > 0) fever(g, mc, width, height, fever);
    }

    /** The fever: the view's edges flush red as it rises and burn while it breaks (paler under a battery's shield), and a line saying how long. */
    private static void fever(GuiGraphics g, Minecraft mc, int width, int height, int phase) {
        boolean safe = InsideClient.shielded();
        float beat = (float) Math.abs(Math.sin(System.currentTimeMillis() / (phase == 1 ? 420.0 : 160.0)));
        float k = phase == 1 ? 0.18f + 0.12f * beat : safe ? 0.12f : 0.35f + 0.2f * beat;
        int edge = (int) (k * 255) << 24 | (safe ? 0x804020 : 0xB02810);
        int band = Math.max(16, height / 6);
        for (int i = 0; i < band; i += 2) {
            int a = (int) ((edge >>> 24) * (1 - i / (float) band)) << 24 | (edge & 0xFFFFFF);
            g.fill(0, i, width, i + 2, a);
            g.fill(0, height - i - 2, width, height - i, a);
            g.fill(i, 0, i + 2, height, a);
            g.fill(width - i - 2, 0, width - i, height, a);
        }
        String key = phase == 1 ? "hud.relicforge.inside.fever_rising" : safe ? "hud.relicforge.inside.fever_safe" : "hud.relicforge.inside.fever_surge";
        Component line = Component.translatable(key, InsideClient.feverSeconds());
        g.drawCenteredString(mc.font, line, width / 2, height - 72, phase == 1 ? 0xFFFFB070 : safe ? 0xFFFFD98A : 0xFFFF5030);
    }

    private static void plaque(GuiGraphics g, Minecraft mc, int width, int height) {
        int on = InsideClient.ring();
        double share = BeyondClient.share(), cap = Math.max(1e-6, BeyondClient.cap());
        Component ring = Component.translatable(on == 4 ? "hud.relicforge.inside.heart" : on == 3 ? "hud.relicforge.inside.ring_three" : on == 2 ? "hud.relicforge.inside.ring_two" : "hud.relicforge.inside.ring_one");
        Component font = Component.translatable("hud.relicforge.inside.font", Math.round(share * 100), Math.round(cap * 100));
        int lift = InsideClient.liftSeconds();
        Component spoke = !InsideClient.spokeOpen() ? Component.translatable(on == 3 ? "hud.relicforge.inside.inkwells" : "hud.relicforge.inside.batteries",
                InsideClient.lit(), InsideClient.needs())
                : lift >= 0 ? (lift <= InsideRules.SPOKE_GATHER / 20 ? Component.translatable("hud.relicforge.inside.lift_now")
                        : Component.translatable("hud.relicforge.inside.lift_in", lift))
                : Component.translatable("hud.relicforge.inside.spoke_open");
        Component eyes = Component.translatable("hud.relicforge.inside.eyes", InsideClient.eyesOpen());
        int bar = 72;
        int w = Math.max(Math.max(Math.max(mc.font.width(font), mc.font.width(spoke)), Math.max(mc.font.width(ring), mc.font.width(eyes))), bar);
        int x, y;
        if (HudCorners.panelInCorner(mc, width, height)) {
            x = width - w - 12;
            y = HudCorners.rightTop(mc);
        } else {
            x = 6;
            y = HudCorners.leftTop();
        }
        ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, 57, InsideClient.spokeOpen() ? GOLD : BLUE);
        g.drawString(mc.font, ring, x, y, 0xFF000000 | GOLD, true);
        y += 10;
        g.drawString(mc.font, font, x, y, ForgeFrame.INK, true);
        // the share as a bar to the cap
        int by = y + 10;
        g.fill(x, by, x + w, by + 3, 0xFF120D09);
        g.fill(x, by, x + (int) Math.round(w * Math.max(0, Math.min(1, share / cap))), by + 3, 0xFF000000 | FONT);
        g.drawString(mc.font, spoke, x, y + 17, InsideClient.spokeOpen() ? 0xFF000000 | GOLD : ForgeFrame.INK, true);
        // one pip per battery the spoke needs, lit as they are
        int needs = Math.min(InsideClient.needs(), 24), lit = InsideClient.lit();
        for (int i = 0; i < needs; i++) {
            int px = x + i * 4;
            if (px + 3 > x + w) break;
            g.fill(px, y + 27, px + 3, y + 30, i < lit ? 0xFF000000 | FONT : 0xFF3A4A5A);
        }
        g.drawString(mc.font, eyes, x, y + 33, ForgeFrame.INK, true);
    }

    /** Ring two's Page-turn: a count down as it nears, and a banner while it sweeps. */
    private static void page(GuiGraphics g, Minecraft mc, int width, int height) {
        long t = (long) Math.floor(InsideClient.time());
        long in = InsideRules.pageIn(t);
        if (in > InsideRules.PAGE_WARN) return;
        boolean now = in == 0;
        Component line = now ? Component.translatable("hud.relicforge.inside.page_now")
                : Component.translatable("hud.relicforge.inside.page_in", (int) Math.ceil(in / 20.0));
        Component hint = Component.translatable("hud.relicforge.inside.page_hint");
        float pulse = 0.6f + 0.4f * (float) Math.abs(Math.sin(System.currentTimeMillis() / (now ? 140.0 : 300.0)));
        int a = (int) (pulse * 255) << 24;
        g.drawCenteredString(mc.font, line, width / 2, height - 84, a | 0xF4EEDC);
        g.drawCenteredString(mc.font, hint, width / 2, height - 72, ForgeFrame.INK);
    }

    /** Ring three's Gaze: a count down while the sun-eye's lid lifts, and a banner while it stares. */
    private static void gaze(GuiGraphics g, Minecraft mc, int width, int height) {
        long t = (long) Math.floor(InsideClient.time());
        long in = InsideRules.gazeIn(t);
        if (in > InsideRules.GAZE_WARN) return;
        boolean now = in == 0;
        Component line = now ? Component.translatable("hud.relicforge.inside.gaze_now")
                : Component.translatable("hud.relicforge.inside.gaze_in", (int) Math.ceil(in / 20.0));
        Component hint = Component.translatable("hud.relicforge.inside.gaze_hint");
        float pulse = 0.6f + 0.4f * (float) Math.abs(Math.sin(System.currentTimeMillis() / (now ? 140.0 : 300.0)));
        int a = (int) (pulse * 255) << 24;
        g.drawCenteredString(mc.font, line, width / 2, height - 84, a | 0xFFE7A0);
        g.drawCenteredString(mc.font, hint, width / 2, height - 72, ForgeFrame.INK);
    }

    /** "Marked": a pulsing banner across the top, under the boss bars. */
    private static void marked(GuiGraphics g, Minecraft mc, int width) {
        Component line = Component.translatable("hud.relicforge.inside.marked");
        Component hint = Component.translatable("hud.relicforge.inside.marked_hint");
        float pulse = 0.6f + 0.4f * (float) Math.abs(Math.sin(System.currentTimeMillis() / 180.0));
        int a = (int) (pulse * 255) << 24;
        int y = 34;
        int w = mc.font.width(line);
        g.fill(width / 2 - w - 8, y - 4, width / 2 + w + 8, y + 22, (int) (pulse * 0x70) << 24 | 0x200000);
        g.pose().pushPose();
        g.pose().translate(width / 2f, y, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(mc.font, line, -w / 2, 0, a | MARKED, true);
        g.pose().popPose();
        g.drawCenteredString(mc.font, hint, width / 2, y + 22, ForgeFrame.INK);
    }

    /** Boarding and the way home: the whole view goes white, holds, and clears (shown everywhere, the HUD hidden or not). */
    private static void white(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        float k = InsideClient.white();
        if (k <= 0) return;
        int a = Math.max(0, Math.min(255, Math.round(k * 255)));
        g.fill(0, 0, width, height, a << 24 | 0xFFFFFF);
    }
}
