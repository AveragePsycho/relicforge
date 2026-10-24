package com.jams.relicforge.client.star;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.StarchartRite;
import com.jams.relicforge.core.star.Chart;
import com.jams.relicforge.core.star.StarField;
import com.jams.relicforge.core.star.StarSpec;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.star.StarchartService;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * Starchart's stars on the client (core.star.StarField): while the local player carries a Starchart relic, the
 * chartable stars are drawn over the sky by night, faint until charted, gold once they are, with each constellation's
 * line drawn between its stars (brighter for the one casts call). Nobody else sees them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientStars {
    private ClientStars() {}

    static final float R = 90, STAR = 0.55f, LINE = 0.12f;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        Chart chart = null;
        StarSpec spec = null;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = ClientCoreState.genome(i);
            if (g == null) continue;
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(StarchartRite.ID)) continue;
            ItemStack stack = ClientCoreState.stack(i);
            chart = StarchartService.read(stack);
            spec = StarSpec.of(rite);
            break;
        }
        if (chart == null) return;
        float bright;
        if (StarchartService.starrySky(level)) {
            bright = 1;
        } else {
            if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) return;
            bright = level.getStarBrightness(event.getPartialTick()) * 2f;
            if (!spec.clearSkies()) bright *= 1 - level.getRainLevel(event.getPartialTick());
            bright = Math.min(1, bright);
        }
        if (bright <= 0.02f) return;
        float tod = level.getTimeOfDay(event.getPartialTick());
        Matrix4f pose = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.SKY_WASH);
        for (int i = 0; i < StarField.COUNT; i++) {
            double[] w = StarField.world(i, tod);
            if (w[1] < -0.05) continue;
            boolean charted = chart.charted(i);
            int rgb = charted ? 0xFFE38A : 0xCFE0FF;
            float a = bright * StarField.brightness(i) * (charted ? 1f : 0.45f);
            star(vc, pose, w, charted ? STAR * 1.4f : STAR, rgb, a);
        }
        for (int k = 0; k < chart.constellations().size(); k++) {
            Chart.Constellation c = chart.constellations().get(k);
            boolean chosen = k == chart.selected();
            int rgb = chosen ? 0xFFE9A8 : 0xA9B8E8;
            float a = bright * (chosen ? 0.75f : 0.45f);
            int n = c.stars().size();
            int segs = c.closed() && n >= 3 ? n : n - 1;
            for (int s = 0; s < segs; s++) {
                line(vc, pose, StarField.world(c.stars().get(s), tod), StarField.world(c.stars().get((s + 1) % n), tod), rgb, a);
            }
        }
        // The draft drawn on the panel, faint.
        for (int s = 0; s + 1 < chart.draft().size(); s++) {
            line(vc, pose, StarField.world(chart.draft().get(s), tod), StarField.world(chart.draft().get(s + 1), tod), 0xFFFFFF, bright * 0.25f);
        }
        buffers.endBatch(RelicRenderTypes.SKY_WASH);
    }

    /** A small square facing the viewer at direction {@code d}. */
    private static void star(VertexConsumer vc, Matrix4f m, double[] d, float size, int rgb, float a) {
        double[][] uv = basis(d);
        float cx = (float) (d[0] * R), cy = (float) (d[1] * R), cz = (float) (d[2] * R);
        double[] u = uv[0], v = uv[1];
        put(vc, m, cx + (float) ((-u[0] - v[0]) * size), cy + (float) ((-u[1] - v[1]) * size), cz + (float) ((-u[2] - v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((u[0] - v[0]) * size), cy + (float) ((u[1] - v[1]) * size), cz + (float) ((u[2] - v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((u[0] + v[0]) * size), cy + (float) ((u[1] + v[1]) * size), cz + (float) ((u[2] + v[2]) * size), rgb, a);
        put(vc, m, cx + (float) ((-u[0] + v[0]) * size), cy + (float) ((-u[1] + v[1]) * size), cz + (float) ((-u[2] + v[2]) * size), rgb, a);
    }

    /** A thin band between two sky directions. */
    private static void line(VertexConsumer vc, Matrix4f m, double[] p, double[] q, int rgb, float a) {
        double[] mid = norm(new double[] {p[0] + q[0], p[1] + q[1], p[2] + q[2]});
        double[] along = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
        double[] side = norm(cross(along, mid));
        float w = LINE;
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
