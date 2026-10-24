package com.jams.relicforge.client.star;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.client.sky.SkyShaders;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.StarchartRite;
import com.jams.relicforge.core.star.Chart;
import com.jams.relicforge.core.star.StarField;
import com.jams.relicforge.core.star.StarSpec;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.star.StarchartService;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * Starchart's stars on the client (core.star.StarField): while the local player carries a Starchart relic, the
 * chartable stars are drawn over the sky by night, warm square points, gold once charted, with each constellation's
 * line drawn between its stars (brighter for the one casts call). Nobody else sees them.
 *
 * <p>Under the overworld's dome (client.sky.IndoorSky) they are the real stars behind the sky screens: the dome draws
 * them itself, right after its own picture ({@link #overDome}), and each burns a small square hole through its panel,
 * fixed to the real sky while the screens' painted lattice drifts past. When the screens glitch to the bare vault they
 * shine their brightest. Drawn with the skies' own shaders, so they go on over a shader pack's picture with the dome.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientStars {
    private ClientStars() {}

    static final float R = 90, STAR = 0.3f, LINE = 0.12f, HOLE = 0.9f, GLINT = 1.3f;
    /** Under the dome, stars lower than this sit behind the fog bank and the wall (about seven degrees up). */
    static final double DOME_LOW = 0.12;
    static final int WARM = 0xFFF4DE, GOLD = 0xFFE38A, CHOSEN = 0xFFE9A8, OTHER = 0xA9B8E8, HOLE_C = 0x010205, RIM = 0x261E16;

    /** The local bearer's chart and its numbers, or null without a Starchart relic. */
    record Look(Chart chart, StarSpec spec) {}

    static Look look() {
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = ClientCoreState.genome(i);
            if (g == null) continue;
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(StarchartRite.ID)) continue;
            ItemStack stack = ClientCoreState.stack(i);
            return new Look(StarchartService.read(stack), StarSpec.of(rite));
        }
        return null;
    }

    /** Under an open vanilla sky (or the Annex's): drawn after it. Under the dome, the dome draws them. */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().player == null || com.jams.relicforge.client.sky.IndoorSky.active(level)) return;
        draw(level, event.getPartialTick(), event.getPoseStack().last().pose(), false, false);
    }

    /**
     * Called by the dome right after it draws its sky, in the sky pass or over a shader pack's picture, with the
     * frame's view. {@code bare}: the screens are glitched to the grey vault this frame.
     */
    public static void overDome(ClientLevel level, float partial, PoseStack stack, boolean bare) {
        if (Minecraft.getInstance().player == null) return;
        draw(level, partial, stack.last().pose(), true, bare);
    }

    private static void draw(ClientLevel level, float partial, Matrix4f pose, boolean dome, boolean bare) {
        Look look = look();
        if (look == null) return;
        Chart chart = look.chart();
        float bright;
        if (StarchartService.starrySky(level)) {
            bright = 1;
        } else {
            if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) return;
            bright = level.getStarBrightness(partial) * 2f;
            if (!look.spec().clearSkies()) bright *= 1 - level.getRainLevel(partial);
            bright = Math.min(1, bright);
        }
        if (bright <= 0.02f) return;
        float tod = level.getTimeOfDay(partial);
        // nothing between them and you but the bare vault's dark: they shine their brightest
        float shine = bare ? 1.5f : 1f;

        RenderSystem.depthMask(false);
        SkyShaders.depthOff();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(SkyShaders::color);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // the holes the stars burn through the screens (the bare vault has no picture to thin)
        if (dome && !bare) {
            for (int i = 0; i < StarField.COUNT; i++) {
                double[] w = StarField.world(i, tod);
                if (w[1] < DOME_LOW) continue;
                float s = HOLE * (0.8f + 0.5f * StarField.brightness(i));
                square(b, pose, w, s + 0.15f, RIM, 0.35f * bright);
                square(b, pose, w, s, HOLE_C, 0.85f * bright);
            }
        }
        for (int k = 0; k < chart.constellations().size(); k++) {
            Chart.Constellation c = chart.constellations().get(k);
            boolean chosen = k == chart.selected();
            float a = bright * (chosen ? 0.75f : 0.45f);
            int n = c.stars().size();
            int segs = c.closed() && n >= 3 ? n : n - 1;
            for (int s = 0; s < segs; s++) {
                line(b, pose, StarField.world(c.stars().get(s), tod), StarField.world(c.stars().get((s + 1) % n), tod), chosen ? CHOSEN : OTHER, a, LINE);
            }
        }
        // the draft drawn on the panel, faint
        for (int s = 0; s + 1 < chart.draft().size(); s++) {
            line(b, pose, StarField.world(chart.draft().get(s), tod), StarField.world(chart.draft().get(s + 1), tod), 0xFFFFFF, bright * 0.25f, LINE);
        }
        for (int i = 0; i < StarField.COUNT; i++) {
            double[] w = StarField.world(i, tod);
            if (w[1] < (dome ? DOME_LOW : -0.05)) continue;
            boolean charted = chart.charted(i);
            int rgb = charted ? GOLD : WARM;
            float lum = StarField.brightness(i);
            float a = Math.min(1, bright * lum * (charted ? 1f : 0.8f) * shine);
            float size = STAR * (0.8f + 0.6f * lum) * (charted ? 1.3f : 1f);
            // a soft square glow, a faint cross glint, the point
            square(b, pose, w, size * 3.2f, rgb, a * 0.12f);
            double[][] uv = basis(w);
            float g = GLINT * (0.7f + 0.5f * lum);
            line(b, pose, along(w, uv[0], -g), along(w, uv[0], g), rgb, a * 0.3f, 0.04f);
            line(b, pose, along(w, uv[1], -g), along(w, uv[1], g), rgb, a * 0.3f, 0.04f);
            square(b, pose, w, size, rgb, a);
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    /** The sky direction {@code d} nudged {@code by} sky units along {@code axis}. */
    private static double[] along(double[] d, double[] axis, float by) {
        return norm(new double[] {d[0] * R + axis[0] * by, d[1] * R + axis[1] * by, d[2] * R + axis[2] * by});
    }

    /** A small square facing the viewer at direction {@code d}, {@code size} sky units from its middle to an edge. */
    private static void square(VertexConsumer vc, Matrix4f m, double[] d, float size, int rgb, float a) {
        double[][] uv = basis(d);
        float cx = (float) (d[0] * R), cy = (float) (d[1] * R), cz = (float) (d[2] * R);
        double[] u = uv[0], v = uv[1];
        put(vc, m, cx + (float) ((-u[0] - v[0]) * size), cy + (float) ((-u[1] - v[1]) * size), cz + (float) ((-u[2] - v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((u[0] - v[0]) * size), cy + (float) ((u[1] - v[1]) * size), cz + (float) ((u[2] - v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((u[0] + v[0]) * size), cy + (float) ((u[1] + v[1]) * size), cz + (float) ((u[2] + v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((-u[0] + v[0]) * size), cy + (float) ((-u[1] + v[1]) * size), cz + (float) ((-u[2] + v[2]) * size), rgb, a);
    }

    /** A thin band between two sky directions. */
    private static void line(VertexConsumer vc, Matrix4f m, double[] p, double[] q, int rgb, float a, float w) {
        double[] mid = norm(new double[] {p[0] + q[0], p[1] + q[1], p[2] + q[2]});
        double[] across = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
        double[] side = norm(cross(across, mid));
        float ax = (float) (p[0] * R), ay = (float) (p[1] * R), az = (float) (p[2] * R);
        float bx = (float) (q[0] * R), by = (float) (q[1] * R), bz = (float) (q[2] * R);
        float sx = (float) side[0] * w, sy = (float) side[1] * w, sz = (float) side[2] * w;
        put(vc, m, ax - sx, ay - sy, az - sz, rgb, a);
        put(vc, m, bx - sx, by - sy, bz - sz, rgb, a);
        put(vc, m, bx + sx, by + sy, bz + sz, rgb, a);
        put(vc, m, ax + sx, ay + sy, az + sz, rgb, a);
    }

    private static double[][] basis(double[] d) {
        double[] up = Math.abs(d[1]) > 0.9 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] u = norm(cross(up, d));
        double[] v = norm(cross(d, u));
        return new double[][] {u, v};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9 ? new double[] {0, 1, 0} : new double[] {a[0] / l, a[1] / l, a[2] / l};
    }

    private static void put(VertexConsumer vc, Matrix4f m, float x, float y, float z, int rgb, float a) {
        vc.vertex(m, x, y, z).color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Math.max(0, Math.min(255, Math.round(a * 255)))).endVertex();
    }
}
