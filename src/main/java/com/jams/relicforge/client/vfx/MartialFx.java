package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.martial.WeaponClass;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;

/**
 * The martial arts' own visuals (cast.martial sends them as VfxPacket ART_* kinds): flying crescent slashes, a thrown
 * weapon spinning out and home again, severance's seam through the world, the thousand cuts' storm, rend's marks on a
 * creature, guards and parries, blade-dance afterimages, and the slams and launches of bodies sent flying. The swings
 * themselves (poses and weapon trails) are {@link ArtPoses}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class MartialFx {
    private MartialFx() {}

    static void play(Fx f, VfxPacket p) {
        switch (p.kind()) {
            case ART_WAVE -> wave(f, p.a(), p.b(), p.radius(), (int) p.strength());
            case ART_THROW -> thrown(f, p);
            case ART_SEAM -> seam(f, p.a(), p.b(), p.radius(), (int) p.strength());
            case ART_CUTS -> cuts(f, p.a(), p.radius(), (int) p.strength());
            case ART_ROAR -> roar(f, p.a(), p.b(), p.radius(), p.strength() > 0);
            case ART_MARK -> mark(f, p.a(), (int) p.strength(), (int) p.radius());
            case ART_GUARD -> guard(f, p.a(), p.b(), p.radius() > 0, (int) p.strength());
            case ART_STEP -> step(f, p.a(), p.b(), p.radius() > 0);
            case ART_SLAM -> slam(f, p.a(), p.b(), p.radius());
            case ART_LAUNCH -> launch(f, p.a(), p.b(), p.radius());
            default -> {}
        }
    }

    // --- client-side jobs ----------------------------------------------------------------------------

    @FunctionalInterface
    interface Job {
        /** One client tick; {@code age} counts from 0. False once finished. */
        boolean tick(int age);
    }

    private static final class Running {
        final Job job;
        int age;

        Running(Job job) {
            this.job = job;
        }
    }

    private static final List<Running> JOBS = new ArrayList<>();

    /** Runs {@code job} once now and then once a client tick until it says it's done (PowerCueVfx uses it too). */
    static void start(Job job) {
        if (job.tick(0)) {
            Running r = new Running(job);
            r.age = 1;
            JOBS.add(r);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        List<Running> now = new ArrayList<>(JOBS);
        for (Running r : now) {
            boolean more;
            try {
                more = r.job.tick(r.age++);
            } catch (RuntimeException e) {
                RelicForge.LOGGER.error("Martial art visual failed", e);
                more = false;
            }
            if (!more) JOBS.remove(r);
        }
        long time = mc.level.getGameTime();
        THROWN.values().removeIf(t -> !t.tick(mc.level, time));
        MARKS.entrySet().removeIf(en -> time > en.getValue().until || mc.level.getEntity(en.getKey()) == null);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    private static void clear() {
        JOBS.clear();
        THROWN.clear();
        MARKS.clear();
    }

    // --- crescent wave ------------------------------------------------------------------------------

    /** A crescent of the relic's colours flying from {@code from} at {@code velocity} a tick, {@code half} wide each side. */
    private static void wave(Fx f, Vec3 from, Vec3 velocity, float half, int ticks) {
        if (velocity.lengthSqr() < 1e-6) return;
        float tilt = (float) ((RANDOM.nextDouble() * 2 - 1) * 0.35);
        WorldFx.addShape(new FlyingSlash(from, velocity, half, ticks, f.primary(), ColorMath.mix(f.highlight(), 0xFFFFFF, 0.4f), tilt));
        Vec3 dir = velocity.normalize();
        start(age -> {
            Vec3 c = from.add(velocity.scale(Math.min(age, ticks)));
            if (age < ticks) {
                Vec3[] uv = Fx.perpendiculars(dir);
                for (int i = 0; i < f.count(3); i++) {
                    Vec3 at = c.add(uv[0].scale(Fx.jitter(half))).add(uv[1].scale(Fx.jitter(0.3)));
                    f.glow(0.5f, 10).setMotion(dir.scale(0.05)).spawn(f.level, at.x, at.y, at.z);
                    if (i % 2 == 0) f.body(f.look(i), 0.45f, 10).setMotion(dir.scale(0.08).add(Fx.randomDir().scale(0.02)))
                            .spawn(f.level, at.x, at.y, at.z);
                }
                return true;
            }
            WorldFx.flash(c, 0.8f + half * 0.4f, f.primary(), 6);
            RelicVfx.burst(f, c, 6, half * 0.5f);
            return false;
        });
    }

    /** A crescent travelling along its velocity, its convex edge leading, tapering to points at both tips. */
    static final class FlyingSlash extends WorldFx.Shape {
        final Vec3 from, velocity, dir, side;
        final float half;
        final int ticks, color, edge;

        FlyingSlash(Vec3 from, Vec3 velocity, float half, int ticks, int color, int edge, float tilt) {
            super(ticks + 4);
            this.from = from;
            this.velocity = velocity;
            this.dir = velocity.normalize();
            Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 s = dir.cross(up).normalize();
            Vec3 u = s.cross(dir).normalize();
            this.side = s.scale(Math.cos(tilt)).add(u.scale(Math.sin(tilt)));
            this.half = half;
            this.ticks = ticks;
            this.color = color;
            this.edge = edge;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            Vec3 c = from.add(velocity.scale(Math.min(age, ticks)));
            float grow = WorldFx.easeOut(Math.min(1, age / 2f));
            float alpha = age < ticks ? 1 : 1 - (age - ticks) / 4f;
            if (alpha <= 0) return;
            float h = half * (0.5f + 0.5f * grow);
            double arc = 1.9, r = h / Math.sin(arc / 2), bow = 0.55, thick = Math.max(0.25, h * 0.32);
            int segs = 18;
            List<Vec3> outer = new ArrayList<>(segs + 1);
            VertexConsumer sheet = d.buffer(RelicRenderTypes.WHITE);
            Vec3 prevO = null, prevI = null;
            for (int i = 0; i <= segs; i++) {
                double k = i / (double) segs, th = (k - 0.5) * arc;
                Vec3 o = c.add(side.scale(Math.sin(th) * r)).add(dir.scale((Math.cos(th) - 1) * r * bow));
                Vec3 in = o.subtract(dir.scale(Math.sin(Math.PI * k) * thick));
                outer.add(o);
                if (prevO != null) {
                    d.vertex(sheet, prevI.x, prevI.y, prevI.z, color, 0, 0, 0);
                    d.vertex(sheet, prevO.x, prevO.y, prevO.z, color, alpha * 0.75f, 0, 1);
                    d.vertex(sheet, o.x, o.y, o.z, color, alpha * 0.75f, 1, 1);
                    d.vertex(sheet, in.x, in.y, in.z, color, 0, 1, 0);
                }
                prevO = o;
                prevI = in;
            }
            d.ribbon(d.buffer(RelicRenderTypes.BEAM), outer, 0.18f, 0.18f, edge, alpha, alpha, -d.time * 0.2f, 0.5f);
            d.billboard(d.buffer(RelicRenderTypes.GLOW), c, (float) (h * 0.9), color, alpha * 0.35f);
        }
    }

    // --- weapon throw -------------------------------------------------------------------------------------

    /** A weapon in flight, stuck, or flying home. */
    private static final class Throw {
        final int owner;
        final ItemStack stack;
        final boolean pointFirst;
        int mode;
        Vec3 from, to, pos, prev;
        int ticks;
        long started;
        final Deque<Vec3> trail = new ArrayDeque<>();
        final int color;

        Throw(int owner, ItemStack stack, boolean pointFirst, int color) {
            this.owner = owner;
            this.stack = stack;
            this.pointFirst = pointFirst;
            this.color = color;
        }

        /** One client tick of flight; false once it's over. */
        boolean tick(ClientLevel level, long time) {
            prev = pos;
            int age = (int) (time - started);
            Entity e = level.getEntity(owner);
            if (e == null) return false;
            switch (mode) {
                case 0 -> {
                    pos = ticks <= 0 ? to : from.add(to.subtract(from).scale(Math.min(1, (age + 1) / (double) ticks)));
                    if (age > ticks + 20) return false;
                }
                case 1 -> {
                    if (age > ticks + 40) return false;
                }
                case 2 -> {
                    Vec3 hand = hand(e, 1);
                    Vec3 d = hand.subtract(pos);
                    double len = d.length();
                    pos = len <= MartialRules.RECALL_SPEED ? hand : pos.add(d.scale(MartialRules.RECALL_SPEED / len));
                    if (age > 220) return false;
                }
                default -> {
                    return false;
                }
            }
            if (mode != 1) {
                trail.addLast(pos);
                while (trail.size() > 6) trail.removeFirst();
            } else if (!trail.isEmpty()) {
                trail.removeFirst();
            }
            return true;
        }

        Vec3 at(float partial) {
            return prev == null ? pos : prev.lerp(pos, partial);
        }

        Vec3 heading() {
            Vec3 v = mode == 1 ? to : prev == null ? to.subtract(from) : pos.subtract(prev);
            return v.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : v.normalize();
        }
    }

    private static final Map<Integer, Throw> THROWN = new HashMap<>();

    /** True while this creature's weapon is out of its hand (ArtPoses leaves the hand empty). */
    static boolean thrown(int entityId) {
        return THROWN.containsKey(entityId);
    }

    private static Vec3 hand(Entity e, float partial) {
        float yaw = (float) Math.toRadians(Mth.rotLerp(partial, e instanceof LivingEntity l ? l.yBodyRotO : e.yRotO,
                e instanceof LivingEntity l2 ? l2.yBodyRot : e.getYRot()));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        return e.getPosition(partial).add(0, e.getBbHeight() * 0.55, 0).add(right.scale(0.35));
    }

    private static void thrown(Fx f, VfxPacket p) {
        int code = (int) p.strength();
        int owner = code >> 2, mode = code & 3;
        Throw t = THROWN.get(owner);
        long time = f.level.getGameTime();
        switch (mode) {
            case 0 -> {
                Entity e = f.level.getEntity(owner);
                ItemStack held = e instanceof LivingEntity l ? l.getMainHandItem().copy() : ItemStack.EMPTY;
                if (held.isEmpty()) held = new ItemStack(ModItems.CONJURED.get("dagger").get());
                WeaponClass w = ArtPoses.weaponOf(owner);
                boolean point = held.getItem() instanceof TridentItem || w == WeaponClass.SPEAR || w == WeaponClass.POLEARM;
                t = new Throw(owner, held, point, f.highlight());
                t.mode = 0;
                t.from = p.a();
                t.to = p.b();
                t.pos = p.a();
                t.ticks = Math.max(1, (int) p.radius());
                t.started = time;
                THROWN.put(owner, t);
                for (int i = 0; i < f.count(4); i++)
                    f.glow(0.5f, 8).setMotion(p.b().subtract(p.a()).normalize().scale(0.1).add(Fx.randomDir().scale(0.03)))
                            .spawn(f.level, p.a().x, p.a().y, p.a().z);
            }
            case 1 -> {
                if (t == null) return;
                t.mode = 1;
                t.pos = t.prev = p.a();
                t.to = p.b();
                t.ticks = (int) p.radius();
                t.started = time;
                RelicVfx.burst(f, p.a(), 5, 0.4f);
                BlockPos ground = BlockPos.containing(p.a().add(p.b().normalize().scale(0.3)));
                BlockState state = f.level.getBlockState(ground);
                if (!state.isAir()) {
                    for (int i = 0; i < 3; i++)
                        Rubble.throwChunk(f.level, state, ground, p.a(), Fx.upward(0.6).scale(0.18), 0.12f, 30);
                }
            }
            case 2 -> {
                if (t == null) return;
                t.mode = 2;
                t.pos = t.prev = p.a();
                t.started = time;
                WorldFx.flash(p.a(), 0.7f, f.primary(), 5);
            }
            default -> {
                THROWN.remove(owner);
                WorldFx.flash(p.a(), 0.6f, f.highlight(), 4);
            }
        }
    }

    // --- severance -----------------------------------------------------------------------------------------

    private static void seam(Fx f, Vec3 a, Vec3 b, float life, int strength) {
        boolean tell = life <= 0;
        WorldFx.addShape(new Seam(a, b, tell ? Math.max(4, strength) : (int) life, tell, f.primary(),
                ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), RANDOM.nextLong()));
        if (tell) return;
        Vec3 d = b.subtract(a);
        double len = d.length();
        Vec3 dir = len < 1e-4 ? new Vec3(1, 0, 0) : d.scale(1 / len);
        WorldFx.beam(a, b, 0.9f, 0xFFFFFF, f.primary(), 6, false);
        int n = f.count(len * 1.5);
        for (int i = 0; i < n; i++) {
            Vec3 at = a.add(d.scale(RANDOM.nextDouble()));
            Vec3[] uv = Fx.perpendiculars(dir);
            Vec3 out = uv[RANDOM.nextInt(2)].scale(RANDOM.nextBoolean() ? 1 : -1);
            f.streak(1.2f, 0.4f, 8 + RANDOM.nextInt(6)).setMotion(out.scale(0.25)).spawn(f.level, at.x, at.y, at.z);
            if (i % 3 == 0) f.body(f.look(i), 0.6f, 14).setMotion(out.scale(0.04)).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i <= 4; i++) AirDistortion.wave(a.add(d.scale(i / 4.0)), 2.2f, 0.5f, false);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && distanceToSegment(mc.player.getEyePosition(), a, b) < 30) {
            ScreenFx.flash(f.highlight(), 0.35f, 8);
            ScreenFx.shake(0.6f, 10);
        }
    }

    static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double l2 = ab.lengthSqr();
        double k = l2 < 1e-8 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / l2, 0, 1);
        return p.distanceTo(a.add(ab.scale(k)));
    }

    /**
     * Severance's line. The tell is a hairline that flickers into being where the cut will fall; the seam itself
     * flares wide as the world parts, narrows to a bright crack, and lingers, shimmering, until it closes.
     */
    static final class Seam extends WorldFx.Shape {
        final Vec3 a, b;
        final boolean tell;
        final int color, core;
        final long seed;

        Seam(Vec3 a, Vec3 b, int life, boolean tell, int color, int core, long seed) {
            super(life);
            this.a = a;
            this.b = b;
            this.tell = tell;
            this.color = color;
            this.core = core;
            this.seed = seed;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            List<Vec3> line = jitter(tell ? 0.04 : 0.02, (int) (age / 2));
            float scroll = -d.time * 0.3f;
            if (tell) {
                float alpha = Math.min(1, t * 2.5f) * (0.6f + 0.4f * Mth.sin(age * 2.7f));
                d.ribbon(beam, line, 0.05f, 0.05f, core, alpha, alpha, scroll, 0.4f);
                return;
            }
            float open = age < 2 ? 1 : Math.max(0, 1 - (age - 2) / 6f);
            float fade = t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f;
            float flicker = 0.85f + 0.15f * Mth.sin(age * 1.9f);
            float w = 0.1f + 0.9f * open;
            d.ribbon(beam, line, w * 1.8f, w * 1.8f, color, 0.6f * fade, 0.6f * fade, scroll, 0.3f);
            d.ribbon(beam, line, w * 0.4f + 0.04f, w * 0.4f + 0.04f, core, fade * flicker, fade * flicker, scroll * 1.5f, 0.5f);
            if (open > 0) {
                VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
                for (int i = 0; i <= 6; i++) d.billboard(glow, a.lerp(b, i / 6.0), 1.4f * open, color, 0.4f * open);
            }
        }

        private List<Vec3> jitter(double amount, int frame) {
            java.util.Random r = new java.util.Random(seed * 31 + frame);
            Vec3 d = b.subtract(a);
            int n = Math.max(2, (int) (d.length() * 1.2));
            Vec3[] uv = Fx.perpendiculars(d.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : d.normalize());
            List<Vec3> pts = new ArrayList<>(n + 1);
            for (int i = 0; i <= n; i++) {
                double k = i / (double) n, amp = (i == 0 || i == n) ? 0 : amount;
                pts.add(a.add(d.scale(k)).add(uv[0].scale((r.nextDouble() * 2 - 1) * amp)).add(uv[1].scale((r.nextDouble() * 2 - 1) * amp)));
            }
            return pts;
        }
    }

    // --- thousand cuts -------------------------------------------------------------------------------------

    /** For {@code ticks}, the air round {@code at} fills with cuts: short bright strokes in every direction. */
    private static void cuts(Fx f, Vec3 at, float radius, int ticks) {
        WorldFx.edge(at, radius, f.highlight(), ticks + 10);
        WorldFx.dome(at, radius, f.primary(), ticks + 10, 0.12f, false);
        ScreenFx.flash(f.highlight(), 0.25f, 6);
        int core = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f);
        start(age -> {
            if (age >= ticks) return false;
            int n = Math.max(2, f.count(3 + age * 0.3));
            for (int i = 0; i < n; i++) {
                double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
                Vec3 c = at.add(Math.cos(ang) * rr, 0.3 + RANDOM.nextDouble() * 2.6, Math.sin(ang) * rr);
                Vec3 dir = Fx.randomDir();
                double len = 0.8 + RANDOM.nextDouble() * 1.8;
                WorldFx.addShape(new Cut(c.subtract(dir.scale(len / 2)), c.add(dir.scale(len / 2)), RANDOM.nextBoolean() ? core : f.primary(), 4));
                if (i % 3 == 0) f.accent(f.look(i)).spawn(f.level, c.x, c.y, c.z);
            }
            return true;
        });
    }

    /** One clean stroke: drawn from end to end in a tick and a half, then gone. */
    static final class Cut extends WorldFx.Shape {
        final Vec3 a, b;
        final int color;

        Cut(Vec3 a, Vec3 b, int color, int life) {
            super(life);
            this.a = a;
            this.b = b;
            this.color = color;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            float reveal = Math.min(1, age / 1.5f);
            float alpha = age < 1.5f ? 1 : 1 - (age - 1.5f) / (life - 1.5f);
            if (alpha <= 0) return;
            Vec3 end = a.lerp(b, reveal);
            Vec3 start = age < 1.5f ? a : a.lerp(b, Math.min(1, (age - 1.5f) / (life - 1.5f)));
            d.ribbon(d.buffer(RelicRenderTypes.BEAM), List.of(start, start.lerp(end, 0.5), end), 0.02f, 0.12f, color, alpha * 0.5f, alpha, 0, 0.5f);
        }
    }

    // --- warcry --------------------------------------------------------------------------------------------

    private static void roar(Fx f, Vec3 eye, Vec3 look, float radius, boolean frighten) {
        Vec3 ground = f.onGround(eye.add(0, -1.5, 0));
        int color = frighten ? ColorMath.mix(f.secondary(), 0x000000, 0.3f) : f.highlight();
        WorldFx.shockwave(ground, radius, color, 16);
        start(age -> {
            if (age == 4) WorldFx.shockwave(ground, radius * 0.7f, f.primary(), 14);
            if (age == 8) WorldFx.shockwave(ground, radius * 0.45f, color, 12);
            return age < 8;
        });
        WorldFx.fan(eye.add(0, -0.2, 0), new Vec3(look.x, 0, look.z).lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : new Vec3(look.x, 0, look.z),
                radius * 0.7f, 0.7f, f.primary(), 12);
        AirDistortion.wave(eye.add(look.scale(0.6)), radius * 0.5f, 0.7f, false);
        AirDistortion.wave(ground.add(0, 0.2, 0), radius, 0.4f, true);
        int n = f.count(radius * 3);
        for (int i = 0; i < n; i++) {
            double ang = i * Math.PI * 2 / n;
            Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            f.smoke(frighten ? 0x302838 : 0xB8B0A0, 1.4f, 0.45f, 22).setMotion(out.scale(0.32).add(0, 0.02, 0))
                    .spawn(f.level, ground.x + out.x * 0.6, ground.y + 0.15, ground.z + out.z * 0.6);
        }
        ScreenFx.impact(ground, color, 0.25f, radius + 6);
    }

    // --- rend ------------------------------------------------------------------------------------------------

    private record Marks(int count, long until, int color, int core, long seed) {}

    private static final Map<Integer, Marks> MARKS = new HashMap<>();

    private static void mark(Fx f, Vec3 at, int entityId, int count) {
        Entity e = f.level.getEntity(entityId);
        if (count < 0) {
            MARKS.remove(entityId);
            Vec3 c = e != null ? e.getBoundingBox().getCenter() : at.add(0, 1, 0);
            float size = e != null ? Math.max(1, e.getBbWidth() * 1.5f) : 1.2f;
            RelicVfx.rupture(f, c, size);
            int core = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f);
            for (int i = 0; i < 6; i++) {
                Vec3 dir = Fx.randomDir();
                WorldFx.addShape(new Cut(c.subtract(dir.scale(0.9)), c.add(dir.scale(0.9)), core, 6));
            }
            return;
        }
        long now = f.level.getGameTime();
        MARKS.put(entityId, new Marks(Math.min(MartialRules.REND_MAX_MARKS, count), now + MartialRules.REND_TICKS, f.primary(),
                ColorMath.mix(f.highlight(), 0xFFFFFF, 0.3f), f.seed ^ entityId));
        if (e != null) {
            Vec3 c = e.getBoundingBox().getCenter();
            Vec3 dir = Fx.randomDir();
            WorldFx.addShape(new Cut(c.subtract(dir.scale(0.6)), c.add(dir.scale(0.6)), f.highlight(), 5));
        }
    }

    // --- riposte ------------------------------------------------------------------------------------------

    private static void guard(Fx f, Vec3 at, Vec3 facing, boolean parry, int ticks) {
        if (!parry) {
            Entity owner = null;
            for (Entity e : f.level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(2.5))) {
                if (owner == null || e.distanceToSqr(at) < owner.distanceToSqr(at)) owner = e;
            }
            if (owner != null) WorldFx.addShape(new Guard(owner.getId(), Math.max(4, ticks), f.highlight()));
            WorldFx.flash(at, 0.5f, f.highlight(), 4);
            return;
        }
        Vec3 dir = facing.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : facing.normalize();
        WorldFx.flash(at, 1.3f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 6);
        WorldFx.flash(at, 0.7f, 0xFFFFFF, 3);
        Vec3[] uv = Fx.perpendiculars(dir);
        for (int i = 0; i < f.count(12); i++) {
            Vec3 out = dir.scale(0.4 + RANDOM.nextDouble() * 0.4).add(uv[0].scale(Fx.jitter(0.8))).add(uv[1].scale(Fx.jitter(0.8))).normalize();
            f.streak(0.8f, 0.35f, 6 + RANDOM.nextInt(5)).setMotion(out.scale(0.35 + RANDOM.nextDouble() * 0.2)).spawn(f.level, at.x, at.y, at.z);
        }
        AirDistortion.wave(at, 1.4f, 0.5f, false);
    }

    /** A guard held up in front of its owner: a thin shimmering arc that follows where they look. */
    static final class Guard extends WorldFx.Shape {
        final int owner, color;

        Guard(int owner, int life, int color) {
            super(life);
            this.owner = owner;
            this.color = color;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            ClientLevel level = Minecraft.getInstance().level;
            Entity e = level == null ? null : level.getEntity(owner);
            if (!(e instanceof LivingEntity l)) return;
            float partial = d.time - (float) Math.floor(d.time);
            Vec3 look = l.getViewVector(partial);
            Vec3 flat = new Vec3(look.x, 0, look.z);
            Vec3 fwd = flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
            Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 c = l.getPosition(partial).add(0, l.getBbHeight() * 0.62, 0).add(fwd.scale(0.75));
            float alpha = WorldFx.envelope(t, 0.15f) * (0.55f + 0.2f * Mth.sin(age * 1.3f));
            List<Vec3> arc = new ArrayList<>();
            for (int i = 0; i <= 12; i++) {
                double th = (i / 12.0 - 0.5) * 2.2;
                arc.add(c.add(side.scale(Math.sin(th) * 0.75)).add(0, Math.cos(th) * 0.25 - 0.1 + (i / 12.0 - 0.5) * 0.5, 0)
                        .add(fwd.scale((Math.cos(th) - 1) * 0.35)));
            }
            d.ribbon(d.buffer(RelicRenderTypes.BEAM), arc, 0.06f, 0.06f, color, alpha, alpha, -d.time * 0.2f, 0.6f);
        }
    }

    // --- blade dance ---------------------------------------------------------------------------------------

    private static void step(Fx f, Vec3 from, Vec3 to, boolean strike) {
        Vec3 a = from.add(0, 1, 0), b = to.add(0, 1, 0);
        WorldFx.beam(a, b, 0.22f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), f.primary(), 6, false);
        Vec3 d = b.subtract(a);
        int n = f.count(d.length() * 1.5);
        for (int i = 0; i < n; i++) {
            Vec3 at = a.add(d.scale(RANDOM.nextDouble())).add(Fx.jitter(0.3), Fx.jitter(0.6), Fx.jitter(0.3));
            f.glow(0.6f, 10).spawn(f.level, at.x, at.y, at.z);
        }
        f.smoke(0xC8C8D0, 0.9f, 0.35f, 12).spawn(f.level, from.x, from.y + 0.2, from.z);
        if (strike) WorldFx.flash(b, 0.9f, f.highlight(), 5);
    }

    // --- bodies sent flying ----------------------------------------------------------------------------

    private static void slam(Fx f, Vec3 at, Vec3 motion, float size) {
        WorldFx.flash(at, 0.9f + size * 0.4f, f.primary(), 6);
        RelicVfx.burst(f, at, 10, Math.max(0.5f, size * 0.6f));
        Vec3 back = motion.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : motion.normalize().scale(-1);
        BlockPos hitBlock = BlockPos.containing(at.subtract(back.scale(0.6)));
        BlockState state = f.level.getBlockState(hitBlock);
        if (state.isAir()) {
            hitBlock = Rubble.groundBlock(f.level, at);
            state = f.level.getBlockState(hitBlock);
        }
        if (!state.isAir()) {
            for (int i = 0; i < 4 + (int) (size * 2); i++) {
                Vec3 v = back.add(Fx.randomDir().scale(0.7)).normalize().scale(0.15 + RANDOM.nextDouble() * 0.15).add(0, 0.12, 0);
                Rubble.throwChunk(f.level, state, hitBlock, at, v, 0.12f + RANDOM.nextFloat() * 0.1f, 40);
            }
        }
        AirDistortion.wave(at, 1.2f + size, 0.45f, false);
        f.impactSound(at, 0.5f);
        ScreenFx.impact(at, f.primary(), 0.2f + 0.05f * size, 12);
    }

    private static void launch(Fx f, Vec3 feet, Vec3 velocity, float width) {
        Vec3 ground = f.onGround(feet);
        WorldFx.shockwave(ground, 1.4f + width, f.highlight(), 10);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 at = ground.add(Fx.jitter(width * 0.6), 0.1, Fx.jitter(width * 0.6));
            f.streak(1.4f, 0.4f, 8 + RANDOM.nextInt(6)).setMotion(0, 0.45 + RANDOM.nextDouble() * 0.3, 0).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < f.count(8); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.smoke(0xB0A898, 1.1f, 0.4f, 18).setMotion(Math.cos(ang) * 0.12, 0.03, Math.sin(ang) * 0.12)
                    .spawn(f.level, ground.x, ground.y + 0.1, ground.z);
        }
        AirDistortion.wave(ground.add(0, 0.2, 0), 1.8f + width, 0.5f, true);
    }

    // --- drawing what follows creatures and flies -----------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (THROWN.isEmpty() && MARKS.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        float now = mc.level.getGameTime() + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        WorldFx.Draw d = new WorldFx.Draw(ps, buffers, event.getCamera(), now);

        for (Throw t : THROWN.values()) {
            if (t.pos == null) continue;
            Vec3 at = t.at(partial);
            Vec3 dir = t.heading();
            if (t.mode != 1 && t.trail.size() >= 2) {
                List<Vec3> pts = new ArrayList<>(t.trail);
                pts.add(at);
                d.ribbon(d.buffer(RelicRenderTypes.BEAM), pts, 0.02f, 0.3f, t.color, 0, 0.7f, 0, 0.5f);
            }
            ps.pushPose();
            Vec3 draw = t.mode == 1 ? at.subtract(dir.scale(0.25)) : at;
            ps.translate(draw.x - cam.x, draw.y - cam.y, draw.z - cam.z);
            ps.mulPose(Axis.YP.rotation((float) Math.atan2(dir.x, dir.z)));
            ps.mulPose(Axis.XP.rotation((float) -Math.asin(Mth.clamp(dir.y, -1, 1))));
            float age = now - t.started;
            if (t.mode == 1) {
                float quiver = age < 8 ? Mth.sin(age * 2.5f) * 6 * (1 - age / 8) : 0;
                ps.mulPose(Axis.XP.rotationDegrees(45 + quiver));
            } else if (t.pointFirst) {
                ps.mulPose(Axis.XP.rotationDegrees(45));
            } else {
                // End over end, the way it was thrown.
                ps.mulPose(Axis.XP.rotationDegrees(age * (t.mode == 2 ? -42 : 42)));
            }
            // Item models in the fixed view point their tip up and to the left, (-1, 1, 0) (the display's 180 degree
            // turn; our 3D weapons stand along +y with a -45 degree roll to match): turn that onto +z, the heading.
            ps.mulPose(Axis.YP.rotationDegrees(90));
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at));
            mc.getItemRenderer().renderStatic(t.stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, ps, buffers, mc.level, t.owner);
            ps.popPose();
        }

        for (Map.Entry<Integer, Marks> en : MARKS.entrySet()) {
            Entity e = mc.level.getEntity(en.getKey());
            if (e == null) continue;
            Marks m = en.getValue();
            Vec3 base = e.getPosition(partial);
            java.util.Random r = new java.util.Random(m.seed);
            float left = Mth.clamp((m.until - now) / 20f, 0, 1);
            float pulse = 0.7f + 0.3f * Mth.sin(now * 0.4f);
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            for (int i = 0; i < m.count; i++) {
                double ang = r.nextDouble() * Math.PI * 2, h = 0.25 + r.nextDouble() * 0.6;
                double rad = e.getBbWidth() * 0.55 + 0.05;
                Vec3 c = base.add(Math.cos(ang) * rad, e.getBbHeight() * h, Math.sin(ang) * rad);
                Vec3 tangent = new Vec3(-Math.sin(ang), 0, Math.cos(ang));
                double tilt = (r.nextDouble() - 0.5) * 1.6;
                Vec3 along = tangent.scale(Math.cos(tilt)).add(0, Math.sin(tilt), 0).scale(0.22);
                d.ribbon(beam, List.of(c.subtract(along), c, c.add(along)), 0.03f, 0.07f, m.core, pulse * left, pulse * left, 0, 0.5f);
            }
            d.billboard(d.buffer(RelicRenderTypes.GLOW), e.getBoundingBox().getCenter().add(base.subtract(e.position())),
                    e.getBbWidth() * 0.6f + 0.1f * m.count, m.color, 0.15f * left * m.count / (float) MartialRules.REND_MAX_MARKS);
        }
        d.finish();
        buffers.endBatch();
    }
}
