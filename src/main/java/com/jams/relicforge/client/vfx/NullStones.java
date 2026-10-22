package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.control.NullRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;

/**
 * Nullification zones on the client (rf97e): a ring of dead basalt standing stones that shoulder up
 * out of the ground with the turf heaving and clods thrown off them, stand matte and unlit by any
 * glow while ash sifts down inside, then crack and crumble back into rubble. Real geometry, lit like
 * an entity. Also answers {@link #nullified} for the local player's own movement boons.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class NullStones {
    private NullStones() {}

    /** A zone not heard of for this long is gone (it left view, or a packet was lost); the server re-sends every 40. */
    private static final int TIMEOUT = 100;

    private static final class Standing {
        final NullRules.Stone stone;
        final Vec3 base;
        final BlockState ground;
        final BlockPos groundPos;

        Standing(NullRules.Stone stone, Vec3 base, BlockState ground, BlockPos groundPos) {
            this.stone = stone;
            this.base = base;
            this.ground = ground;
            this.groundPos = groundPos;
        }
    }

    private static final class Zone {
        final long seed;
        final Vec3 center;
        final float radius;
        final int life;
        final List<Standing> stones = new ArrayList<>();
        int age, heard;

        Zone(long seed, Vec3 center, float radius, int life) {
            this.seed = seed;
            this.center = center;
            this.radius = radius;
            this.life = life;
        }
    }

    private static final List<Zone> ZONES = new ArrayList<>();

    public static void receive(ClientLevel level, long seed, Vec3 center, float radius, int age, int life) {
        for (Zone z : ZONES) {
            if (z.seed == seed && z.center.distanceToSqr(center) < 0.01) {
                z.age = age;
                z.heard = 0;
                return;
            }
        }
        Zone z = new Zone(seed, center, radius, life);
        z.age = age;
        for (NullRules.Stone s : NullRules.ring(radius, seed ^ Double.doubleToLongBits(center.x * 31 + center.z))) {
            Vec3 at = center.add(Math.cos(s.angle()) * radius, 0, Math.sin(s.angle()) * radius);
            BlockPos g = Rubble.groundBlock(level, at.add(0, 1, 0));
            BlockState state = g == null ? Blocks.STONE.defaultBlockState() : level.getBlockState(g);
            Vec3 base = new Vec3(at.x, g == null ? center.y : g.getY() + 1, at.z);
            z.stones.add(new Standing(s, base, state, g == null ? BlockPos.containing(at) : g));
        }
        ZONES.add(z);
        if (age < NullRules.RISE_TICKS) rise(level, z);
    }

    /** Is a relic dead at this point? (The local player's own boons ask.) */
    public static boolean nullified(Vec3 at) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && com.jams.relicforge.effect.NullZones.held(level, at)) return true; // a Censor's blank
        for (Zone z : ZONES) {
            if (z.age < z.life && NullRules.inside(at.x - z.center.x, at.y - z.center.y, at.z - z.center.z, z.radius)) return true;
        }
        return false;
    }

    /** The ring shoulders up: the turf heaves, clods of it are thrown off every stone, a grinding thud. */
    private static void rise(ClientLevel level, Zone z) {
        Heave.start(level, z.center, z.radius + 0.6f, 0.22f);
        for (Standing s : z.stones) {
            int n = 2 + RANDOM.nextInt(3);
            for (int i = 0; i < n; i++) {
                double q = RANDOM.nextDouble() * Math.PI * 2;
                Vec3 out = new Vec3(Math.cos(q), 0, Math.sin(q));
                Rubble.throwChunk(level, s.ground, s.groundPos, s.base.add(out.scale(0.25)).add(0, 0.1, 0),
                        out.scale(0.06 + RANDOM.nextDouble() * 0.06).add(0, 0.18 + RANDOM.nextDouble() * 0.12, 0),
                        0.12f + RANDOM.nextFloat() * 0.12f, 30 + RANDOM.nextInt(30));
            }
        }
        level.playLocalSound(z.center.x, z.center.y, z.center.z, SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 1.3f, 0.45f, false);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.distanceToSqr(z.center) < (z.radius + 8) * (z.radius + 8)) ScreenFx.shake(0.35f, 8);
    }

    /** A stone giving way: basalt chunks breaking off it, more as it goes. */
    private static void crumble(ClientLevel level, Standing s, double height) {
        BlockState basalt = Blocks.BASALT.defaultBlockState();
        Vec3 at = s.base.add(0, RANDOM.nextDouble() * Math.max(0.2, height), 0);
        Vec3 out = new Vec3(Math.cos(s.stone.angle()), 0, Math.sin(s.stone.angle()));
        Rubble.throwChunk(level, basalt, BlockPos.containing(at), at,
                out.scale(RANDOM.nextDouble() * 0.08 - 0.02).add(Fx.jitter(0.05), 0.05 + RANDOM.nextDouble() * 0.08, Fx.jitter(0.05)),
                0.1f + RANDOM.nextFloat() * 0.14f, 20 + RANDOM.nextInt(40));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ZONES.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            ZONES.clear();
            return;
        }
        if (mc.isPaused()) return;
        Iterator<Zone> it = ZONES.iterator();
        while (it.hasNext()) {
            Zone z = it.next();
            z.age++;
            if (z.age >= z.life || ++z.heard > TIMEOUT) {
                it.remove();
                continue;
            }
            boolean crumbling = z.age >= z.life - NullRules.CRUMBLE_TICKS;
            for (Standing s : z.stones) {
                double h = s.stone.height() * NullRules.risen(z.age, z.life);
                if (crumbling ? RANDOM.nextInt(2) == 0 : RANDOM.nextInt(400) == 0) crumble(level, s, h);
            }
            // Ash sifting down inside, grey and slow: the air itself gone still.
            int ash = Math.max(1, (int) (z.radius * z.radius * 0.25));
            for (int i = 0; i < ash; i++) {
                double q = RANDOM.nextDouble() * Math.PI * 2, d = Math.sqrt(RANDOM.nextDouble()) * z.radius;
                level.addParticle(RANDOM.nextInt(3) == 0 ? ParticleTypes.ASH : ParticleTypes.WHITE_ASH,
                        z.center.x + Math.cos(q) * d, z.center.y + 1 + RANDOM.nextDouble() * 2.5, z.center.z + Math.sin(q) * d,
                        0, -0.02, 0);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ZONES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        TextureAtlasSprite side = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.BASALT.defaultBlockState());
        TextureAtlasSprite top = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.POLISHED_BASALT.defaultBlockState());
        for (Zone z : ZONES) {
            double risen = NullRules.risen(z.age + pt, z.life);
            if (risen <= 0) continue;
            for (Standing s : z.stones) stone(vc, pose, level, cam, side, top, s, risen);
        }
        buffers.endBatch(Sheets.cutoutBlockSheet());
    }

    /**
     * One stone: a tapering four-sided prism, twisted on its axis and leaning outward, its foot sunk
     * below the ground while it rises (so it comes up out of the earth, not out of the air) and while
     * it crumbles. Sides are drawn in block-high bands so the basalt grain isn't stretched.
     */
    private static void stone(VertexConsumer vc, PoseStack.Pose pose, ClientLevel level, Vec3 cam,
                              TextureAtlasSprite side, TextureAtlasSprite cap, Standing s, double risen) {
        NullRules.Stone st = s.stone;
        double h = st.height();
        double sunk = (1 - risen) * (h + 0.2);
        double w0 = st.width(), w1 = st.width() * 0.62;
        Vec3 out = new Vec3(Math.cos(st.angle()), 0, Math.sin(st.angle()));
        Vec3 foot = s.base.add(0, -sunk - 0.15, 0);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(s.base.add(0, 0.5, 0)));
        int bands = Math.max(1, (int) Math.ceil(h + 0.15));
        Vec3[] lower = corners(foot, w0, st.twist());
        for (int b = 1; b <= bands; b++) {
            double f = b / (double) bands;
            Vec3 c = foot.add(out.scale(st.lean() * (h + 0.15) * f)).add(0, (h + 0.15) * f, 0);
            Vec3[] upper = corners(c, w0 + (w1 - w0) * f, st.twist() + 0.15 * f);
            float v0 = side.getV(0), v1 = side.getV(16 * Math.min(1, (h + 0.15) / bands));
            for (int k = 0; k < 4; k++) {
                int n = (k + 1) % 4;
                quad(vc, pose, cam, lower[k], lower[n], upper[n], upper[k], side.getU(0), side.getU(16), v1, v0, light);
            }
            lower = upper;
        }
        quad(vc, pose, cam, lower[0], lower[1], lower[2], lower[3], cap.getU(3), cap.getU(13), cap.getV(3), cap.getV(13), light);
    }

    private static Vec3[] corners(Vec3 c, double w, double twist) {
        Vec3[] q = new Vec3[4];
        for (int k = 0; k < 4; k++) {
            double a = twist + Math.PI / 2 * k + Math.PI / 4;
            q[k] = c.add(Math.cos(a) * w * 0.7071, 0, Math.sin(a) * w * 0.7071);
        }
        return q;
    }

    /** One flat face a-b-c-d, drawn both ways round, with its own flat normal so the light falls on it like stone. */
    private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             float u0, float u1, float v0, float v1, int light) {
        // The diagonals' cross is the face normal for this winding, so each side lights the way it faces.
        Vec3 n = c.subtract(a).cross(d.subtract(b));
        double len = n.length();
        n = len < 1e-6 ? new Vec3(0, 1, 0) : n.scale(1 / len);
        Matrix4f m = pose.pose();
        Matrix3f nm = pose.normal();
        Vec3[] q = {a, b, c, d};
        float[] us = {u0, u1, u1, u0}, vs = {v0, v0, v1, v1};
        for (int k = 0; k < 4; k++) vertex(vc, m, nm, cam, q[k], us[k], vs[k], light, n);
        // The other winding too, with its own normal: whichever way the corners ran, the outside shows.
        for (int k = 3; k >= 0; k--) vertex(vc, m, nm, cam, q[k], us[k], vs[k], light, n.scale(-1));
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 cam, Vec3 p, float u, float v, int light, Vec3 n) {
        vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, (float) n.x, (float) n.y, (float) n.z).endVertex();
    }
}
