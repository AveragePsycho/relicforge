package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.visual.RiftShape;
import com.jams.relicforge.network.RiftPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * The Transcendence Trial's rift (RiftPacket, core.visual.RiftShape; preview: tools/rift_preview.py): a ragged tear
 * hanging upright in the open air, torn wider over three seconds, flaps of air peeling back off its edges, and through it
 * a starry void. The stars are fixed far behind it (on the side away from whoever looks), so they shift as you walk round
 * it like a real window. Seen edge-on it is a thin bright seam.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class TranscendRifts {
    private TranscendRifts() {}

    private record Rift(Vec3 at, float yaw, long born, long until, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {}

    private static final Map<Long, Rift> RIFTS = new HashMap<>();
    private static final int STARS = 520, STRIPS = 72;
    /** White gold, as the rank shows. */
    private static final float GR = 1f, GG = 0xF1 / 255f, GB = 0xC4 / 255f;

    public static void apply(RiftPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        Rift old = RIFTS.get(msg.id());
        long born = old != null ? old.born : now - msg.age();
        RIFTS.put(msg.id(), new Rift(new Vec3(msg.x(), msg.y(), msg.z()), msg.yaw(), born, now + msg.ticks(), mc.level.dimension()));
        if (old == null && msg.age() < 40) {
            mc.level.playLocalSound(msg.x(), msg.y(), msg.z(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 3f, 0.4f, false);
            mc.level.playLocalSound(msg.x(), msg.y(), msg.z(), SoundEvents.PORTAL_TRIGGER, SoundSource.HOSTILE, 1.5f, 0.5f, false);
            mc.level.playLocalSound(msg.x(), msg.y(), msg.z(), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 1.2f, 0.4f, false);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || RIFTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        RIFTS.values().removeIf(r -> r.until + 40 < now || !r.dim.equals(mc.level.dimension()));
        if (RIFTS.isEmpty()) return;
        float time = now + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f m = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer flat = buffers.getBuffer(RelicRenderTypes.HOLD_WINDOW);
        for (Map.Entry<Long, Rift> e : RIFTS.entrySet()) {
            Rift r = e.getValue();
            if (r.at.distanceToSqr(cam) > 512 * 512) continue;
            double open = RiftShape.opening(time - r.born);
            if (now > r.until) open *= Math.max(0, 1 - (time - r.until) / 40.0); // closing
            if (open <= 0.01) continue;
            new Frame(r, cam, e.getKey()).drawFlat(flat, m, open, time);
        }
        buffers.endBatch(RelicRenderTypes.HOLD_WINDOW);
        RenderType glow = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
        VertexConsumer vc = buffers.getBuffer(glow);
        for (Map.Entry<Long, Rift> e : RIFTS.entrySet()) {
            Rift r = e.getValue();
            if (r.at.distanceToSqr(cam) > 512 * 512) continue;
            double open = RiftShape.opening(time - r.born);
            if (now > r.until) open *= Math.max(0, 1 - (time - r.until) / 40.0);
            if (open <= 0.01) continue;
            new Frame(r, cam, e.getKey()).drawRim(vc, m, open, time);
        }
        buffers.endBatch(glow);
    }

    /** One rift's plane as seen from the camera: its axes, and which side the camera stands on. */
    private static final class Frame {
        final double cx, cy, cz, rx, rz, nx, nz;
        final double side;
        final Vec3 cam;
        final long seed;

        Frame(Rift r, Vec3 cam, long seed) {
            double yaw = Math.toRadians(r.yaw);
            rx = Math.cos(yaw);
            rz = Math.sin(yaw);
            nx = -Math.sin(yaw);
            nz = Math.cos(yaw);
            this.cam = cam;
            this.seed = seed;
            cx = r.at.x - cam.x;
            cy = r.at.y - cam.y;
            cz = r.at.z - cam.z;
            double dn = -(cx * nx + cz * nz); // camera's offset along the normal
            side = dn >= 0 ? 1 : -1;
        }

        void put(VertexConsumer vc, Matrix4f m, double u, double v, double n, float r, float g, float b, float a) {
            vc.vertex(m, (float) (cx + rx * u + nx * n), (float) (cy + v), (float) (cz + rz * u + nz * n)).color(r, g, b, a).endVertex();
        }

        void drawFlat(VertexConsumer vc, Matrix4f m, double open, float time) {
            // The void: strips from the middle line out to each edge, deep at the middle, bruised purple at the rim.
            for (int k = 0; k < STRIPS; k++) {
                double t0 = -1 + 2.0 * k / STRIPS, t1 = -1 + 2.0 * (k + 1) / STRIPS;
                double s0 = RiftShape.spine(t0, seed), s1 = RiftShape.spine(t1, seed);
                double v0 = t0 * RiftShape.HALF_HEIGHT, v1 = t1 * RiftShape.HALF_HEIGHT;
                for (int sd = -1; sd <= 1; sd += 2) {
                    double e0 = s0 + sd * RiftShape.edge(t0, sd, open, seed), e1 = s1 + sd * RiftShape.edge(t1, sd, open, seed);
                    put(vc, m, s0, v0, 0, 0.03f, 0.02f, 0.08f, 0.97f);
                    put(vc, m, e0, v0, 0, 0.22f, 0.10f, 0.34f, 0.97f);
                    put(vc, m, e1, v1, 0, 0.22f, 0.10f, 0.34f, 0.97f);
                    put(vc, m, s1, v1, 0, 0.03f, 0.02f, 0.08f, 0.97f);
                }
            }
            // The stars, fixed far behind it: drawn where the line from the eye to each passes through the tear.
            double dc = -(cx * nx + cz * nz); // camera along the normal, from the rift
            for (int i = 0; i < STARS; i++) {
                double[] s = RiftShape.star(i, seed);
                double pu = s[0], pv = s[1], pn = -side * s[2];
                // camera in local coords: (cu, cv, dc); star: (pu, pv, pn)
                double cu = -(cx * rx + cz * rz), cv = -cy;
                double f = dc / (dc - pn);
                double hu = cu + (pu - cu) * f, hv = cv + (pv - cv) * f;
                if (!RiftShape.inside(hu, hv, open, seed)) continue;
                double dist = Math.sqrt((hu - cu) * (hu - cu) + (hv - cv) * (hv - cv) + dc * dc);
                double half = s[3] * 0.0035 * dist;
                float tw = (float) (0.65 + 0.35 * Math.sin(time * 0.15 + i * 1.7));
                double n = side * 0.02;
                put(vc, m, hu - half, hv - half, n, tw, tw * 0.97f, tw * 0.9f, 1f);
                put(vc, m, hu + half, hv - half, n, tw, tw * 0.97f, tw * 0.9f, 1f);
                put(vc, m, hu + half, hv + half, n, tw, tw * 0.97f, tw * 0.9f, 1f);
                put(vc, m, hu - half, hv + half, n, tw, tw * 0.97f, tw * 0.9f, 1f);
            }
            // Flaps of torn air peeling back off its edges, towards whoever looks.
            for (int sd = -1; sd <= 1; sd += 2) {
                for (int i = 0; i < RiftShape.FLAPS; i++) {
                    double[] f = RiftShape.flap(i, sd, open, seed);
                    float wob = (float) (0.04 * Math.sin(time * 0.1 + i));
                    put(vc, m, f[0], f[1], f[2] * side, 0.84f, 0.89f, 0.97f, 0.75f);
                    put(vc, m, f[3], f[4], f[5] * side, 0.84f, 0.89f, 0.97f, 0.75f);
                    put(vc, m, f[6], f[7] + wob, f[8] * side, 0.95f, 0.96f, 1f, 0.55f);
                    put(vc, m, f[6], f[7] + wob, f[8] * side, 0.95f, 0.96f, 1f, 0.55f);
                }
            }
        }

        void drawRim(VertexConsumer vc, Matrix4f m, double open, float time) {
            float breathe = 0.75f + 0.25f * Mth.sin(time * 0.12f);
            int light = LightTexture.FULL_BRIGHT;
            for (int sd = -1; sd <= 1; sd += 2) {
                for (int k = 0; k < STRIPS; k++) {
                    double t0 = -1 + 2.0 * k / STRIPS, t1 = -1 + 2.0 * (k + 1) / STRIPS;
                    double e0 = RiftShape.spine(t0, seed) + sd * RiftShape.edge(t0, sd, open, seed);
                    double e1 = RiftShape.spine(t1, seed) + sd * RiftShape.edge(t1, sd, open, seed);
                    double v0 = t0 * RiftShape.HALF_HEIGHT, v1 = t1 * RiftShape.HALF_HEIGHT, w = 0.18;
                    float a = 0.8f * breathe;
                    rim(vc, m, e0 - sd * 0.02, v0, GR, GG, GB, a, light);
                    rim(vc, m, e0 + sd * w, v0, GR, GG, GB, 0, light);
                    rim(vc, m, e1 + sd * w, v1, GR, GG, GB, 0, light);
                    rim(vc, m, e1 - sd * 0.02, v1, GR, GG, GB, a, light);
                }
            }
        }

        private void rim(VertexConsumer vc, Matrix4f m, double u, double v, float r, float g, float b, float a, int light) {
            double n = side * 0.03;
            vc.vertex(m, (float) (cx + rx * u + nx * n), (float) (cy + v), (float) (cz + rz * u + nz * n))
                    .color(r, g, b, a).uv(0.5f, 0.5f).uv2(light).endVertex();
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RIFTS.clear();
    }
}
