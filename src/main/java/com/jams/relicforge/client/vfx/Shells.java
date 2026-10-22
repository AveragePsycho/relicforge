package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.StackGlyphs;
import com.jams.relicforge.core.visual.ShellShape;
import com.jams.relicforge.network.SupportPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Support powers on the client: barrier shells and buff tablets ({@link SupportPacket}).
 *
 * <p>A barrier is a shell of plates of the relic's material ({@link ShellShape}). They fly from the
 * giver's hand (or in from around the bearer) and lock into place; each blow the shell soaks knocks
 * loose the plate facing it, which tumbles away as a real chunk or shard; a broken shell bursts, a
 * faded one drops its plates. Buffs are small carved tablets circling their bearer, one per buff, that
 * crumble when it ends. In first person your own shell only shows below your eyes, and your own tablets
 * don't show (the effect icons cover them).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Shells {
    private Shells() {}

    private static final Map<Integer, Shell> SHELLS = new HashMap<>();
    private static final Map<Integer, List<Tablet>> TABLETS = new HashMap<>();
    /** Radians a shell drifts round per tick, so it reads as a held thing rather than a decal. */
    private static final double DRIFT = 0.008;

    // --- packets -------------------------------------------------------------------------------

    public static void accept(SupportPacket p) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Entity e = level.getEntity(p.entityId());
        if (e == null) return;
        long now = level.getGameTime();
        barrier(level, e, p, now);
        tablets(level, e, p.buffs(), p.from(), now);
    }

    private static void barrier(ClientLevel level, Entity e, SupportPacket p, long now) {
        Shell s = SHELLS.get(e.getId());
        switch (p.event()) {
            case BREAK, FADE -> {
                if (s != null) {
                    s.scatter(level, e, now, p.event() == SupportPacket.Event.BREAK ? p.from() : null);
                    SHELLS.remove(e.getId());
                }
                return;
            }
            default -> {}
        }
        if (p.fraction() <= 0) {
            if (s != null) {
                s.scatter(level, e, now, null);
                SHELLS.remove(e.getId());
            }
            return;
        }
        boolean resized = s != null && (Math.abs(s.width - e.getBbWidth()) > 0.15 || Math.abs(s.height - e.getBbHeight()) > 0.25);
        if (s == null || !s.element.equals(p.element()) || s.seed != p.seed() || resized) {
            if (s != null && !resized) s.scatter(level, e, now, null);
            Shell fresh = new Shell(e, p.element(), p.seed());
            // A shell first heard of mid-fight (just come into view, or back from another dimension) is already up.
            if (s != null || p.event() != SupportPacket.Event.RAISE) {
                fresh.settle(level, e, now, e.position(), ShellShape.attached(fresh.plates.size(),
                        p.event() == SupportPacket.Event.HIT && s == null ? 1 : p.fraction()), false);
                fresh.seatAll();
            }
            s = fresh;
            SHELLS.put(e.getId(), s);
        }
        int want = ShellShape.attached(s.plates.size(), p.fraction());
        if (p.event() == SupportPacket.Event.HIT) s.hit(level, e, now, p.from(), want);
        else s.settle(level, e, now, p.from(), want, p.event() == SupportPacket.Event.RAISE);
    }

    private static void tablets(ClientLevel level, Entity e, List<SupportPacket.Buff> buffs, Vec3 from, long now) {
        List<Tablet> old = TABLETS.getOrDefault(e.getId(), List.of());
        List<Tablet> next = new ArrayList<>();
        for (SupportPacket.Buff b : buffs) {
            Tablet kept = null;
            for (Tablet t : old) {
                if (t.glyph.equals(b.glyph()) && t.element.equals(b.element()) && !next.contains(t)) {
                    kept = t;
                    break;
                }
            }
            next.add(kept != null ? kept : new Tablet(b.glyph(), b.element(), now, thrown(e, from) ? from.add(0, 0.2, 0) : null));
        }
        for (Tablet t : old) if (!next.contains(t)) t.crumble(level, e, now, old.indexOf(t), old.size());
        if (next.isEmpty()) TABLETS.remove(e.getId());
        else TABLETS.put(e.getId(), next);
    }

    /** {@code from} is somewhere off the bearer: the piece is thrown from there. */
    private static boolean thrown(Entity e, Vec3 from) {
        return from.distanceToSqr(e.position()) > 1.5 * 1.5;
    }

    // --- upkeep --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            SHELLS.clear();
            TABLETS.clear();
            SupportDraw.forget();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            SHELLS.clear();
            TABLETS.clear();
            return;
        }
        if (mc.level.getGameTime() % 20 != 0) return;
        SHELLS.keySet().removeIf(id -> gone(mc.level.getEntity(id)));
        TABLETS.keySet().removeIf(id -> gone(mc.level.getEntity(id)));
    }

    private static boolean gone(Entity e) {
        return e == null || e.isRemoved() || !e.isAlive();
    }

    // --- drawing -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (SHELLS.isEmpty() && TABLETS.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        float now = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        Entity self = mc.getCameraEntity();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        for (int pass = 0; pass < 2; pass++) {
            boolean glass = pass == 1;
            VertexConsumer vc = buffers.getBuffer(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
            for (Map.Entry<Integer, Shell> en : SHELLS.entrySet()) {
                Entity e = level.getEntity(en.getKey());
                Shell s = en.getValue();
                if (e == null || s.mat().glass() != glass || (e.isInvisible() && e != self)) continue;
                if (e.position().distanceToSqr(cam) > Rubble.RANGE * Rubble.RANGE) continue;
                s.render(level, vc, pose, cam, e, pt, now, e == self && firstPerson);
            }
            for (Map.Entry<Integer, List<Tablet>> en : TABLETS.entrySet()) {
                Entity e = level.getEntity(en.getKey());
                if (e == null || (e == self && firstPerson) || e.isInvisible()) continue;
                if (e.position().distanceToSqr(cam) > Rubble.RANGE * Rubble.RANGE) continue;
                List<Tablet> list = en.getValue();
                for (int i = 0; i < list.size(); i++) list.get(i).render(level, vc, pose, cam, e, pt, now, i, list.size(), glass);
            }
            buffers.endBatch(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
        }
    }

    static Vec3 middle(Entity e, float pt) {
        return e.getPosition(pt).add(0, e.getBbHeight() / 2, 0);
    }

    static Vec3 rotY(Vec3 v, double ang) {
        double c = Math.cos(ang), s = Math.sin(ang);
        return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
    }

    // --- one shell -----------------------------------------------------------------------------

    private static final class Shell {
        final String element;
        final long seed;
        final List<ShellShape.Plate> plates;
        final boolean[] gone;
        /** When each plate set off for its socket (game time; seated once its flight is over), from where, for how long. */
        final double[] flyStart;
        final Vec3[] flyFrom;
        final int[] flight;
        /** When each plate was last jolted by a blow. */
        final double[] jolt;
        final double spin0;
        final float width, height;

        Shell(Entity e, String element, long seed) {
            this.element = element;
            this.seed = seed;
            this.width = e.getBbWidth();
            this.height = e.getBbHeight();
            plates = ShellShape.layout(e.getBbWidth(), e.getBbHeight(), seed);
            int n = plates.size();
            gone = new boolean[n];
            java.util.Arrays.fill(gone, true);
            flyStart = new double[n];
            flyFrom = new Vec3[n];
            flight = new int[n];
            jolt = new double[n];
            java.util.Arrays.fill(jolt, -100);
            spin0 = (seed >>> 20 & 0xFFF) / 4096.0 * Math.PI * 2;
        }

        SupportDraw.Mat mat() {
            return SupportDraw.of(element);
        }

        /** Every attached plate in its socket at once (no flight). */
        void seatAll() {
            java.util.Arrays.fill(flight, 0);
        }

        int attachedCount() {
            int c = 0;
            for (boolean g : gone) if (!g) c++;
            return c;
        }

        double angle(double now) {
            return spin0 + now * DRIFT;
        }

        /** Where plate i's socket is now. */
        Vec3 socket(Entity e, float pt, double now, int i) {
            ShellShape.Plate p = plates.get(i);
            return middle(e, pt).add(rotY(new Vec3(p.x(), p.y(), p.z()), angle(now)));
        }

        Vec3 normal(double now, int i) {
            ShellShape.Plate p = plates.get(i);
            return rotY(new Vec3(p.nx(), p.ny(), p.nz()), angle(now));
        }

        /** Grows or sheds plates to {@code want}; grown plates fly from {@code from} (or in from around). */
        void settle(ClientLevel level, Entity e, long now, Vec3 from, int want, boolean announce) {
            int have = attachedCount();
            if (want > have) {
                boolean thrown = thrown(e, from);
                // Regrow from the bottom up, like a wall being built.
                int k = 0;
                for (int i = plates.size() - 1; i >= 0 && have < want; i--) {
                    if (!gone[i]) continue;
                    gone[i] = false;
                    have++;
                    Vec3 sock = socket(e, 0, now, i);
                    if (thrown) {
                        flyFrom[i] = from.add(Fx.jitter(0.3), 1.2 + Fx.jitter(0.2), Fx.jitter(0.3));
                    } else {
                        Vec3 n = normal(now, i);
                        flyFrom[i] = sock.add(n.scale(1.2 + Fx.RANDOM.nextDouble() * 0.8)).add(0, -0.6, 0);
                    }
                    flight[i] = thrown ? ShellShape.flight(flyFrom[i].distanceTo(sock)) : ShellShape.FLY_TICKS;
                    flyStart[i] = now + k++ * ShellShape.STAGGER;
                }
                if (announce) {
                    SupportDraw.play(level, e.position().add(0, e.getBbHeight() / 2, 0), mat(), SupportDraw.Cue.PLACE, 0.8f, 0.8f);
                }
            } else if (want < have) {
                shed(level, e, now, Vec3.ZERO, have - want, 0.05);
            }
        }

        void hit(ClientLevel level, Entity e, long now, Vec3 dir, int want) {
            int lose = Math.max(0, attachedCount() - want);
            Vec3 at = middle(e, 0).add(dir.scale(e.getBbWidth() * 0.5 + 0.3));
            SupportDraw.play(level, at, mat(), lose > 0 ? SupportDraw.Cue.BREAK : SupportDraw.Cue.HIT, lose > 0 ? 0.7f : 0.9f, 1.0f);
            // The plates around the blow shudder whether or not one gives way.
            Vec3 local = rotY(dir, -angle(now));
            for (int i = 0; i < plates.size(); i++) {
                ShellShape.Plate p = plates.get(i);
                if (!gone[i] && p.nx() * local.x + p.ny() * local.y + p.nz() * local.z > 0.55) jolt[i] = now;
            }
            shed(level, e, now, dir, lose, 0.12);
        }

        /** Knocks {@code count} plates loose, those facing {@code dir} first (or at random with no direction). */
        private void shed(ClientLevel level, Entity e, long now, Vec3 dir, int count, double speed) {
            Vec3 local = rotY(dir, -angle(now));
            for (int c = 0; c < count; c++) {
                int i = dir.lengthSqr() < 1e-6 ? randomAttached() : ShellShape.struck(plates, gone, local.x, local.y, local.z);
                if (i < 0) return;
                gone[i] = true;
                Vec3 n = normal(now, i);
                Vec3 vel = n.scale(speed + Fx.RANDOM.nextDouble() * 0.06).subtract(dir.scale(0.12)).add(Fx.jitter(0.03), 0.1, Fx.jitter(0.03));
                SupportDraw.debris(level, mat(), socket(e, 0, now, i), vel, (float) (plates.get(i).radius() * 1.1));
            }
        }

        private int randomAttached() {
            int n = attachedCount();
            if (n == 0) return -1;
            int pick = Fx.RANDOM.nextInt(n);
            for (int i = 0; i < gone.length; i++) if (!gone[i] && pick-- == 0) return i;
            return -1;
        }

        /** Every plate comes off: outward from a blow when it breaks, dropping where they are when it fades. */
        void scatter(ClientLevel level, Entity e, long now, Vec3 blow) {
            boolean broke = blow != null;
            for (int i = 0; i < plates.size(); i++) {
                if (gone[i]) continue;
                gone[i] = true;
                Vec3 n = normal(now, i);
                Vec3 vel = broke
                        ? n.scale(0.18 + Fx.RANDOM.nextDouble() * 0.12).subtract(blow.scale(0.15)).add(0, 0.12, 0)
                        : n.scale(0.03).add(Fx.jitter(0.02), 0.02, Fx.jitter(0.02));
                SupportDraw.debris(level, mat(), socket(e, 0, now, i), vel, (float) (plates.get(i).radius() * 1.1));
            }
            SupportDraw.play(level, middle(e, 0), mat(), SupportDraw.Cue.BREAK, broke ? 1.0f : 0.5f, broke ? 0.9f : 1.2f);
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Entity e, float pt, float now, boolean ownFirstPerson) {
            SupportDraw.Mat m = mat();
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(middle(e, pt)));
            for (int i = 0; i < plates.size(); i++) {
                if (gone[i]) continue;
                ShellShape.Plate p = plates.get(i);
                if (ownFirstPerson && p.ny() > -0.25) continue;
                Vec3 n = normal(now, i);
                Vec3 sock = socket(e, pt, now, i);
                double t = flight[i] <= 0 ? 1 : (now - flyStart[i]) / flight[i];
                Vec3 at = sock;
                Vec3 facing = n;
                if (t < 1 && flyFrom[i] != null) {
                    if (t <= 0) continue; // not set off yet
                    double ease = 1 - Math.pow(1 - t, 3);
                    double[] q = ShellShape.arc(arr(flyFrom[i]), arr(sock), ease, ShellShape.lift(flyFrom[i].distanceTo(sock)) * 0.5);
                    at = new Vec3(q[0], q[1], q[2]);
                    // Tumbling in flight, squaring up to the shell as it arrives.
                    Vec3 tumble = rotY(new Vec3(Math.sin(i + now * 0.6), 0.6, Math.cos(i + now * 0.6)), now * 0.3).normalize();
                    facing = tumble.scale(1 - ease).add(n.scale(ease)).normalize();
                }
                double j = now - jolt[i];
                if (j >= 0 && j < 5) at = at.add(n.scale(-0.06 * (1 - j / 5)));
                Vec3 turn = rotY(new Vec3(Math.cos(p.twist()), 0.5, Math.sin(p.twist())), angle(now));
                SupportDraw.slab(vc, pose, cam, m, light, 0.78f, at, facing, turn, p.radius(), p.radius() * ShellShape.THICKNESS, 6);
            }
        }
    }

    static double[] arr(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    // --- one tablet ----------------------------------------------------------------------------

    private static final double TABLET_W = 0.22, TABLET_H = 0.3, TABLET_D = 0.05;

    private static final class Tablet {
        final String glyph, element;
        final long born;
        /** Thrown from here (null: it rises from the bearer's feet). */
        final Vec3 from;
        final int flight;

        Tablet(String glyph, String element, long born, Vec3 from) {
            this.glyph = glyph;
            this.element = element;
            this.born = born;
            this.from = from;
            this.flight = from == null ? 10 : ShellShape.FLY_TICKS + 6;
        }

        SupportDraw.Mat mat() {
            return SupportDraw.of(element);
        }

        Vec3 orbit(Entity e, float pt, double now, int index, int count) {
            double[] o = ShellShape.tablet(index, count, now, e.getBbWidth(), e.getBbHeight());
            return middle(e, pt).add(o[0], o[1], o[2]);
        }

        void crumble(ClientLevel level, Entity e, long now, int index, int count) {
            Vec3 at = orbit(e, 0, now, Math.max(0, index), Math.max(1, count));
            for (int k = 0; k < 3; k++) {
                SupportDraw.debris(level, mat(), at.add(Fx.jitter(0.08), Fx.jitter(0.1), Fx.jitter(0.08)),
                        new Vec3(Fx.jitter(0.05), 0.04 + Fx.RANDOM.nextDouble() * 0.05, Fx.jitter(0.05)), 0.07f);
            }
            SupportDraw.play(level, at, mat(), SupportDraw.Cue.BREAK, 0.35f, 1.5f);
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Entity e, float pt, float now,
                    int index, int count, boolean glassPass) {
            SupportDraw.Mat m = mat();
            double[] o = ShellShape.tablet(index, count, now, e.getBbWidth(), e.getBbHeight());
            Vec3 at = middle(e, pt).add(o[0], o[1], o[2]);
            double age = now - born;
            double scale = 1;
            if (age < flight) {
                double t = Math.max(0, age / flight);
                double ease = 1 - Math.pow(1 - t, 3);
                Vec3 start = from != null ? from : e.getPosition(pt).add(o[0] * 0.6, 0.05, o[2] * 0.6);
                double[] q = ShellShape.arc(arr(start), arr(at), ease, from != null ? ShellShape.lift(start.distanceTo(at)) : 0.15);
                at = new Vec3(q[0], q[1], q[2]);
                if (from == null) scale = 0.3 + 0.7 * ease;
            }
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(at));
            Vec3 x = new Vec3(Math.cos(o[3]), 0, Math.sin(o[3]));
            Vec3 y = new Vec3(0, 1, 0);
            Vec3 z = x.cross(y);
            if (m.glass() == glassPass) {
                SupportDraw.box(vc, pose, cam, m, light, 0.85f, at, x, y, TABLET_W * scale, TABLET_H * scale, TABLET_D * scale);
            }
            // The glyph, inlaid on both faces in bright glass of the element's colour (drawn with the glass).
            String[] rows = StackGlyphs.glyph(glyph);
            if (rows == null || !glassPass) return;
            SupportDraw.Mat stud = new SupportDraw.Mat(new ShellShape.Material("", brighten(m.rgb()), "glass"), null, null);
            double px = TABLET_W * scale * 0.8 / StackGlyphs.SIZE;
            double faceZ = TABLET_D * scale / 2 + 0.004;
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < rows[r].length(); c++) {
                    if (rows[r].charAt(c) != '#') continue;
                    double gx = (c - (StackGlyphs.SIZE - 1) / 2.0) * px;
                    double gy = ((StackGlyphs.SIZE - 1) / 2.0 - r) * px * (TABLET_H / TABLET_W) * 0.7;
                    for (int side = -1; side <= 1; side += 2) {
                        Vec3 sc = at.add(x.scale(gx * side)).add(y.scale(gy)).add(z.scale(faceZ * side));
                        SupportDraw.face(vc, pose, cam, stud, light, 0.95f, sc, x.scale(px * 0.45), y.scale(px * 0.45), z.scale(side),
                                new double[]{0, 1, 1, 0}, new double[]{0, 0, 1, 1});
                    }
                }
            }
        }

        private static int brighten(int rgb) {
            int r = Math.min(255, ((rgb >> 16) & 0xFF) + 70), g = Math.min(255, ((rgb >> 8) & 0xFF) + 70), b = Math.min(255, (rgb & 0xFF) + 70);
            return r << 16 | g << 8 | b;
        }
    }
}
