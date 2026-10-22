package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.CrystalShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Ice crystals (rf76): faceted clusters that punch up out of the ground, glint while they stand, then
 * shatter into shards that bounce and melt ({@link Rubble#throwShard}), leaving a frost patch that
 * fades. A frozen creature is ringed by tall shards leaning in over it for as long as the server keeps
 * renewing its prison; when the renewals stop, the ring shatters. Shapes and shading in
 * {@link CrystalShape}. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Crystals {
    private Crystals() {}

    private static final int MAX_CLUSTERS = 64;
    private static final int FROST_FADE = 40;
    private static final List<Cluster> ACTIVE = new ArrayList<>();

    /**
     * A cluster about {@code size} blocks tall standing on {@code ground}, starting to grow after
     * {@code delay} ticks and shattering {@code hold} ticks after that.
     */
    public static void cluster(ClientLevel level, Vec3 ground, double size, int delay, int hold, int rgb) {
        if (!inRange(ground)) return;
        Random r = new Random(Fx.RANDOM.nextLong());
        add(new Cluster(ground, CrystalShape.cluster(r, size), level.getGameTime() + delay, hold, rgb, size * 0.55, false));
    }

    /**
     * Rings a frozen creature standing at {@code feet}. Sending it again for the same creature keeps the
     * ring standing; left alone, it shatters {@code hold} ticks later.
     */
    public static void encase(ClientLevel level, Vec3 feet, double width, double height, int hold, int rgb) {
        if (!inRange(feet)) return;
        long now = level.getGameTime();
        for (Cluster c : ACTIVE) {
            if (c.encasing && !c.shattered && c.base.distanceToSqr(feet) < 0.7 * 0.7) {
                c.shatterAt = now + hold;
                return;
            }
        }
        Random r = new Random(Fx.RANDOM.nextLong());
        Cluster c = new Cluster(feet, CrystalShape.encasing(r, width, height), now, hold, rgb, width * 0.5 + 0.5, true);
        add(c);
    }

    private static boolean inRange(Vec3 at) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return cam.distanceToSqr(at) < Rubble.RANGE * Rubble.RANGE;
    }

    private static void add(Cluster c) {
        if (ACTIVE.size() >= MAX_CLUSTERS) {
            for (int i = 0; i < ACTIVE.size(); i++) {
                if (!ACTIVE.get(i).encasing) {
                    ACTIVE.remove(i);
                    break;
                }
            }
        }
        ACTIVE.add(c);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        if (mc.isPaused() || ACTIVE.isEmpty()) return;
        long now = mc.level.getGameTime();
        Iterator<Cluster> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Cluster c = it.next();
            if (!c.shattered && now >= c.shatterAt) c.shatter(mc.level, now);
            if (c.shattered && now - c.shatteredAt > FROST_FADE) it.remove();
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Cluster c : ACTIVE) c.render(mc.level, vc, pose, cam, now);
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    // --- drawing helpers, shared with the shards ------------------------------------------------

    /** One flat, shaded facet (3 or 4 corners, any winding) of glassy {@code rgb} at {@code alpha}. */
    static void facet(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, int rgb, float alpha, Vec3... p) {
        facet(vc, pose, cam, cam, light, rgb, alpha, p);
    }

    /** As above, with vertices written relative to {@code origin} (an entity being rendered) and shaded for {@code eye}. */
    static void facet(VertexConsumer vc, PoseStack.Pose pose, Vec3 origin, Vec3 eye, int light, int rgb, float alpha, Vec3... p) {
        Vec3 cam = origin;
        Vec3 n = p[1].subtract(p[0]).cross(p[2].subtract(p[0]));
        double len = n.length();
        if (len < 1e-9) return;
        n = n.scale(1 / len);
        Vec3 centre = p[0].add(p[1]).add(p[2]).scale(1 / 3.0);
        Vec3 v = eye.subtract(centre).normalize();
        float[] c = CrystalShape.shade(n.x, n.y, n.z, v.x, v.y, v.z, rgb, alpha);
        // The normal faces the eye, as the shading assumed; the entity shader adds the world's light and shade.
        Vec3 ln = n.dot(v) < 0 ? n.scale(-1) : n;
        for (int i = 0; i < 4; i++) {
            Vec3 q = p[Math.min(i, p.length - 1)];
            vertex(vc, pose, q.x - cam.x, q.y - cam.y, q.z - cam.z, c[0], c[1], c[2], c[3], light, ln);
        }
    }

    static final Vec3 UP = new Vec3(0, 1, 0);

    /** One vertex of {@link RelicRenderTypes#GLASSY} (entity format: lit by the world and its light, rf78). */
    static void vertex(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z,
                       float r, float g, float b, float a, int light, Vec3 normal) {
        vc.vertex(pose.pose(), (float) x, (float) y, (float) z).color(r, g, b, a).uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
    }

    // --- one cluster ---------------------------------------------------------------------------

    private static final class Cluster {
        final Vec3 base;
        final List<CrystalShape.Spike> spikes;
        final long born;
        long shatterAt;
        final int rgb;
        final double frost;
        final boolean encasing;
        boolean shattered;
        long shatteredAt;

        Cluster(Vec3 base, List<CrystalShape.Spike> spikes, long born, int hold, int rgb, double frost, boolean encasing) {
            this.base = base;
            this.spikes = spikes;
            this.born = born;
            this.shatterAt = born + CrystalShape.GROW_TICKS + hold;
            this.rgb = rgb;
            this.frost = frost;
            this.encasing = encasing;
        }

        void shatter(ClientLevel level, long now) {
            shattered = true;
            shatteredAt = now;
            for (CrystalShape.Spike s : spikes) {
                Vec3 axis = axis(s);
                int pieces = Mth.clamp((int) Math.round(s.height() * 5), 2, 8);
                for (int i = 0; i < pieces; i++) {
                    double along = Fx.RANDOM.nextDouble() * s.height() * 0.9;
                    Vec3 at = foot(s).add(axis.scale(along));
                    Vec3 out = new Vec3(at.x - base.x, 0, at.z - base.z);
                    if (out.lengthSqr() < 1e-4) {
                        double ang = Fx.RANDOM.nextDouble() * Math.PI * 2;
                        out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                    } else out = out.normalize();
                    Vec3 vel = out.scale(0.04 + Fx.RANDOM.nextDouble() * 0.08).add(Fx.jitter(0.03), 0.06 + Fx.RANDOM.nextDouble() * 0.14, Fx.jitter(0.03));
                    float size = (float) Math.min(0.22, s.radius() * (0.7 + Fx.RANDOM.nextDouble() * 0.8));
                    Rubble.throwShard(at, vel, size, rgb);
                }
            }
            SoundEvent sound = encasing ? SoundEvents.GLASS_BREAK : SoundEvents.AMETHYST_CLUSTER_BREAK;
            ClientSounds.play(level, base.x, base.y + 0.5, base.z, sound, SoundSource.PLAYERS,
                    encasing ? 0.8f : 0.6f, 1.1f + Fx.RANDOM.nextFloat() * 0.3f);
        }

        Vec3 foot(CrystalShape.Spike s) {
            // Set a little into the ground so the base never floats on uneven blocks.
            return base.add(s.ox(), -0.12, s.oz());
        }

        static Vec3 axis(CrystalShape.Spike s) {
            return new Vec3(s.leanX(), 1, s.leanZ()).normalize();
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float now) {
            float age = now - born;
            if (age < 0) return;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(base.x, base.y + 0.5, base.z));
            float frostAlpha = 0.45f * Mth.clamp(age / 4f, 0, 1);
            if (shattered) frostAlpha *= 1 - Mth.clamp((now - shatteredAt) / FROST_FADE, 0, 1);
            if (frostAlpha > 0.01f) frostPatch(vc, pose, cam, light, frostAlpha);
            if (shattered) return;
            for (int i = 0; i < spikes.size(); i++) {
                double g = CrystalShape.grow(age - i * 0.4);
                if (g <= 0.01) continue;
                spike(vc, pose, cam, light, spikes.get(i), g);
            }
        }

        private void spike(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, CrystalShape.Spike s, double g) {
            Vec3 axis = axis(s);
            Vec3 a = axis.cross(new Vec3(0.3, 0.1, 1)).normalize();
            Vec3 b = axis.cross(a);
            Vec3 foot = foot(s);
            double rad = s.radius() * Math.max(0.25, g), h = s.height() * g;
            Vec3[] low = new Vec3[CrystalShape.SIDES], high = new Vec3[CrystalShape.SIDES];
            for (int k = 0; k < CrystalShape.SIDES; k++) {
                double q = k * Math.PI * 2 / CrystalShape.SIDES + s.twist();
                Vec3 o = a.scale(Math.cos(q) * rad).add(b.scale(Math.sin(q) * rad));
                low[k] = foot.add(o);
                high[k] = foot.add(o.scale(0.92)).add(axis.scale(h * CrystalShape.SHOULDER));
            }
            Vec3 tip = foot.add(axis.scale(h));
            int bright = brighten(rgb);
            for (int k = 0; k < CrystalShape.SIDES; k++) {
                int j = (k + 1) % CrystalShape.SIDES;
                facet(vc, pose, cam, light, rgb, 0.72f, low[k], low[j], high[j], high[k]);
                facet(vc, pose, cam, light, bright, 0.72f, high[k], high[j], tip);
            }
        }

        private void frostPatch(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, float alpha) {
            int frostRgb = 0xE6F6FF;
            int segs = 10;
            Vec3 c = base.add(0, 0.012, 0);
            for (int k = 0; k < segs; k++) {
                double a0 = k * Math.PI * 2 / segs, a1 = (k + 1) * Math.PI * 2 / segs;
                double r0 = frost * (0.85 + 0.25 * Math.sin(a0 * 3 + base.x)), r1 = frost * (0.85 + 0.25 * Math.sin(a1 * 3 + base.x));
                Vec3 p0 = c.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), p1 = c.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1);
                for (Vec3 q : new Vec3[]{c, p0, p1, p1}) {
                    vertex(vc, pose, q.x - cam.x, q.y - cam.y, q.z - cam.z,
                            ((frostRgb >> 16) & 0xFF) / 255f, ((frostRgb >> 8) & 0xFF) / 255f, (frostRgb & 0xFF) / 255f, alpha, light, UP);
                }
            }
        }

        private static int brighten(int rgb) {
            int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * 1.1f) + 10);
            int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * 1.1f) + 10);
            int b = Math.min(255, (int) ((rgb & 0xFF) * 1.1f) + 10);
            return r << 16 | g << 8 | b;
        }
    }
}
