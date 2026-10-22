package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.client.vfx.WorldFx;
import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.entity.BlightResin;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * How blighted creatures' mutation attacks look (in the Blight's own language from project files
 * blight/blight-visual-identity.md: black chitin, hex shapes, threads, cores of hive light). The server says when
 * ({@link BlightStrikePacket}); each strike follows the creatures it joins and animates itself from its age.
 * <ul>
 *   <li>REACH: a jointed chitin limb with a lit seam whips out to you, barb first, and is drawn back.</li>
 *   <li>CORE: the core swells and hex rings close on it (the tell), a sight line shows where it has locked, then a
 *   thick beam fires with hex rings running down it.</li>
 *   <li>TETHER: three threads shoot out, hook into you and stay taut while beads of light run up them, then snap.</li>
 *   <li>RESIN: a real glob ({@link BlightResin}, drawn by {@link BlightResinRenderer}) that bursts where it lands.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BlightStrikes {
    private BlightStrikes() {}

    private static final RandomSource RANDOM = RandomSource.create();
    private static final int MAX = 256;
    private static final List<Strike> ACTIVE = new ArrayList<>();

    private static final class Strike {
        final int kind, source, target, colour, ticks;
        final float size;
        final Vec3 point, far;
        final long born;
        /** Whether it has shaken the screen yet (a ring running under you). */
        boolean shook;
        /** The far end once it stopped following the target (a limb that has landed, a target that is gone). */
        Vec3 end;
        boolean landed;

        Strike(BlightStrikePacket p, long born) {
            this.kind = p.kind();
            this.source = p.source();
            this.target = p.target();
            this.colour = p.colour();
            this.ticks = p.ticks();
            this.size = p.size();
            this.point = new Vec3(p.x(), p.y(), p.z());
            this.far = new Vec3(p.ex(), p.ey(), p.ez());
            this.born = born;
        }
    }

    public static void play(BlightStrikePacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (p.kind() == BlightStrikePacket.SNAP) {
            snap(level, p.source());
            return;
        }
        if (p.kind() == BlightStrikePacket.BLAST) {
            blast(level, new Vec3(p.x(), p.y(), p.z()), p.colour());
            shakeNear(new Vec3(p.x(), p.y(), p.z()), 0.45f, com.jams.relicforge.core.blight.HiveLord.PULSE_RADIUS + 8);
            return;
        }
        if (p.kind() == BlightStrikePacket.TEAR) {
            Vec3 at = new Vec3(p.x(), p.y(), p.z());
            WorldFx.flash(at, 1.8f, brighter(p.colour(), 0.4f), 8);
            burst(level, at, p.colour(), 20, 0.3);
            return;
        }
        if (p.kind() == BlightStrikePacket.SPIKE) {
            Vec3 at = new Vec3(p.x(), p.y(), p.z());
            WorldFx.shockwave(at.add(0, 0.05, 0), p.size() + 1, brighter(p.colour(), 0.3f), 12);
            WorldFx.flash(at.add(0, 0.5, 0), Math.max(1.5f, p.size()), brighter(p.colour(), 0.5f), 6);
            burst(level, at.add(0, 0.3, 0), p.colour(), 10 + (int) (p.size() * 4), 0.3);
            shakeNear(at, 0.2f + Math.min(0.4f, p.size() * 0.06f), p.size() + 10);
        }
        if (ACTIVE.size() >= MAX) ACTIVE.remove(0);
        Strike s = new Strike(p, level.getGameTime());
        ACTIVE.add(s);
        Entity src = level.getEntity(p.source());
        switch (p.kind()) {
            case BlightStrikePacket.SPEAR -> {
                if (src != null) level.playLocalSound(src.getX(), src.getY(), src.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 0.7f, 1.4f, false);
            }
            case BlightStrikePacket.CHARGE -> {
                if (src != null) {
                    level.playLocalSound(src.getX(), src.getY(), src.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1f, 1.7f, false);
                    level.playLocalSound(src.getX(), src.getY(), src.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1f, 0.6f, false);
                }
            }
            case BlightStrikePacket.BEAM -> fire(level, s, src);
            case BlightStrikePacket.TETHER -> {
                if (src != null) level.playLocalSound(src.getX(), src.getY(), src.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.HOSTILE, 1f, 0.5f, false);
            }
            default -> {}
        }
    }

    /** Where a creature's core sits: in its chest. */
    private static Vec3 core(Entity e, float pt) {
        if (e instanceof com.jams.relicforge.entity.BlightHegemon h) return h.focusPoint(pt); // the part winding up
        return e.getPosition(pt).add(0, e.getBbHeight() * 0.55, 0);
    }

    private static Vec3 middle(Entity e, float pt) {
        if (e instanceof com.jams.relicforge.entity.BlightHegemon h) return h.focusPoint(pt);
        return e.getPosition(pt).add(0, e.getBbHeight() * 0.5, 0);
    }

    /** A shake that falls off to nothing at {@code range} from {@code at} (through ScreenFx, so its slider holds). */
    private static void shakeNear(Vec3 at, float power, double range) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        double d = player.position().distanceTo(at);
        if (d < range) ScreenFx.shake(power * (float) (1 - d / range), 6 + (int) (power * 10));
    }

    /** How many of {@code n} particles to throw: the VFX density setting and the vanilla Particles setting, at least one. */
    private static int count(int n) {
        double scale = switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 1.0;
            case DECREASED -> 0.5;
            case MINIMAL -> 0.25;
        };
        return Math.max(1, (int) Math.round(n * scale * ClientConfig.vfxDensity()));
    }

    private static float[] rgb(int c) {
        return new float[]{((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    private static int brighter(int c, float t) {
        float[] f = rgb(c);
        int r = (int) (255 * Mth.lerp(t, f[0], 1)), g = (int) (255 * Mth.lerp(t, f[1], 1)), b = (int) (255 * Mth.lerp(t, f[2], 1));
        return r << 16 | g << 8 | b;
    }

    // --- one-off bursts ---------------------------------------------------------------------------------

    private static void fire(ClientLevel level, Strike s, Entity src) {
        Vec3 from = src != null ? core(src, 1) : s.point;
        WorldFx.beam(from, s.point, 0.55f, 0xFFFFFF, s.colour, Behaviour.CORE_BEAM, false);
        WorldFx.beam(from, s.point, 0.18f, 0xFFFFFF, brighter(s.colour, 0.6f), Behaviour.CORE_BEAM + 2, true);
        WorldFx.flash(from, 1.6f, brighter(s.colour, 0.5f), 6);
        WorldFx.flash(s.point, 2.2f, brighter(s.colour, 0.3f), 9);
        WorldFx.shockwave(s.point, 2.2f, s.colour, 12);
        burst(level, s.point, s.colour, 14, 0.25);
        level.playLocalSound(from.x, from.y, from.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.2f, 1.9f, false);
        level.playLocalSound(s.point.x, s.point.y, s.point.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 1.2f, 0.6f, false);
    }

    private static void snap(ClientLevel level, int source) {
        for (Strike s : ACTIVE) {
            if (s.kind != BlightStrikePacket.TETHER || s.source != source) continue;
            s.landed = true; // ends it at the next draw
            Entity a = level.getEntity(s.source), b = level.getEntity(s.target);
            if (a != null && b != null) {
                Vec3 mid = middle(a, 1).lerp(middle(b, 1), 0.5);
                burst(level, mid, s.colour, 8, 0.15);
                level.playLocalSound(mid.x, mid.y, mid.z, SoundEvents.LEASH_KNOT_BREAK, SoundSource.HOSTILE, 1f, 0.6f, false);
            }
        }
    }

    /** A Hive Lord's pulse lands: a ring tears across the ground, the ground flashes, chitin and light thrown up. */
    private static void blast(ClientLevel level, Vec3 at, int colour) {
        float r = (float) com.jams.relicforge.core.blight.HiveLord.PULSE_RADIUS;
        WorldFx.shockwave(at.add(0, 0.05, 0), r + 1, brighter(colour, 0.3f), 14);
        WorldFx.shockwave(at.add(0, 0.1, 0), r * 0.6f, colour, 10);
        WorldFx.flash(at.add(0, 0.5, 0), 3f, brighter(colour, 0.5f), 8);
        WorldFx.groundGlow(at.add(0, 0.05, 0), r, colour, 30);
        int n = count(12);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            burst(level, at.add(Math.cos(a) * r * 0.8, 0.2, Math.sin(a) * r * 0.8), colour, 4, 0.2);
        }
    }

    /** Motes of hive light and flakes of chitin thrown out from {@code at}. */
    private static void burst(ClientLevel level, Vec3 at, int colour, int n, double speed) {
        float[] c = rgb(colour);
        DustParticleOptions light = new DustParticleOptions(new Vector3f(c[0], c[1], c[2]), 1.1f);
        BlockParticleOption chitin = new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.BLIGHT_CHITIN.get().defaultBlockState());
        n = count(n);
        for (int i = 0; i < n; i++) {
            double vx = (RANDOM.nextDouble() - 0.5) * speed * 2, vy = RANDOM.nextDouble() * speed * 1.5, vz = (RANDOM.nextDouble() - 0.5) * speed * 2;
            level.addParticle(i % 3 == 0 ? chitin : light, at.x, at.y, at.z, vx, vy, vz);
        }
    }

    /** Where a resin glob lands: a burst of burning resin, a ring and a glow on the ground. */
    public static void splash(BlightResin resin) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 at = resin.position();
        int c = resin.colour();
        WorldFx.flash(at, 1.8f, brighter(c, 0.4f), 8);
        WorldFx.shockwave(at.add(0, 0.05, 0), (float) Behaviour.RESIN_SPLASH + 0.4f, c, 12);
        WorldFx.groundGlow(at.add(0, 0.05, 0), (float) Behaviour.RESIN_SPLASH, c, 50);
        burst(level, at, c, 18, 0.3);
        for (int i = 0, n = count(8); i < n; i++) {
            level.addParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE, at.x + (RANDOM.nextDouble() - 0.5),
                    at.y + 0.1, at.z + (RANDOM.nextDouble() - 0.5), 0, 0.04 + RANDOM.nextDouble() * 0.04, 0);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    // --- drawing ----------------------------------------------------------------------------------------

    /** What one frame draws with: chitin (lit by the world) and light (full bright), both relative to the camera. */
    private static final class Pen {
        final PoseStack pose;
        final MultiBufferSource.BufferSource buffers;
        final Vec3 cam;
        final ClientLevel level;
        final List<Runnable> lit = new ArrayList<>();

        Pen(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, ClientLevel level) {
            this.pose = pose;
            this.buffers = buffers;
            this.cam = cam;
            this.level = level;
        }

        Vector3f rel(Vec3 p) {
            return new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
        }

        int light(Vec3 p) {
            return LevelRenderer.getLightColor(level, BlockPos.containing(p));
        }

        /** A chitin bar (dark, lit by the world where it is). Drawn at once. */
        void chitin(Vec3 a, Vec3 b, float width) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
            BlightDraw.thread(pose, vc, rel(a), rel(b), width, 0.09f, 0.08f, 0.11f, light(a.lerp(b, 0.5)), OverlayTexture.NO_OVERLAY);
        }

        /** A bar of hive light. Queued, so the chitin buffer is finished first. */
        void glow(Vec3 a, Vec3 b, float width, float[] c) {
            Vector3f ra = rel(a), rb = rel(b);
            lit.add(() -> BlightDraw.thread(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), ra, rb, width, c[0], c[1], c[2],
                    0xF000F0, OverlayTexture.NO_OVERLAY));
        }

        /** A cube of hive light at {@code at}, {@code size} across, turned by {@code spin}. Queued. */
        void gem(Vec3 at, float size, float spin, float[] c) {
            Vector3f r = rel(at);
            lit.add(() -> {
                pose.pushPose();
                pose.translate(r.x, r.y, r.z);
                pose.mulPose(new org.joml.Quaternionf().rotationXYZ(spin * 0.7f, spin, spin * 1.3f));
                pose.scale(size, size, size);
                BlightDraw.cube(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), c[0], c[1], c[2], 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            });
        }

        void finish() {
            buffers.endBatch(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
            for (Runnable r : lit) r.run();
            buffers.endBatch(RenderType.eyes(RelicRenderTypes.WHITE));
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        float now = level.getGameTime() + pt;
        Pen pen = new Pen(event.getPoseStack(), com.jams.relicforge.client.ShaderPacks.levelBuffers(), event.getCamera().getPosition(), level);
        Iterator<Strike> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Strike s = it.next();
            float age = now - s.born;
            Entity src = level.getEntity(s.source);
            boolean free = BlightStrikePacket.free(s.kind);
            if (age > s.ticks + 1 || age < -5 || (!free && (src == null || !src.isAlive())) || (s.kind == BlightStrikePacket.TETHER && s.landed)) {
                it.remove();
                continue;
            }
            Entity tgt = s.target >= 0 ? level.getEntity(s.target) : null;
            age = Math.max(0, age);
            switch (s.kind) {
                case BlightStrikePacket.SPEAR -> spear(pen, s, src, tgt, age, pt);
                case BlightStrikePacket.CHARGE -> charge(pen, s, src, age, pt);
                case BlightStrikePacket.BEAM -> beamRings(pen, s, src, age, pt);
                case BlightStrikePacket.TETHER -> tether(pen, s, src, tgt, age, pt);
                case BlightStrikePacket.PULSE -> pulse(pen, s, src, age, pt);
                case BlightStrikePacket.MARK -> mark(pen, s, age);
                case BlightStrikePacket.SPIKE -> spikes(pen, s, age);
                case BlightStrikePacket.WAVE -> wave(pen, s, age);
                case BlightStrikePacket.SWEEP -> sweep(pen, s, src, age, pt);
                case BlightStrikePacket.BLUEPRINT -> blueprint(pen, s, age);
                case BlightStrikePacket.HELIX -> helix(pen, s, age);
                case BlightStrikePacket.RING -> ring(pen, s, age);
                case BlightStrikePacket.LINE -> line(pen, s, age);
                default -> {}
            }
        }
        pen.finish();
    }

    /** Two directions at right angles to {@code axis} (unit). */
    private static Vec3[] across(Vec3 axis) {
        Vec3 ref = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = axis.cross(ref).normalize();
        return new Vec3[]{u, axis.cross(u).normalize()};
    }

    /** A hexagon of bars round {@code centre}, square to {@code axis}, turned by {@code spin}. */
    private static void hex(Pen pen, Vec3 centre, Vec3 axis, double radius, double spin, float width, float[] c) {
        Vec3[] uv = across(axis);
        Vec3 prev = null, first = null;
        for (int i = 0; i <= 6; i++) {
            double a = spin + i * Math.PI / 3;
            Vec3 p = centre.add(uv[0].scale(Math.cos(a) * radius)).add(uv[1].scale(Math.sin(a) * radius));
            if (i == 0) first = p;
            if (prev != null) pen.glow(prev, i == 6 ? first : p, width, c);
            prev = p;
        }
    }

    /** REACH: the limb whips out, barb first, lands, and is drawn back along its threads. */
    private static void spear(Pen pen, Strike s, Entity src, Entity tgt, float age, float pt) {
        Vec3 from = middle(src, pt);
        if (s.end == null || !s.landed) {
            if (tgt != null && tgt.isAlive()) s.end = middle(tgt, pt);
            else if (s.end == null) s.end = s.point;
        }
        float out = Behaviour.REACH_OUT, back = Behaviour.REACH_BACK;
        float f;
        if (age < out) f = 1 - (1 - age / out) * (1 - age / out);
        else {
            if (!s.landed) {
                s.landed = true;
                WorldFx.flash(s.end, 1.1f, brighter(s.colour, 0.5f), 5);
                burst(pen.level, s.end, s.colour, 6, 0.15);
            }
            float t = Mth.clamp((age - out - 1) / back, 0, 1);
            f = 1 - t * t;
        }
        Vec3 d = s.end.subtract(from);
        double len = d.length();
        if (len < 0.3 || f <= 0.01) return;
        Vec3 axis = d.scale(1 / len);
        Vec3[] uv = across(axis);
        double reach = len * f;
        int segs = Math.max(3, (int) (reach / 0.42));
        float[] c = rgb(s.colour);
        // A whip: it snakes on the way out and straightens as it lands.
        double whip = age < out ? (1 - age / out) * 0.35 : 0.04;
        Vec3 prev = from;
        for (int i = 1; i <= segs; i++) {
            double k = i / (double) segs;
            double wave = Math.sin(k * Math.PI * 2.2 - age * 1.7) * whip * Math.sin(k * Math.PI);
            Vec3 p = from.add(axis.scale(reach * k)).add(uv[0].scale(wave)).add(uv[1].scale(wave * 0.5));
            float w = (float) Mth.lerp(k, 0.2, 0.09);
            pen.chitin(prev, p, w);
            if (i % 2 == 0) pen.chitin(p.subtract(axis.scale(0.06)), p.add(axis.scale(0.06)), w * 1.7f); // a joint
            pen.glow(prev, p, w * 0.35f, c);
            prev = p;
        }
        // The barb: a long chitin spike with a lit point.
        Vec3 tip = prev.add(axis.scale(0.55));
        pen.chitin(prev, tip, 0.14f);
        pen.chitin(prev.add(uv[0].scale(0.16)), prev.add(axis.scale(0.3)), 0.05f);
        pen.chitin(prev.subtract(uv[0].scale(0.16)), prev.add(axis.scale(0.3)), 0.05f);
        pen.gem(tip, 0.1f, age * 0.5f, new float[]{Mth.lerp(0.5f, c[0], 1), Mth.lerp(0.5f, c[1], 1), Mth.lerp(0.5f, c[2], 1)});
    }

    /** CORE, the tell: the core swells and hex rings close in on it; once the aim locks, a sight line shows where. */
    private static void charge(Pen pen, Strike s, Entity src, float age, float pt) {
        Vec3 at = core(src, pt);
        float t = Mth.clamp(age / s.ticks, 0, 1);
        float[] c = rgb(s.colour);
        float[] hot = {Mth.lerp(t, c[0], 1), Mth.lerp(t, c[1], 1), Mth.lerp(t, c[2], 1)};
        boolean aim = !Double.isNaN(s.point.x);
        float flicker = 0.85f + 0.15f * Mth.sin(age * 2.5f);
        if (!aim) {
            pen.gem(at, (0.15f + 0.3f * t) * flicker, age * 0.4f, hot);
            pen.gem(at, (0.1f + 0.2f * t) * flicker, -age * 0.6f, new float[]{1, 1, 1});
            for (int i = 0; i < 3; i++) {
                double phase = (t + i / 3.0) % 1.0;
                double r = Mth.lerp(phase, 1.6, 0.25);
                Vec3 axis = i == 0 ? new Vec3(0, 1, 0) : i == 1 ? new Vec3(1, 0.3, 0).normalize() : new Vec3(0, 0.3, 1).normalize();
                hex(pen, at, axis, r * src.getBbWidth(), age * 0.15 * (i + 1), 0.035f, c);
            }
            // Threads of light drawn in from the creature's edges.
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3 + age * 0.1;
                double r = (1.4 - t) * src.getBbWidth() + 0.3;
                Vec3 p = at.add(Math.cos(a) * r, Math.sin(a * 2) * 0.4, Math.sin(a) * r);
                pen.glow(p, p.lerp(at, 0.4), 0.025f, c);
            }
        } else {
            // Locked: the core at full size and a thin sight line to where the beam will go.
            pen.gem(at, 0.45f * flicker, age * 0.8f, hot);
            pen.gem(at, 0.3f * flicker, -age, new float[]{1, 1, 1});
            float w = 0.02f + 0.03f * t;
            if (((int) (age * 3)) % 2 == 0 || t > 0.6f) pen.glow(at, s.point, w, c);
            Vec3 axis = s.point.subtract(at).normalize();
            hex(pen, s.point.subtract(axis.scale(0.1)), axis, 0.5 - 0.3 * t, age * 0.3, 0.03f, c);
        }
    }

    /**
     * A Hive Lord's pulse, the tell: the ground it will hit is outlined in a hex of light that flickers faster as it
     * comes, and a filled ring creeps out from under it to the edge; spines of chitin push up round the rim.
     */
    private static void pulse(Pen pen, Strike s, Entity src, float age, float pt) {
        Vec3 at = src.getPosition(pt).add(0, 0.08, 0);
        float t = Mth.clamp(age / s.ticks, 0, 1);
        float[] c = rgb(s.colour);
        double r = com.jams.relicforge.core.blight.HiveLord.PULSE_RADIUS + src.getBbWidth() * 0.5;
        Vec3 up = new Vec3(0, 1, 0);
        boolean on = t > 0.75f ? ((int) (age * 4)) % 2 == 0 : ((int) (age * 1.5)) % 2 == 0 || t < 0.3f;
        if (on) hex(pen, at, up, r, 0, 0.06f, c);
        // The creeping fill: rings of hex out to where it has reached.
        double reach = r * t;
        for (double k = 0.6; k < reach; k += 0.9) hex(pen, at, up, k, k * 0.2, 0.03f, c);
        // Spines push up round the rim as it comes.
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + 0.26;
            Vec3 base = at.add(Math.cos(a) * r, -0.1, Math.sin(a) * r);
            pen.chitin(base, base.add(Math.cos(a) * -0.15, 0.2 + 0.6 * t, Math.sin(a) * -0.15), 0.09f);
        }
    }

    /**
     * A Sovereign's or Warden's tell: the ground it will strike outlined in a hex of light, nested hexes closing in
     * on the middle as it comes, flickering faster at the end.
     */
    private static void mark(Pen pen, Strike s, float age) {
        Vec3 at = s.point.add(0, 0.08, 0);
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        float[] c = rgb(s.colour);
        Vec3 up = new Vec3(0, 1, 0);
        boolean on = t > 0.7f ? ((int) (age * 4)) % 2 == 0 : true;
        if (on) hex(pen, at, up, s.size, 0, 0.07f, c);
        for (int i = 1; i <= 3; i++) {
            double k = s.size * (1 - ((t + i / 3.0) % 1.0));
            hex(pen, at, up, Math.max(0.2, k), k * 0.3, 0.035f, c);
        }
    }

    /** Spines of chitin burst up where it struck, lit at the tips, then sink. */
    private static void spikes(Pen pen, Strike s, float age) {
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        float rise = t < 0.2f ? t / 0.2f : 1 - (t - 0.2f) / 0.8f;
        float[] c = rgb(s.colour);
        int n = 6 + (int) (s.size * 3);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + (i % 2) * 0.3;
            double r = s.size * (i % 3 == 0 ? 0.3 : 0.8);
            Vec3 base = s.point.add(Math.cos(a) * r, -0.3, Math.sin(a) * r);
            double h = (0.8 + s.size * 0.5 + (i % 2) * 0.6) * rise;
            Vec3 tip = base.add(Math.cos(a) * 0.3 * h, h, Math.sin(a) * 0.3 * h);
            pen.chitin(base, tip, 0.18f);
            pen.glow(tip.lerp(base, 0.25), tip, 0.08f, c);
        }
    }

    /** The Earthshaker's ring: a hex of light running out across the ground, spines thrown up along its front. */
    private static void wave(Pen pen, Strike s, float age) {
        double r = age * s.size;
        passes(s, s.point, r, Math.max(1.5, s.size * 2), 0.3f);
        float[] c = rgb(s.colour);
        Vec3 at = s.point.add(0, 0.1, 0);
        Vec3 up = new Vec3(0, 1, 0);
        hex(pen, at, up, r, 0, 0.12f, c);
        hex(pen, at.add(0, 0.25, 0), up, Math.max(0.1, r - 0.4), 0, 0.05f, c);
        int n = Math.max(12, (int) (r * 2));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            Vec3 base = at.add(Math.cos(a) * r, -0.2, Math.sin(a) * r);
            pen.chitin(base, base.add(Math.cos(a) * 0.2, 0.5 + (i % 2) * 0.3, Math.sin(a) * 0.2), 0.14f);
        }
    }

    /** A sweep's tell: the fan of ground in front of it lit in spokes and arcs, filling as it comes. */
    private static void sweep(Pen pen, Strike s, Entity src, float age, float pt) {
        Vec3 from = src.getPosition(pt).add(0, 0.1, 0);
        Vec3 dir = s.point.subtract(from).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        float[] c = rgb(s.colour);
        double half = Math.toRadians(com.jams.relicforge.core.blight.Sovereign.SWEEP_ARC / 2);
        double base = Math.atan2(dir.z, dir.x);
        int spokes = 7;
        for (int i = 0; i < spokes; i++) {
            double a = base - half + 2 * half * i / (spokes - 1);
            pen.glow(from, from.add(Math.cos(a) * s.size, 0, Math.sin(a) * s.size), 0.05f, c);
        }
        for (double k = 1; k <= 3; k++) {
            double rr = s.size * (k / 3) * (k == 3 ? 1 : t);
            Vec3 prev = null;
            for (int i = 0; i <= 12; i++) {
                double a = base - half + 2 * half * i / 12;
                Vec3 p = from.add(Math.cos(a) * rr, 0, Math.sin(a) * rr);
                if (prev != null) pen.glow(prev, p, k == 3 ? 0.08f : 0.04f, c);
                prev = p;
            }
        }
    }

    /** Shakes the screen once as a ring's front at radius {@code r} runs under the local player (within {@code band}). */
    private static void passes(Strike s, Vec3 centre, double r, double band, float power) {
        if (s.shook) return;
        var player = Minecraft.getInstance().player;
        if (player == null || Math.abs(player.getY() - centre.y) > 6) return;
        double d = Math.hypot(player.getX() - centre.x, player.getZ() - centre.z);
        if (Math.abs(d - r) > band) return;
        s.shook = true;
        ScreenFx.shake(power, 8);
    }

    /**
     * A ring with nothing behind it (a Hive's Pulse, its countdown, a mortar's burst): a circle of hive light from its
     * starting radius outward, flat on the apron and then riding the ground, chitin spines along a running front.
     */
    private static void ring(Pen pen, Strike s, float age) {
        double r = s.far.x + age * s.size, flat = s.far.y;
        float width = (float) Math.max(0.04, s.far.z);
        if (r < 0.2) return;
        boolean moving = s.size > 0;
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        // A still ring (a countdown beat) thins away; a running one holds until it's gone.
        float w = moving ? width : width * (1 - t * 0.8f);
        float[] c = rgb(moving ? s.colour : brighter(s.colour, 0.3f * (1 - t)));
        int n = Mth.clamp((int) (r * Math.PI * 2 / 1.1), 24, 300);
        Vec3 prev = null, first = null;
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n;
            double x = s.point.x + Math.cos(a) * r, z = s.point.z + Math.sin(a) * r;
            double y = flat <= 0 || r <= flat ? s.point.y
                    : pen.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) + 0.15;
            Vec3 p = i == n ? first : new Vec3(x, y, z);
            if (i == 0) first = p;
            if (prev != null) pen.glow(prev, p, w, c);
            if (moving && i % 2 == 0 && i < n) pen.chitin(p.add(0, -0.2, 0), p.add(Math.cos(a) * 0.2, 0.45 + (i % 4) * 0.1, Math.sin(a) * 0.2), 0.13f);
            prev = p;
        }
        if (moving) passes(s, s.point, r, Math.max(1.2, s.size * 1.5), 0.35f);
    }

    /** A thread of light with nothing behind it (a Crucible's beam, a Mast's membrane, a Mender at its valve). */
    private static void line(Pen pen, Strike s, float age) {
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        float w = s.size * (t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f * 0.8f);
        if (w <= 0.005f) return;
        pen.glow(s.point, s.far, w, rgb(s.colour));
        if (s.size >= 0.1f) pen.glow(s.point, s.far, w * 0.35f, new float[]{1, 1, 1}); // a hot core on the thick ones
    }

    /**
     * A Hegemon's Blueprint: the wireframe of what it's about to build, lit edge by edge with a rung every block up, flickering
     * faster as it comes; at the end the edges thicken as it fills in.
     */
    private static void blueprint(Pen pen, Strike s, float age) {
        int w = s.target & 255, h = (s.target >> 8) & 255, d = (s.target >> 16) & 255;
        if (w == 0 || h == 0 || d == 0) return;
        float t = Mth.clamp(age / Math.max(1, s.ticks), 0, 1);
        if (t > 0.6f && ((int) (age * (t > 0.85f ? 5 : 2))) % 2 == 1) return;
        float[] c = rgb(t > 0.85f ? brighter(s.colour, 0.5f) : s.colour);
        float width = t > 0.85f ? 0.07f : 0.035f;
        Vec3 lo = s.point.add(-0.02, 0.02, -0.02);
        double x1 = w + 0.04, y1 = h, z1 = d + 0.04;
        Vec3[] k = new Vec3[8];
        for (int i = 0; i < 8; i++) k[i] = lo.add((i & 1) == 0 ? 0 : x1, (i & 2) == 0 ? 0 : y1, (i & 4) == 0 ? 0 : z1);
        int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        // The edges draw themselves in over the first third.
        double drawn = Math.min(1, t * 3);
        for (int[] e : edges) pen.glow(k[e[0]], k[e[0]].lerp(k[e[1]], drawn), width, c);
        for (int y = 1; y < h; y++) {
            if (y > h * drawn) break;
            Vec3 a = lo.add(0, y, 0);
            pen.glow(a, a.add(x1, 0, 0), width * 0.6f, c);
            pen.glow(a.add(x1, 0, 0), a.add(x1, 0, z1), width * 0.6f, c);
            pen.glow(a.add(x1, 0, z1), a.add(0, 0, z1), width * 0.6f, c);
            pen.glow(a.add(0, 0, z1), a, width * 0.6f, c);
        }
    }

    /**
     * A Hegemon's Helix (a double strand of chitin and light round the hall, tightening inward on the beat, with a gap
     * travelling round, beads running the way it goes) or an Orrery ring (a band of light at a fixed radius whose gap
     * turns; the three rings' gaps line up on the chord).
     */
    private static void helix(Pen pen, Strike s, float age) {
        int mode = (s.target >> 10) & 3;
        double start = Math.toRadians(s.target & 511);
        int sign = ((s.target >> 9) & 1) == 1 ? 1 : -1;
        float[] c = rgb(s.colour);
        Vec3 o = s.point;
        double r, gap, width;
        if (mode == 0) {
            // It steps in on the beat, quickly, so the step reads.
            int beat = com.jams.relicforge.core.blight.hegemon.HegemonMoves.BEAT;
            double into = age % beat;
            double from = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.helixRadius(s.size, age - into - 1);
            double to = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.helixRadius(s.size, age);
            r = Mth.lerp(Math.min(1, into / 3), from, to);
            gap = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.helixGap(start, sign, age);
            width = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.HELIX_GAP;
        } else {
            r = s.size;
            gap = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.orreryGap(mode - 1, start, age);
            width = com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.ORRERY_GAP;
        }
        if (r < 0.5) return;
        int n = Math.max(48, Math.min(360, (int) (r * Math.PI * 2 / 0.9)));
        for (int strand = 0; strand < 2; strand++) {
            Vec3 prev = null;
            for (int i = 0; i <= n; i++) {
                double a = i * Math.PI * 2 / n;
                if (com.jams.relicforge.core.blight.hegemon.HegemonSetPiece.inGap(a, gap, width)) {
                    prev = null;
                    continue;
                }
                double y = mode == 0 ? 1.1 + 0.85 * Math.sin(a * 10 + age * 0.3 + strand * Math.PI) : 0.25 + strand * 0.9;
                Vec3 p = o.add(Math.cos(a) * r, y, Math.sin(a) * r);
                if (prev != null) {
                    if (mode == 0) pen.chitin(prev, p, 0.16f);
                    pen.glow(prev, p, mode == 0 ? 0.05f : 0.07f, c);
                }
                prev = p;
            }
        }
        // The gap's edges stand up as lit posts, so it reads from across the hall.
        for (int side = -1; side <= 1; side += 2) {
            double a = gap + side * width / 2;
            Vec3 b = o.add(Math.cos(a) * r, 0, Math.sin(a) * r);
            pen.glow(b, b.add(0, 2.4, 0), 0.08f, new float[]{Mth.lerp(0.5f, c[0], 1), Mth.lerp(0.5f, c[1], 1), Mth.lerp(0.5f, c[2], 1)});
        }
        // Beads of light running round the way the gap travels (the strand that's about to close).
        if (mode == 0) {
            for (int j = 0; j < 10; j++) {
                double a = gap + sign * (width / 2 + ((age * 0.02 + j / 10.0) % 1.0) * (Math.PI * 2 - width));
                pen.gem(o.add(Math.cos(a) * r, 1.1, Math.sin(a) * r), 0.14f, age * 0.4f, c);
            }
        }
    }

    /** CORE, the shot: hex rings run from the core down the beam (the beam itself is {@link WorldFx#beam}). */
    private static void beamRings(Pen pen, Strike s, Entity src, float age, float pt) {
        Vec3 from = core(src, pt);
        Vec3 d = s.point.subtract(from);
        double len = d.length();
        if (len < 0.5) return;
        Vec3 axis = d.scale(1 / len);
        float t = age / s.ticks;
        float[] c = rgb(s.colour);
        for (int i = 0; i < 4; i++) {
            double k = (t * 1.6 + i / 4.0) % 1.0;
            hex(pen, from.add(axis.scale(len * k)), axis, 0.45 * (1 - t * 0.7), age * 0.4 + i, 0.05f * (1 - t), c);
        }
    }

    /** TETHER: three threads fly out, hook in, then hold taut while beads of light run back up them. */
    private static void tether(Pen pen, Strike s, Entity src, Entity tgt, float age, float pt) {
        if (tgt == null || !tgt.isAlive()) {
            s.landed = true;
            return;
        }
        Vec3 from = middle(src, pt), to = middle(tgt, pt);
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 0.3) return;
        Vec3 axis = d.scale(1 / len);
        Vec3[] uv = across(axis);
        float shot = Behaviour.TETHER_SHOT;
        double f = age < shot ? age / shot : 1;
        float[] c = rgb(s.colour);
        double hook = Math.max(0.25, tgt.getBbWidth() * 0.55);
        for (int k = 0; k < 3; k++) {
            double a = k * Math.PI * 2 / 3 + 0.4;
            Vec3 off = uv[0].scale(Math.cos(a)).add(uv[1].scale(Math.sin(a)));
            Vec3 start = from.add(off.scale(src.getBbWidth() * 0.35));
            Vec3 end = to.add(off.scale(hook));
            Vec3 tip = start.lerp(end, f);
            // Slack on the way out, taut and quivering once hooked.
            double sag = age < shot ? 0.3 * (1 - f) : 0.03 * Math.sin(age * 3 + k);
            int n = Math.max(4, (int) (start.distanceTo(tip) / 0.6));
            Vec3 prev = start;
            for (int i = 1; i <= n; i++) {
                double q = i / (double) n;
                Vec3 p = start.lerp(tip, q).add(0, -Math.sin(q * Math.PI) * sag * len * 0.2, 0);
                pen.chitin(prev, p, 0.045f);
                pen.glow(prev, p, 0.018f, c);
                prev = p;
            }
            // The hook: two barbs splayed back from the tip.
            pen.chitin(tip, tip.subtract(axis.scale(0.25)).add(off.scale(0.15)), 0.04f);
            pen.chitin(tip, tip.subtract(axis.scale(0.22)).subtract(off.scale(0.1)), 0.04f);
            if (age >= shot) {
                // Beads of light running from you back to it: it is reeling you in.
                for (int b = 0; b < 2; b++) {
                    double q = 1 - ((age - shot) * 0.12 + b * 0.5 + k * 0.17) % 1.0;
                    pen.gem(start.lerp(end, q), 0.07f, age * 0.5f, c);
                }
            }
        }
        if (age >= shot) hex(pen, to, new Vec3(0, 1, 0), hook + 0.1, age * 0.2, 0.03f, c);
    }
}
