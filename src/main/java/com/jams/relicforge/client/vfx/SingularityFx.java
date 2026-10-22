package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * A singularity on the client (rf125, rank.Singularity). A black sphere with a burning accretion ring round it,
 * the air bent hard over it, and streaks spiralling in. Blocks it tears from the ground are thrown as real
 * chunks ({@link Rubble}), and {@link #pull} drags every chunk in reach (Starfall's, a fault's, anything) into
 * orbit round it. The collapse: the sphere vanishes in a flash, everything in orbit is thrown back out
 * ({@link Rubble#blast}), the air bends outward and the view shakes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SingularityFx {
    private SingularityFx() {}

    /** The black sphere's radius, and the heart chunks circle at. */
    static final float CORE = 0.9f, ORBIT = 1.8f;

    static final class Hole {
        final Fx f;
        final Vec3 centre;
        final float pull;
        final int caster;
        long until;
        boolean closed;

        Hole(Fx f, Vec3 centre, float pull, int caster, long until) {
            this.f = f;
            this.centre = centre;
            this.pull = pull;
            this.caster = caster;
            this.until = until;
        }
    }

    private static final List<Hole> HOLES = new ArrayList<>();

    static void state(Fx f, Vec3 at, Vec3 info, float pull, int ticksLeft) {
        int caster = (int) Math.round(info.x);
        long now = f.level.getGameTime();
        for (Hole h : HOLES) {
            if (!h.closed && h.caster == caster && h.centre.distanceToSqr(at) < 0.25) {
                h.until = now + ticksLeft + 8;
                return;
            }
        }
        Hole h = new Hole(f, at, pull, caster, now + ticksLeft + 8);
        HOLES.add(h);
        open(h);
    }

    private static boolean live(Hole h) {
        ClientLevel level = Minecraft.getInstance().level;
        return !h.closed && level != null && level.getGameTime() < h.until;
    }

    private static void open(Hole h) {
        Fx f = h.f;
        int life = (int) Math.max(1, h.until - f.level.getGameTime());
        AirDistortion.lens(() -> live(h) ? h.centre : null, CORE * 4.5f, 1.0f);
        WorldFx.dome(h.centre, CORE * 1.25f, f.highlight(), life, 0.12f, true);
        AirDistortion.wave(h.centre, h.pull * 0.5f, 0.6f, false);
        WorldFx.flash(h.centre, 2.2f, f.highlight(), 4);
        ScreenFx.impact(h.centre, 0x1A0828, 0.4f, h.pull * 2);
        f.sound(() -> SoundEvents.END_PORTAL_SPAWN, h.centre, 0.7f, 0.5f);
    }

    static void tear(Fx f, Vec3 block, Vec3 centre, int stateId) {
        BlockState s = Block.stateById(stateId);
        if (s.isAir()) return;
        BlockPos pos = BlockPos.containing(block);
        // The block comes up whole, then breaks into a few chunks that the pull takes.
        for (int i = 0; i < f.count(6); i++) {
            f.smoke(0x9A9080, 0.4f, 0.4f, 16).setMotion(jitter(0.05), 0.08, jitter(0.05)).spawn(f.level, block.x + jitter(0.5), block.y + 0.5, block.z + jitter(0.5));
        }
        if (!ClientConfig.physicalVfx()) return;
        Vec3 up = centre.subtract(block).normalize();
        for (int i = 0; i < 3; i++) {
            Vec3 v = up.scale(0.25 + RANDOM.nextDouble() * 0.15).add(jitter(0.08), 0.15, jitter(0.08));
            Rubble.throwChunk(f.level, s, pos, block.add(jitter(0.3), 0.3, jitter(0.3)), v, 0.3f + RANDOM.nextFloat() * 0.25f, 80);
        }
    }

    static void collapse(Fx f, Vec3 centre, float pull) {
        for (Hole h : HOLES) if (h.centre.distanceToSqr(centre) < 0.25) h.closed = true;
        Rubble.blast(centre, pull, 1.1);
        WorldFx.flash(centre, 5f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), 8);
        WorldFx.shockwave(centre, pull * 0.8f, f.highlight(), 16);
        WorldFx.shockwave(f.onGround(centre), pull * 0.6f, f.primary(), 20);
        AirDistortion.wave(centre, pull * 0.9f, 1.0f, false);
        ScreenFx.impact(centre, f.highlight(), 1.0f, pull * 3);
        ScreenFx.shake(0.9f, 20);
        if (ClientConfig.physicalVfx()) Heave.start(f.level, f.onGround(centre), pull * 0.5f, 0.6f);
        for (int i = 0; i < f.count(50); i++) {
            Vec3 v = Fx.randomDir().scale(0.4 + RANDOM.nextDouble() * 0.6);
            f.streak(1.2f, 0.6f, 12 + RANDOM.nextInt(8)).setMotion(v.x, v.y, v.z).spawn(f.level, centre.x, centre.y, centre.z);
        }
        for (int i = 0; i < f.count(24); i++) {
            Vec3 v = Fx.randomDir().scale(0.15 + RANDOM.nextDouble() * 0.2);
            f.smoke(0x2A2030, 3f, 0.5f, 40 + RANDOM.nextInt(20)).setMotion(v.x, v.y, v.z).spawn(f.level, centre.x, centre.y, centre.z);
        }
    }

    /**
     * What a singularity does to a thing at {@code pos} (an acceleration, blocks a tick per tick), or null if
     * none reaches it: in toward the centre, harder closer, with a sideways part that sets it circling. Near the
     * heart the inward part flips to hold it on a ring rather than letting it pass through.
     */
    @Nullable
    public static Vec3 pull(ClientLevel level, Vec3 pos) {
        if (HOLES.isEmpty()) return null;
        for (Hole h : HOLES) {
            if (h.closed || h.f.level != level) continue;
            Vec3 to = h.centre.subtract(pos);
            double d = to.length();
            if (d > h.pull || d < 1e-3) continue;
            Vec3 in = to.scale(1 / d);
            Vec3 around = new Vec3(-in.z, 0, in.x);
            if (around.lengthSqr() < 1e-4) around = new Vec3(1, 0, 0);
            else around = around.normalize();
            double k = 0.03 + 0.09 * (1 - d / h.pull);
            // Held on a ring: pushed back out inside it, pulled in outside it.
            double radial = d < ORBIT ? -(ORBIT - d) * 0.12 : k;
            return in.scale(radial).add(around.scale(k * 0.9)).add(0, (h.centre.y - pos.y) * 0.01, 0);
        }
        return null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || HOLES.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            HOLES.clear();
            return;
        }
        long now = level.getGameTime();
        HOLES.removeIf(h -> h.closed || now > h.until);
        for (Hole h : HOLES) {
            Fx f = h.f;
            // The accretion ring: hot motes going round fast, tilted a little.
            int ring = f.count(10);
            double turn = now * 0.35;
            for (int i = 0; i < ring; i++) {
                double a = turn + RANDOM.nextDouble() * Math.PI * 2, r = CORE * (1.5 + RANDOM.nextDouble() * 0.8);
                Vec3 p = h.centre.add(Math.cos(a) * r, Math.sin(a) * r * 0.18, Math.sin(a) * r);
                Vec3 v = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(0.25);
                f.glow(0.45f, 5 + RANDOM.nextInt(4)).setColorData(Fx.color(0xFFF0D0, f.highlight())).setMotion(v.x, v.y, v.z)
                        .spawn(level, p.x, p.y, p.z);
            }
            // Streaks spiralling in from the edge of its pull.
            for (int i = 0; i < f.count(6); i++) {
                Vec3 p = h.centre.add(Fx.randomDir().scale(h.pull * (0.4 + RANDOM.nextDouble() * 0.5)));
                Vec3 in = h.centre.subtract(p).normalize();
                Vec3 v = in.scale(0.6).add(new Vec3(-in.z, 0, in.x).scale(0.3));
                f.streak(0.9f, 0.4f, 10).setMotion(v.x, v.y, v.z).spawn(level, p.x, p.y, p.z);
            }
            // Dust lifting off the ground under it.
            if (now % 2 == 0) {
                Vec3 g = f.onGround(h.centre.add(jitter(h.pull * 0.6), 0, jitter(h.pull * 0.6)));
                Vec3 v = h.centre.subtract(g).normalize().scale(0.12);
                f.smoke(0xA89C88, 0.5f, 0.35f, 30).setMotion(v.x, v.y, v.z).spawn(level, g.x, g.y + 0.2, g.z);
            }
            if (now % 20 == 0) f.sound(() -> SoundEvents.PORTAL_AMBIENT, h.centre, 0.8f, 0.4f);
        }
    }

    /**
     * The black sphere itself: drawn solid and unlit (an additive dome can't be darker than the world behind
     * it), breathing a little, swelling as it ripens.
     */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || HOLES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Hole h : HOLES) {
            if (h.closed) continue;
            float r = CORE * (1 + 0.06f * (float) Math.sin(now * 0.6));
            stack.pushPose();
            stack.translate(h.centre.x - cam.x, h.centre.y - cam.y, h.centre.z - cam.z);
            sphere(vc, stack.last().pose(), stack.last().normal(), r);
            stack.popPose();
        }
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    private static void sphere(VertexConsumer vc, Matrix4f pose, Matrix3f normal, float r) {
        int rings = 10, segs = 16;
        for (int i = 0; i < rings; i++) {
            double t0 = Math.PI * i / rings, t1 = Math.PI * (i + 1) / rings;
            for (int j = 0; j < segs; j++) {
                double p0 = 2 * Math.PI * j / segs, p1 = 2 * Math.PI * (j + 1) / segs;
                vertex(vc, pose, normal, r, t0, p0);
                vertex(vc, pose, normal, r, t1, p0);
                vertex(vc, pose, normal, r, t1, p1);
                vertex(vc, pose, normal, r, t0, p1);
            }
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, Matrix3f normal, float r, double theta, double phi) {
        float x = (float) (Math.sin(theta) * Math.cos(phi)), y = (float) Math.cos(theta), z = (float) (Math.sin(theta) * Math.sin(phi));
        vc.vertex(pose, x * r, y * r, z * r).color(6, 2, 10, 255).uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.pack(0, 0)).normal(normal, x, y, z).endVertex();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) HOLES.clear();
    }
}
