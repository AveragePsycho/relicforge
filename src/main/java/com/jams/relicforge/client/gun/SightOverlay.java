package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.assembly.Hands;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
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
        else if (m.scoped() && m.hands != Hands.HIP && ScopeView.pip() && GunClient.aim(pt) > 0.9f)
            eyepiece(g, w, h, dx, dy, GunClient.aim(pt), ScopeView.magnification());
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

    // --- picture-in-picture (ScopeView) ------------------------------------------------------------------------------

    /**
     * The scope's eyepiece over the gun: a disc holding the scope's own picture (drawn this frame at its narrower field of
     * view, turned with the sway, so its middle is where shots go), shaded at its edge, a dark rim with a brass lip round
     * it, and the reticle for its power. It sits where the gun's eyepiece is, which moves with the sway as the gun does.
     */
    private static void eyepiece(GuiGraphics g, int w, int h, int dx, int dy, float aim, double mag) {
        var pic = ScopeView.picture();
        float cx = w / 2f + dx, cy = h / 2f + dy;
        float r = h * 0.21f;
        float in = Mth.clamp((aim - 0.9f) / 0.1f, 0, 1); // the picture comes up out of the dark as the eye settles
        g.flush();
        Matrix4f m = g.pose().last().pose();
        int seg = 64;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        // black behind, then the picture
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        ring(b, m, cx, cy, 0, r, seg, 0xFF000000, 0xFF000000);
        BufferUploader.drawWithShader(b.end());
        if (pic != null && in > 0) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, pic.getColorTextureId());
            b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
            int a = (int) (in * 255);
            for (int i = 0; i < seg; i++) {
                double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                tex(b, m, cx, cy, cx, cy, w, h, a);
                tex(b, m, cx + r * (float) Math.cos(a1), cy + r * (float) Math.sin(a1), cx, cy, w, h, a);
                tex(b, m, cx + r * (float) Math.cos(a0), cy + r * (float) Math.sin(a0), cx, cy, w, h, a);
            }
            BufferUploader.drawWithShader(b.end());
        }
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        // the eye box: the picture darkens toward its edge, as a real eyepiece does
        ring(b, m, cx, cy, r * 0.72f, r, seg, 0x00000000, 0xE0000000);
        // the eyepiece: a dark rubber rim with a brass lip on its outer edge
        float rim = r * 0.13f;
        ring(b, m, cx, cy, r, r + rim, seg, 0xFF15130F, 0xFF221E18);
        ring(b, m, cx, cy, r + rim, r + rim * 1.25f, seg, 0xFF9A7A3A, 0xFF5A4520);
        reticle(b, m, cx, cy, r, mag, (float) Minecraft.getInstance().getWindow().getGuiScale(), in);
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    private static void tex(BufferBuilder b, Matrix4f m, float x, float y, float cx, float cy, int w, int h, int a) {
        // the picture was drawn with the same aspect as the screen: one screen pixel off the middle is one there
        float u = 0.5f + (x - cx) / w, v = 0.5f - (y - cy) / h;
        b.vertex(m, x, y, 0).uv(u, v).color(255, 255, 255, a).endVertex();
    }

    /** A ring between radii r0 and r1 (r0 = 0 for a disc), inner and outer colours blended across it. */
    private static void ring(BufferBuilder b, Matrix4f m, float cx, float cy, float r0, float r1, int seg, int c0, int c1) {
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
            float x00 = cx + r0 * (float) Math.cos(a0), y00 = cy + r0 * (float) Math.sin(a0);
            float x01 = cx + r0 * (float) Math.cos(a1), y01 = cy + r0 * (float) Math.sin(a1);
            float x10 = cx + r1 * (float) Math.cos(a0), y10 = cy + r1 * (float) Math.sin(a0);
            float x11 = cx + r1 * (float) Math.cos(a1), y11 = cy + r1 * (float) Math.sin(a1);
            col(b, m, x00, y00, c0); col(b, m, x11, y11, c1); col(b, m, x10, y10, c1);
            col(b, m, x00, y00, c0); col(b, m, x01, y01, c0); col(b, m, x11, y11, c1);
        }
    }

    private static void col(BufferBuilder b, Matrix4f m, float x, float y, int c) {
        b.vertex(m, x, y, 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
    }

    private static void rect(BufferBuilder b, Matrix4f m, float x0, float y0, float x1, float y1, int c) {
        col(b, m, x0, y0, c); col(b, m, x0, y1, c); col(b, m, x1, y1, c);
        col(b, m, x0, y0, c); col(b, m, x1, y1, c); col(b, m, x1, y0, c);
    }

    /**
     * A reticle for each power: a low-power prism (under 3x) a lit chevron over a drop post; a 4x a duplex (heavy outer
     * posts, fine lines in to a gap); 8x and up a fine cross right across with mil dots. Line widths are in real pixels.
     */
    private static void reticle(BufferBuilder b, Matrix4f m, float cx, float cy, float r, double mag, float gui, float in) {
        float px = 1f / Math.max(1, gui);
        int ink = (int) (0xE0 * Math.max(0.3f, in)) << 24 | 0x0A0A0A;
        if (mag < 3) {
            int red = (int) (255 * in) << 24 | 0xFF3424, glow = (int) (70 * in) << 24 | 0xFF3424;
            float s = r * 0.07f, t = Math.max(2 * px, r * 0.012f);
            for (int side = -1; side <= 1; side += 2) { // the chevron: two short strokes meeting at the aim point
                for (int k = 0; k < 6; k++) {
                    float u = k / 6f;
                    float x = cx + side * s * u, y = cy + s * u;
                    rect(b, m, x - t * 1.8f, y - t * 1.8f, x + t * 1.8f, y + t * 1.8f, glow);
                    rect(b, m, x - t, y - t, x + t, y + t, red);
                }
            }
            rect(b, m, cx - t * 0.6f, cy + s * 1.6f, cx + t * 0.6f, cy + r * 0.55f, ink); // drop post
            for (int k = 1; k <= 3; k++) rect(b, m, cx - r * 0.05f / k, cy + s * 1.6f + r * 0.12f * k, cx + r * 0.05f / k, cy + s * 1.6f + r * 0.12f * k + 2 * px, ink);
            return;
        }
        if (mag < 6) {
            float heavy = Math.max(3 * px, r * 0.03f), fine = Math.max(px, r * 0.006f), gap = r * 0.04f, mid = r * 0.45f;
            rect(b, m, cx - r, cy - heavy / 2, cx - mid, cy + heavy / 2, ink);
            rect(b, m, cx + mid, cy - heavy / 2, cx + r, cy + heavy / 2, ink);
            rect(b, m, cx - heavy / 2, cy + mid, cx + heavy / 2, cy + r, ink);
            rect(b, m, cx - heavy / 2, cy - r, cx + heavy / 2, cy - mid, ink);
            rect(b, m, cx - mid, cy - fine / 2, cx - gap, cy + fine / 2, ink);
            rect(b, m, cx + gap, cy - fine / 2, cx + mid, cy + fine / 2, ink);
            rect(b, m, cx - fine / 2, cy - mid, cx + fine / 2, cy - gap, ink);
            rect(b, m, cx - fine / 2, cy + gap, cx + fine / 2, cy + mid, ink);
            rect(b, m, cx - fine, cy - fine, cx + fine, cy + fine, ink);
            return;
        }
        float fine = Math.max(px, r * 0.004f), dot = Math.max(1.5f * px, r * 0.012f);
        rect(b, m, cx - r, cy - fine / 2, cx + r, cy + fine / 2, ink);
        rect(b, m, cx - fine / 2, cy - r, cx + fine / 2, cy + r, ink);
        for (int k = 1; k <= 5; k++) {
            float o = r * 0.16f * k;
            rect(b, m, cx + o - dot, cy - dot, cx + o + dot, cy + dot, ink);
            rect(b, m, cx - o - dot, cy - dot, cx - o + dot, cy + dot, ink);
            rect(b, m, cx - dot, cy + o - dot, cx + dot, cy + o + dot, ink);
            rect(b, m, cx - dot, cy - o - dot, cx + dot, cy - o + dot, ink);
        }
    }
}
