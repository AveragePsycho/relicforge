package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.client.vfx.WorldFx;
import com.jams.relicforge.network.BossTellPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How a Department Head's tells look (polish package 11): the shapes {@link BossTellPacket} names, drawn as glowing
 * geometry on the floor and in the air rather than as particles, so a warning reads with Particles on Minimal and costs
 * the server one packet. Every shape animates itself from its age: it fills in as the move comes, and flickers faster
 * in its last quarter (the moment to get out). A shape goes when its time is up, when its source dies, or when the
 * server sends its slot again (replaced, or taken away with 0 ticks). Landings shake the screen through {@link ScreenFx}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BossTells {
    private BossTells() {}

    private static final int MAX = 256;
    /** Every shape showing, by its source and slot. */
    private static final Map<Long, Tell> ACTIVE = new LinkedHashMap<>();

    private static final class Tell {
        final BossTellPacket p;
        final long born;
        /** A ball's last place, so it glides between the server's updates. */
        Vec3 was;
        /** A card's place and whether it has stopped against a block. */
        Vec3 card;
        int cardAge;
        boolean stopped;

        Tell(BossTellPacket p, long born) {
            this.p = p;
            this.born = born;
        }
    }

    private static long key(int source, int slot) {
        return ((long) source << 32) ^ (slot & 0xFFFFFFFFL);
    }

    public static void play(BossTellPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (p.kind() == BossTellPacket.IMPACT) {
            impact(p);
            return;
        }
        long k = key(p.source(), p.slot());
        Tell old = ACTIVE.remove(k);
        if (p.ticks() <= 0) return;
        Tell t = new Tell(p, level.getGameTime());
        if (p.kind() == BossTellPacket.BALL) {
            t.was = old != null && old.p.kind() == BossTellPacket.BALL ? old.p.a() : p.a();
        }
        if (p.kind() == BossTellPacket.CARD) t.card = p.a();
        if (ACTIVE.size() >= MAX) {
            Iterator<Long> it = ACTIVE.keySet().iterator();
            it.next();
            it.remove();
        }
        ACTIVE.put(k, t);
    }

    /** A blow lands: a ring out across the floor, a flash, and a shake for whoever stands near. */
    private static void impact(BossTellPacket p) {
        Vec3 at = p.a();
        float r = Math.max(1, p.size());
        WorldFx.shockwave(at.add(0, 0.06, 0), r, p.colour(), 14);
        WorldFx.shockwave(at.add(0, 0.1, 0), r * 0.55f, brighter(p.colour(), 0.4f), 9);
        WorldFx.groundGlow(at.add(0, 0.05, 0), r * 0.8f, p.colour(), 18);
        WorldFx.flash(at.add(0, 0.6, 0), Math.min(4, 1 + r * 0.4f), brighter(p.colour(), 0.5f), 7);
        if (p.arg() > 0) ScreenFx.impact(at, p.colour(), Math.min(1, p.arg()), r * 2.5 + 10);
    }

    /** One tick of each card: on along its line, stopped by the first block. */
    private static void tickCard(ClientLevel level, Tell t, long now) {
        while (t.cardAge < now - t.born && !t.stopped) {
            t.cardAge++;
            Vec3 next = t.card.add(t.p.b());
            BlockPos at = BlockPos.containing(next);
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) t.stopped = true;
            else t.card = next;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    // --- drawing ----------------------------------------------------------------------------------

    /** Glowing quads relative to the camera (additive, full bright: they read in the Backrooms' dark). */
    private static final class Pen {
        final Matrix4f pose;
        final VertexConsumer vc;
        final Vec3 cam;
        final Vector3f left, up;

        Pen(Matrix4f pose, VertexConsumer vc, Camera camera) {
            this.pose = pose;
            this.vc = vc;
            this.cam = camera.getPosition();
            this.left = camera.getLeftVector();
            this.up = camera.getUpVector();
        }

        void v(Vec3 p, int rgb, float alpha) {
            int a = Mth.clamp((int) (alpha * 255), 0, 255);
            vc.vertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
                    .color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, a).uv(0.5f, 0.5f).uv2(LightTexture.FULL_BRIGHT).endVertex();
        }

        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
            v(a, rgb, alpha);
            v(b, rgb, alpha);
            v(c, rgb, alpha);
            v(d, rgb, alpha);
        }

        /** A flat strip on the floor from a to b, {@code w} wide. */
        void floorLine(Vec3 a, Vec3 b, float w, int rgb, float alpha) {
            Vec3 d = b.subtract(a);
            double len = Math.sqrt(d.x * d.x + d.z * d.z);
            if (len < 1e-4) return;
            Vec3 s = new Vec3(-d.z / len * w / 2, 0, d.x / len * w / 2);
            quad(a.subtract(s), a.add(s), b.add(s), b.subtract(s), rgb, alpha);
        }

        /** A bar in the air from a to b, {@code w} wide, turned to face the camera. */
        void bar(Vec3 a, Vec3 b, float w, int rgb, float alpha) {
            Vec3 d = b.subtract(a);
            if (d.lengthSqr() < 1e-8) return;
            Vec3 side = a.add(b).scale(0.5).subtract(cam).cross(d);
            if (side.lengthSqr() < 1e-8) side = new Vec3(0, 1, 0).cross(d);
            if (side.lengthSqr() < 1e-8) side = new Vec3(1, 0, 0);
            side = side.normalize().scale(w / 2);
            quad(a.subtract(side), a.add(side), b.add(side), b.subtract(side), rgb, alpha);
        }

        /** A ring lying on the floor, {@code w} wide, from angle a0 to a1 (radians). */
        void arc(Vec3 c, double r, double a0, double a1, float w, int rgb, float alpha) {
            int n = Math.max(6, (int) (Math.abs(a1 - a0) * Math.max(1, r) * 2.5));
            double in = Math.max(0, r - w / 2), out = r + w / 2;
            for (int i = 0; i < n; i++) {
                double u = a0 + (a1 - a0) * i / n, v = a0 + (a1 - a0) * (i + 1) / n;
                quad(c.add(Math.cos(u) * in, 0, Math.sin(u) * in), c.add(Math.cos(u) * out, 0, Math.sin(u) * out),
                        c.add(Math.cos(v) * out, 0, Math.sin(v) * out), c.add(Math.cos(v) * in, 0, Math.sin(v) * in), rgb, alpha);
            }
        }

        void ring(Vec3 c, double r, float w, int rgb, float alpha) {
            arc(c, r, 0, Math.PI * 2, w, rgb, alpha);
        }

        /** A filled disc (or a slice of one) on the floor. */
        void disc(Vec3 c, double r, double a0, double a1, int rgb, float alpha) {
            int n = Math.max(6, (int) (Math.abs(a1 - a0) * Math.max(1, r) * 1.5));
            for (int i = 0; i < n; i++) {
                double u = a0 + (a1 - a0) * i / n, v = a0 + (a1 - a0) * (i + 1) / n;
                quad(c, c, c.add(Math.cos(u) * r, 0, Math.sin(u) * r), c.add(Math.cos(v) * r, 0, Math.sin(v) * r), rgb, alpha);
            }
        }

        /** A ring of radius r facing the camera, {@code w} wide. */
        void circle(Vec3 c, double r, float w, int rgb, float alpha) {
            int n = Math.max(12, (int) (r * 8));
            Vec3 l = new Vec3(left.x(), left.y(), left.z()), u = new Vec3(up.x(), up.y(), up.z());
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                Vec3 d0 = l.scale(Math.cos(a0)).add(u.scale(Math.sin(a0))), d1 = l.scale(Math.cos(a1)).add(u.scale(Math.sin(a1)));
                double in = Math.max(0, r - w / 2), out = r + w / 2;
                quad(c.add(d0.scale(in)), c.add(d0.scale(out)), c.add(d1.scale(out)), c.add(d1.scale(in)), rgb, alpha);
            }
        }

        /** A camera-facing square of half-size r, turned by {@code spin} (radians) about the view. */
        void billboard(Vec3 c, float r, float spin, int rgb, float alpha) {
            float cs = Mth.cos(spin) * r, sn = Mth.sin(spin) * r;
            Vec3 l = new Vec3(left.x() * cs + up.x() * sn, left.y() * cs + up.y() * sn, left.z() * cs + up.z() * sn);
            Vec3 u = new Vec3(up.x() * cs - left.x() * sn, up.y() * cs - left.y() * sn, up.z() * cs - left.z() * sn);
            quad(c.add(l).subtract(u), c.subtract(l).subtract(u), c.subtract(l).add(u), c.add(l).add(u), rgb, alpha);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        long tick = level.getGameTime();
        float now = tick + pt;
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
        Pen pen = new Pen(event.getPoseStack().last().pose(), buffers.getBuffer(type), event.getCamera());
        Iterator<Tell> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Tell t = it.next();
            BossTellPacket p = t.p;
            float age = now - t.born;
            Entity src = p.source() >= 0 ? level.getEntity(p.source()) : null;
            boolean sourceGone = p.source() >= 0 && (src == null || !src.isAlive());
            if (age > p.ticks() + 1 || age < -5 || sourceGone) {
                it.remove();
                continue;
            }
            age = Math.max(0, age);
            float f = Mth.clamp(age / Math.max(1, p.ticks()), 0, 1);
            Entity tgt = p.target() >= 0 ? level.getEntity(p.target()) : null;
            switch (p.kind()) {
                case BossTellPacket.RING -> ring(pen, p, tgt, age, f, pt);
                case BossTellPacket.CONE -> cone(pen, p, src, tgt, age, f, pt);
                case BossTellPacket.LANE -> lane(pen, p, age, f);
                case BossTellPacket.BOX -> box(pen, p, age, f);
                case BossTellPacket.WALL -> wall(pen, p, age, f);
                case BossTellPacket.DOOR -> door(pen, p, age, f);
                case BossTellPacket.MARK -> {
                    if (tgt == null || !tgt.isAlive()) it.remove();
                    else mark(pen, p, tgt, age, f, pt);
                }
                case BossTellPacket.SHAPE -> shape(pen, p, src, age, f, pt);
                case BossTellPacket.TETHER -> {
                    if (tgt == null || !tgt.isAlive() || src == null) it.remove();
                    else tether(pen, p, src, tgt, age, pt);
                }
                case BossTellPacket.ARM -> arm(pen, p, src, age, pt);
                case BossTellPacket.BALL -> ball(pen, t, age);
                case BossTellPacket.CARD -> {
                    tickCard(level, t, tick);
                    if (t.stopped) it.remove();
                    else card(pen, t, age, pt);
                }
                case BossTellPacket.AURA -> aura(pen, p, src, age, f, pt);
                case BossTellPacket.DROP -> drop(pen, p, age, f);
                case BossTellPacket.BEAM -> beam(pen, p, src, tgt, age, f, pt);
                case BossTellPacket.CLOSE -> close(pen, p, tgt, age, f, pt);
                default -> {}
            }
        }
        buffers.endBatch(type);
    }

    // --- the shapes -------------------------------------------------------------------------------

    /** How bright a warning is now: it comes up as the move comes, and in its last quarter it flickers, faster to the end. */
    private static float pulse(float age, float f) {
        if (f < 0.75f) return 0.55f + 0.35f * f / 0.75f + 0.1f * Mth.sin(age * 0.6f);
        float rate = 1.2f + 3f * (f - 0.75f) / 0.25f;
        return Mth.sin(age * rate) > -0.2f ? 1f : 0.25f;
    }

    /** Its colour, whitening as the move comes. */
    private static int hot(int c, float f) {
        return brighter(c, Math.max(0, f - 0.6f) * 1.2f);
    }

    private static void ring(Pen pen, BossTellPacket p, Entity follow, float age, float f, float pt) {
        Vec3 c = follow != null && follow.isAlive() ? follow.getPosition(pt) : p.a();
        // Following something up in the air (a knot on its track), the ring stays on the floor below it.
        if (p.arg() == 1 && follow != null) c = new Vec3(c.x, p.a().y, c.z);
        c = c.add(0, 0.06, 0);
        double r = Math.max(0.5, p.size());
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        pen.disc(c, r, 0, Math.PI * 2, p.colour(), 0.06f + 0.16f * f);
        pen.ring(c, r, 0.14f, col, 0.85f * k);
        // A ring closing in from the rim, over and over, quicker as it comes: when it's about to land.
        double speed = 0.6 + 1.6 * f;
        for (int i = 0; i < 2; i++) {
            double ph = (age * 0.05 * speed + i * 0.5) % 1.0;
            pen.ring(c, r * (1 - ph), 0.06f, col, 0.5f * (float) ph * k);
        }
    }

    private static void cone(Pen pen, BossTellPacket p, Entity src, Entity follow, float age, float f, float pt) {
        Vec3 from = src != null ? src.getPosition(pt) : p.a();
        if (src == null && follow != null) from = p.a();
        Vec3 dir = follow != null && follow.isAlive() && src != null ? follow.getPosition(pt).subtract(from) : p.b().subtract(p.a());
        dir = new Vec3(dir.x, 0, dir.z);
        if (dir.lengthSqr() < 1e-6) return;
        double base = Math.atan2(dir.z, dir.x), half = Math.toRadians(Math.max(2, p.arg()));
        Vec3 c = new Vec3(from.x, (src != null ? from.y : p.a().y) + 0.06, from.z);
        double reach = p.size();
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        pen.disc(c, reach, base - half, base + half, p.colour(), 0.05f + 0.14f * f);
        pen.disc(c, reach * f, base - half, base + half, p.colour(), 0.12f);
        for (int s = -1; s <= 1; s += 2) {
            double a = base + half * s;
            pen.floorLine(c, c.add(Math.cos(a) * reach, 0, Math.sin(a) * reach), 0.12f, col, 0.85f * k);
        }
        pen.arc(c, reach, base - half, base + half, 0.14f, col, 0.85f * k);
    }

    private static void lane(Pen pen, BossTellPacket p, float age, float f) {
        Vec3 a = p.a().add(0, 0.06, 0), b = p.b().add(0, 0.06, 0);
        Vec3 d = b.subtract(a);
        double len = Math.sqrt(d.x * d.x + d.z * d.z);
        if (len < 1e-3) return;
        Vec3 side = new Vec3(-d.z / len, 0, d.x / len).scale(p.size());
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        pen.floorLine(a, b, p.size() * 2, p.colour(), 0.05f + 0.1f * f);
        pen.floorLine(a, a.lerp(b, f), p.size() * 2, p.colour(), 0.14f);
        pen.floorLine(a.add(side), b.add(side), 0.12f, col, 0.85f * k);
        pen.floorLine(a.subtract(side), b.subtract(side), 0.12f, col, 0.85f * k);
        pen.floorLine(b.add(side), b.subtract(side), 0.12f, col, 0.85f * k);
        // Chevrons running down it the way it comes.
        Vec3 along = new Vec3(d.x / len, 0, d.z / len);
        double step = 1.6, shift = (age * 0.12) % step;
        for (double s = shift; s < len - 0.5; s += step) {
            Vec3 m = a.add(along.scale(s));
            Vec3 tip = m.add(along.scale(0.5));
            pen.floorLine(m.add(side.scale(0.6)), tip, 0.08f, col, 0.45f * k);
            pen.floorLine(m.subtract(side.scale(0.6)), tip, 0.08f, col, 0.45f * k);
        }
    }

    private static void box(Pen pen, BossTellPacket p, float age, float f) {
        double x0 = Math.min(p.a().x, p.b().x), x1 = Math.max(p.a().x, p.b().x) + 1;
        double z0 = Math.min(p.a().z, p.b().z), z1 = Math.max(p.a().z, p.b().z) + 1;
        double y = p.a().y + 0.06;
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        Vec3 c00 = new Vec3(x0, y, z0), c10 = new Vec3(x1, y, z0), c11 = new Vec3(x1, y, z1), c01 = new Vec3(x0, y, z1);
        pen.quad(c00, c01, c11, c10, p.colour(), 0.05f + 0.12f * f);
        pen.floorLine(c00, c10, 0.16f, col, 0.9f * k);
        pen.floorLine(c10, c11, 0.16f, col, 0.9f * k);
        pen.floorLine(c11, c01, 0.16f, col, 0.9f * k);
        pen.floorLine(c01, c00, 0.16f, col, 0.9f * k);
        // Hazard stripes, crawling.
        double w = x1 - x0, h = z1 - z0, shift = (age * 0.05) % 1.0;
        for (double s = -h + shift; s < w; s += 1.0) {
            double ax = x0 + Math.max(0, s), az = z0 + Math.max(0, -s);
            double run = Math.min(x1 - ax, z1 - az);
            if (run <= 0) continue;
            pen.floorLine(new Vec3(ax, y + 0.01, az), new Vec3(ax + run, y + 0.01, az + run), 0.3f, col, 0.3f * k);
        }
    }

    private static void wall(Pen pen, BossTellPacket p, float age, float f) {
        Vec3 a = p.a(), b = p.b();
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        double h = Math.max(0.3, p.size() * (0.15 + 0.85 * f));
        Vec3 up = new Vec3(0, h, 0);
        pen.quad(a, b, b.add(up), a.add(up), p.colour(), 0.08f + 0.12f * f);
        pen.bar(a.add(up), b.add(up), 0.08f, col, 0.85f * k);
        pen.floorLine(a.add(0, 0.06, 0), b.add(0, 0.06, 0), 0.9f, p.colour(), 0.2f * k);
    }

    private static void door(Pen pen, BossTellPacket p, float age, float f) {
        Vec3 c = p.a();
        Vec3 in = new Vec3(p.b().x, 0, p.b().z);
        if (in.lengthSqr() < 1e-6) in = new Vec3(0, 0, 1);
        in = in.normalize();
        Vec3 side = new Vec3(-in.z, 0, in.x).scale(0.6);
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        Vec3 lo = c.subtract(in.scale(0.45)), up = new Vec3(0, 2.2, 0);
        pen.quad(lo.subtract(side), lo.add(side), lo.add(side).add(up), lo.subtract(side).add(up), p.colour(), (0.15f + 0.25f * f) * k);
        pen.bar(lo.subtract(side), lo.subtract(side).add(up), 0.1f, col, 0.9f * k);
        pen.bar(lo.add(side), lo.add(side).add(up), 0.1f, col, 0.9f * k);
        pen.bar(lo.subtract(side).add(up), lo.add(side).add(up), 0.1f, col, 0.9f * k);
        double base = Math.atan2(in.z, in.x);
        pen.disc(c.add(0, 0.06, 0), 1.2 + 0.6 * f, base - Math.PI / 2, base + Math.PI / 2, p.colour(), 0.12f * k);
    }

    private static void mark(Pen pen, BossTellPacket p, Entity on, float age, float f, float pt) {
        Vec3 at = on.getPosition(pt).add(0, on.getBbHeight() + 0.55 + 0.06 * Mth.sin(age * 0.2f), 0);
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        int style = (int) p.arg();
        switch (style) {
            case 0, 1 -> {
                // A ticket or a price tag: a card turning slowly, a hole punched through.
                pen.billboard(at, 0.24f, style == 1 ? (float) Math.PI / 4 : 0, col, 0.75f * k);
                pen.billboard(at, 0.07f, 0, 0xFFFFFF, 0.6f * k);
            }
            case 3 -> {
                // A hush: a ring that tightens.
                for (int i = 0; i < 8; i++) {
                    float a0 = i * Mth.TWO_PI / 8, r = 0.32f - 0.08f * f;
                    pen.billboard(at.add(pen.left.x() * Mth.cos(a0) * r + pen.up.x() * Mth.sin(a0) * r,
                            pen.left.y() * Mth.cos(a0) * r + pen.up.y() * Mth.sin(a0) * r,
                            pen.left.z() * Mth.cos(a0) * r + pen.up.z() * Mth.sin(a0) * r), 0.05f, 0, col, 0.8f * k);
                }
            }
            default -> pen.billboard(at, 0.22f, age * 0.05f, col, 0.75f * k);
        }
        // A thread down to who it's on, so it can't be mistaken for anyone else's.
        pen.bar(at.subtract(0, 0.2, 0), at.subtract(0, 0.5, 0), 0.03f, col, 0.4f * k);
    }

    private static void shape(Pen pen, BossTellPacket p, Entity src, float age, float f, float pt) {
        int arg = (int) p.arg();
        int kind = arg & 3;
        boolean upright = (arg & 4) != 0, answer = (arg & 8) != 0;
        float k = answer ? 1 : pulse(age, f);
        int col = answer ? 0xFFFFFF : hot(p.colour(), f);
        double size = p.size();
        Vec3 c = upright && src != null ? src.getPosition(pt).add(0, src.getBbHeight() + 1.4, 0) : p.a().add(0, 0.06, 0);
        double[][] pts = outline(kind, size);
        for (int i = 0; i < pts.length; i++) {
            double[] u = pts[i], v = pts[(i + 1) % pts.length];
            if (upright) {
                Vec3 a = c.add(pen.left.x() * u[0], -u[1], pen.left.z() * u[0]), b = c.add(pen.left.x() * v[0], -v[1], pen.left.z() * v[0]);
                pen.bar(a, b, 0.09f, col, 0.95f * k);
            } else {
                pen.floorLine(c.add(u[0], 0, u[1]), c.add(v[0], 0, v[1]), 0.16f, col, 0.9f * k);
            }
        }
        if (!upright) {
            for (int i = 0; i < pts.length; i++) {
                double[] u = pts[i], v = pts[(i + 1) % pts.length];
                pen.quad(c, c, c.add(u[0], 0, u[1]), c.add(v[0], 0, v[1]), col, answer ? 0.3f : 0.04f + 0.1f * f);
            }
        }
    }

    /** A quiz shape's outline round its middle (x, z): as SchoolRoom judges inside it. */
    private static double[][] outline(int kind, double size) {
        if (kind == 1) {
            double s = size * 0.85;
            return new double[][] {{-s, -s}, {s, -s}, {s, s}, {-s, s}};
        }
        if (kind == 2) {
            double r = size * 1.15;
            double[][] c = new double[3][];
            for (int i = 0; i < 3; i++) {
                double a = -Math.PI / 2 - i * Math.PI * 2 / 3;
                c[i] = new double[] {Math.cos(a) * r, Math.sin(a) * r};
            }
            return c;
        }
        double[][] c = new double[24][];
        for (int i = 0; i < 24; i++) c[i] = new double[] {Math.cos(i * Math.PI / 12) * size, Math.sin(i * Math.PI / 12) * size};
        return c;
    }

    private static void tether(Pen pen, BossTellPacket p, Entity src, Entity to, float age, float pt) {
        int style = (int) p.arg();
        Vec3 a = style == 0 ? src.getPosition(pt).add(0, 0.3, 0) : src.getPosition(pt).add(0, src.getBbHeight() * (style == 2 ? 0.85 : 0.55), 0);
        Vec3 b = to.getPosition(pt).add(0, style == 0 ? to.getBbHeight() : to.getBbHeight() * 0.55, 0);
        double len = a.distanceTo(b);
        int n = Math.max(4, Math.min(48, (int) (len * 2)));
        double sag = style == 1 ? Math.min(1.0, len * 0.06) : style == 0 ? Math.min(0.6, len * 0.03) * (0.5 + 0.5 * Mth.sin(age * 0.15f)) : 0;
        Vec3 prev = a;
        for (int i = 1; i <= n; i++) {
            double q = i / (double) n;
            Vec3 m = a.lerp(b, q).add(0, -Math.sin(q * Math.PI) * sag, 0);
            switch (style) {
                case 1 -> {
                    pen.bar(prev, m, 0.05f, 0xF0F0F0, 0.6f);
                    // Floats along the rope, red and white.
                    if (i % 2 == 0) pen.billboard(m, 0.11f, 0, (i / 2) % 3 == 0 ? 0xD9261F : 0xF2F2F2, 0.85f);
                }
                case 2 -> {
                    // Glyphs streaming off them into its pages.
                    double ph = (q + age * 0.04) % 1.0;
                    if (i % 3 == 0) pen.billboard(b.lerp(a, ph), 0.07f, age * 0.1f + i, p.colour(), 0.75f);
                }
                default -> pen.bar(prev, m, 0.035f, p.colour(), 0.55f);
            }
            prev = m;
        }
    }

    private static void arm(Pen pen, BossTellPacket p, Entity src, float age, float pt) {
        if (src == null) return;
        Vec3 c = src.getPosition(pt);
        double ang = p.arg() + Math.PI * 2 * Math.min(1, age / Math.max(1, p.ticks()));
        Vec3 dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
        double y = p.a().y + 0.35;
        Vec3 base = new Vec3(c.x, y, c.z);
        double reach = p.size();
        // The boom: red and white in half-block bands, and its sweep's trail on the floor behind it.
        for (double r = 0.6; r < reach; r += 0.5) {
            Vec3 u = base.add(dir.scale(r)), v = base.add(dir.scale(Math.min(reach, r + 0.5)));
            int col = ((int) (r * 2)) % 2 == 0 ? 0xE0261A : 0xF2F2F2;
            pen.bar(u, v, 0.22f, col, 0.95f);
        }
        pen.arc(new Vec3(c.x, p.a().y + 0.06, c.z), reach, ang - 0.6, ang, 0.5f, 0xE0261A, 0.25f);
    }

    private static void ball(Pen pen, Tell t, float age) {
        Vec3 at = t.was.lerp(t.p.a(), Math.min(1, age));
        float r = Math.max(0.15f, t.p.size());
        pen.billboard(at, r, age * 0.3f, t.p.colour(), 0.9f);
        pen.billboard(at, r * 0.55f, -age * 0.3f, brighter(t.p.colour(), 0.5f), 0.7f);
        pen.bar(at.subtract(0, r * 0.2, 0), at.add(0, r * 0.2, 0), r * 1.6f, 0x501010, 0.3f);
    }

    private static void card(Pen pen, Tell t, float age, float pt) {
        Vec3 at = t.card.add(t.p.b().scale(pt));
        Vec3 back = at.subtract(t.p.b().scale(0.6));
        pen.bar(back, at, 0.04f, t.p.colour(), 0.35f);
        pen.billboard(at, 0.14f, age * 0.9f, 0xF5F0E0, 0.95f);
    }

    private static void aura(Pen pen, BossTellPacket p, Entity src, float age, float f, float pt) {
        if (src == null) return;
        Vec3 c = src.getPosition(pt).add(0, 0.06, 0);
        double r = Math.max(src.getBbWidth() * 0.6, p.size());
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        for (int i = 0; i < 3; i++) {
            double ph = (age * 0.04 * (1 + f) + i / 3.0) % 1.0;
            double rr = Mth.lerp(ph, r, src.getBbWidth() * 0.55);
            pen.ring(c.add(0, src.getBbHeight() * 0.5 * ph, 0), rr, 0.08f, col, 0.6f * (float) ph * k);
        }
        // Streaks of light drawn up its body.
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + age * 0.05;
            double rr = src.getBbWidth() * 0.55;
            double rise = ((age * 0.08 + i * 0.37) % 1.0) * src.getBbHeight();
            Vec3 lo = c.add(Math.cos(a) * rr, rise, Math.sin(a) * rr);
            pen.bar(lo, lo.add(0, 0.6, 0), 0.06f, col, 0.6f * k);
        }
    }

    private static void drop(Pen pen, BossTellPacket p, float age, float f) {
        Vec3 top = p.a(), floor = p.b().add(0, 0.06, 0);
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        double len = top.y - floor.y;
        for (double y = 0; y < len; y += 0.8) {
            Vec3 u = floor.add(0, y + (age * 0.05 % 0.8), 0);
            if (u.y > top.y) break;
            pen.bar(u, u.add(0, 0.4, 0), 0.06f, col, 0.6f * k);
        }
        ring(pen, new BossTellPacket(BossTellPacket.RING, -1, -1, 0, p.b(), p.b(), p.colour(), p.ticks(), p.size(), 0), null, age, f, 0);
        pen.billboard(top, 0.5f + 0.2f * f, age * 0.1f, col, 0.5f * k);
    }

    /** A line through the water from the source to its target, filling toward them, chevrons rushing down it. */
    private static void beam(Pen pen, BossTellPacket p, Entity src, Entity to, float age, float f, float pt) {
        Vec3 a = src != null ? src.getPosition(pt) : p.a();
        Vec3 b = to != null && to.isAlive() ? to.getPosition(pt).add(0, to.getBbHeight() * 0.6, 0) : p.b();
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 along = d.scale(1 / len);
        Vec3 side = along.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        float w = Math.max(0.3f, p.size());
        pen.bar(a, b, w * 2, p.colour(), 0.05f + 0.1f * f);
        pen.bar(a, a.add(along.scale(len * f)), w * 0.5f, col, 0.4f * k);
        double step = 2.4, shift = (age * (0.25 + 0.5 * f)) % step;
        for (double s = shift; s < len - 0.8; s += step) {
            Vec3 m = a.add(along.scale(s)), tip = m.add(along.scale(0.9));
            pen.bar(m.add(side.scale(w)), tip, 0.12f, col, 0.6f * k);
            pen.bar(m.subtract(side.scale(w)), tip, 0.12f, col, 0.6f * k);
        }
        // Where it ends: a ring round them, tightening as it comes.
        pen.circle(b, w * (1.6f - 0.6f * f), 0.12f, col, 0.85f * k);
    }

    /** A ring round its target closing in, and the line it closes to: be outside that line when it does. */
    private static void close(Pen pen, BossTellPacket p, Entity on, float age, float f, float pt) {
        Vec3 c = on != null && on.isAlive() ? on.getPosition(pt).add(0, on.getBbHeight() * 0.5, 0) : p.a();
        double r = Mth.lerp(f, p.size(), p.arg());
        float k = pulse(age, f);
        int col = hot(p.colour(), f);
        pen.ring(c, Math.max(0.3, p.arg()), 0.1f, p.colour(), 0.35f + 0.3f * f);
        pen.ring(c, r, 0.22f, col, 0.85f * k);
        pen.ring(c.add(0, 1, 0), r, 0.1f, col, 0.45f * k);
        pen.ring(c.subtract(0, 1, 0), r, 0.1f, col, 0.45f * k);
        // Streaks running in from the ring.
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4 + age * 0.04;
            double ph = (age * 0.06 + i * 0.13) % 1.0;
            Vec3 u = c.add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            pen.bar(u, u.lerp(c, 0.15 + 0.2 * ph), 0.08f, col, 0.5f * k);
        }
    }

    private static int brighter(int c, float t) {
        t = Mth.clamp(t, 0, 1);
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (int) Mth.lerp(t, r, 255) << 16 | (int) Mth.lerp(t, g, 255) << 8 | (int) Mth.lerp(t, b, 255);
    }
}
