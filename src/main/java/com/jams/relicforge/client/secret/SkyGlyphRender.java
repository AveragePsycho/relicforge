package com.jams.relicforge.client.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SkyRules;
import com.jams.relicforge.network.SkyGlyphsPacket;
import com.jams.relicforge.secret.SkyGlyphs;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * The carriers pass (rf654): a sky screen that, at its hour, drops its picture for a dark panel with a line of House
 * Script on it, pale and flickering, drawn just after the sky so the land is in front of it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SkyGlyphRender {
    private SkyGlyphRender() {}

    private static List<SkyGlyphsPacket.Line> lines = List.of();

    public static void set(List<SkyGlyphsPacket.Line> l) {
        lines = List.copyOf(l);
    }

    /** How far out the panel is drawn, and one glyph's cell there. */
    static final float DIST = 100, CELL = 4.2f;

    /** rf666: the game tick the dome's screens last drew the lines on themselves (then the floating panel isn't needed). */
    public static long onScreens = Long.MIN_VALUE;

    /** The lines showing now (each only for its short spell in its hour, {@link SkyRules}). */
    public static List<SkyGlyphsPacket.Line> showing(ClientLevel level) {
        if (lines.isEmpty() || level.dimension() != Level.OVERWORLD) return List.of();
        List<SkyGlyphsPacket.Line> out = new java.util.ArrayList<>();
        for (SkyGlyphsPacket.Line l : lines)
            if (l.glyphs().length > 0 && SkyRules.showing(SkyRules.seed(l.yaw(), l.elevation()), l.hour(), com.jams.relicforge.core.secret.HouseClock.time(level.getGameTime(), com.jams.relicforge.core.secret.HouseClock.clientOffset))) out.add(l);
        return out;
    }

    /** It drops out now and then, like the other screens' faults. */
    public static boolean droppedOut(long t, int li) {
        return Math.floorMod(t / 3 + li * 7, 13) == 0;
    }

    /** With no dome screens (indoor sky off, or a shader pack's sky): the line on a panel of its own. */
    @SubscribeEvent
    public static void afterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || lines.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.dimension() != Level.OVERWORLD) return;
        long t = level.getGameTime();
        if (onScreens >= t - 1) return;
        List<SkyGlyphsPacket.Line> lines = showing(level);
        Matrix4f m = event.getPoseStack().last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        boolean any = false;
        for (int li = 0; li < lines.size(); li++) {
            SkyGlyphsPacket.Line l = lines.get(li);
            if (droppedOut(t, li)) continue;
            if (!any) {
                b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                any = true;
            }
            Vec3 d = SkyGlyphs.dir(l.yaw(), l.elevation());
            Vector3f f = new Vector3f((float) d.x, (float) d.y, (float) d.z);
            Vector3f right = new Vector3f(f).cross(0, 1, 0).normalize();
            Vector3f up = new Vector3f(right).cross(f).normalize();
            Vector3f c = new Vector3f(f).mul(DIST);
            int n = l.glyphs().length;
            float w = n * CELL + CELL, h = CELL * 1.8f;
            quad(b, m, c, right, up, -w / 2, -h / 2, w / 2, h / 2, 0.08f, 0.09f, 0.11f, 0.85f);
            float ch = CELL * 1.33f, x0 = -n * CELL / 2;
            for (int i = 0; i < n; i++) {
                int g = l.glyphs()[i];
                if (g < 0) continue;
                float gx = x0 + i * CELL + CELL * 0.2f, gy = -ch / 2, sw = CELL * 0.6f / 2, sh = ch / 2, th = CELL * 0.08f;
                for (int[] s : HouseScript.strokes(g)) {
                    float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
                    quad(b, m, c, right, up, Math.min(ax, bx) - th, Math.min(ay, by) - th, Math.max(ax, bx) + th, Math.max(ay, by) + th,
                            0.82f, 0.94f, 1f, 0.95f);
                }
            }
        }
        if (!any) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void quad(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f r, Vector3f u, float x0, float y0, float x1, float y1,
                             float red, float green, float blue, float a) {
        v(b, m, c, r, u, x0, y0, red, green, blue, a);
        v(b, m, c, r, u, x1, y0, red, green, blue, a);
        v(b, m, c, r, u, x1, y1, red, green, blue, a);
        v(b, m, c, r, u, x0, y1, red, green, blue, a);
    }

    private static void v(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f r, Vector3f u, float x, float y,
                          float red, float green, float blue, float a) {
        b.vertex(m, c.x + r.x * x + u.x * y, c.y + r.y * x + u.y * y, c.z + r.z * x + u.z * y).color(red, green, blue, a).endVertex();
    }
}
