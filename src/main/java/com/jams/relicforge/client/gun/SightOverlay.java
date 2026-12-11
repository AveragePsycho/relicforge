package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.assembly.Hands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What an optic shows when a gun is brought to the eye (Jams 2026-12-10, after the first ADS screenshots): down a scope
 * the view goes black outside the tube's round picture with a fine cross in it (the held gun drops out, GunPoses), and a
 * reflex sight puts its dot on the middle of the lens. Iron sights need nothing here: the notch and post are on the model.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SightOverlay {
    private SightOverlay() {}

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerBelow(VanillaGuiOverlay.HOTBAR.id(), "gun_sight", SightOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float pt, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) return;
        GunModels.GunModel m = GunModels.of(mc.player.getMainHandItem());
        if (m == null) return;
        // the gun drifts (sway) and shots go where it points, so the picture drifts with it across a still world
        double[] sw = GunClient.sway(pt);
        double f = (h / 2.0) / Math.tan(Math.toRadians(Math.max(5, GunClient.fov()) / 2));
        int dx = (int) Math.round(f * Math.tan(Math.toRadians(sw[0])));
        int dy = (int) Math.round(f * Math.tan(Math.toRadians(sw[1])));
        if (GunPoses.looksThrough(m, pt)) scope(g, w, h, dx, dy, m.optic.equals("scope8"));
        else if (m.optic.equals("reflex") && m.hands != Hands.HIP && GunClient.aim(pt) > 0.8f) dot(g, w, h, dx, dy, GunClient.aim(pt));
    }

    /** The scope's picture: black past the tube's rim, a soft darker ring inside it, a cross with a gap at its middle. */
    private static void scope(GuiGraphics g, int w, int h, int dx, int dy, boolean fine) {
        int cx = w / 2 + dx, cy = h / 2 + dy;
        int r = (int) (Math.min(w, h) * 0.46f);
        for (int y = 0; y < h; y++) {
            int ry = y - cy;
            if (Math.abs(ry) >= r) {
                g.fill(0, y, w, y + 1, 0xFF000000);
                continue;
            }
            int half = (int) Math.sqrt((double) r * r - (double) ry * ry);
            g.fill(0, y, cx - half, y + 1, 0xFF000000);
            g.fill(cx + half, y, w, y + 1, 0xFF000000);
            // the rim shades inward a little, as looking down a tube does
            int rim = Math.max(2, r / 14);
            int inner = (int) Math.sqrt(Math.max(0, (double) (r - rim) * (r - rim) - (double) ry * ry));
            if (inner < half) {
                g.fill(cx - half, y, cx - inner, y + 1, 0x70000000);
                g.fill(cx + inner, y, cx + half, y + 1, 0x70000000);
            }
        }
        int ink = 0xE0101010;
        int gap = fine ? 6 : 4;
        int thick = fine ? 1 : 2;
        int heavy = 3;
        // the thick outer posts, then the fine lines in to the gap
        g.fill(cx - r, cy - heavy / 2, cx - r / 2, cy + heavy - heavy / 2, ink);
        g.fill(cx + r / 2, cy - heavy / 2, cx + r, cy + heavy - heavy / 2, ink);
        g.fill(cx - heavy / 2, cy + r / 2, cx + heavy - heavy / 2, cy + r, ink);
        g.fill(cx - r / 2, cy - thick / 2, cx - gap, cy + thick - thick / 2, ink);
        g.fill(cx + gap, cy - thick / 2, cx + r / 2, cy + thick - thick / 2, ink);
        g.fill(cx - thick / 2, cy - r / 2, cx + thick - thick / 2, cy - gap, ink);
        g.fill(cx - thick / 2, cy + gap, cx + thick - thick / 2, cy + r / 2, ink);
        g.fill(cx, cy, cx + 1, cy + 1, 0xFFC02020);
    }

    /** A red dot's dot: a small round red point, a hot centre and a faint halo, fading in as the gun comes up. */
    private static void dot(GuiGraphics g, int w, int h, int dx, int dy, float aim) {
        int cx = w / 2 + dx, cy = h / 2 + dy;
        int a = (int) (Mth.clamp((aim - 0.8f) / 0.2f, 0, 1) * 255);
        disc(g, cx, cy, 3.4f, (a * 28 / 255) << 24 | 0xFF2A1A);
        disc(g, cx, cy, 2.2f, (a * 90 / 255) << 24 | 0xFF2A1A);
        disc(g, cx, cy, 1.3f, a << 24 | 0xFF3424);
        g.fill(cx, cy, cx + 1, cy + 1, a << 24 | 0xFFC8B8);
    }

    /** A filled round spot of radius r (GUI pixels) centred on the pixel at (cx, cy), row by row. */
    private static void disc(GuiGraphics g, int cx, int cy, float r, int argb) {
        int n = (int) Math.ceil(r);
        for (int y = -n; y <= n; y++) {
            float ry = y;
            if (ry * ry > r * r) continue;
            int half = (int) Math.floor(Math.sqrt(r * r - ry * ry));
            g.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, argb);
        }
    }
}
