package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.LiquidShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Liquids (rf77): water, blood and corrosive as actual liquid. Bolts are wobbling bodies that trail a
 * tail and drip ({@link #drawBlob}, from the projectile renderer); landings throw a crown and a spray
 * of drops, spread a puddle that keeps to the block it landed on and soaks into a stain; drops that
 * land make ripples and small splats; lingering zones hold a standing pool (corrosive ones fizz).
 * Glassy shading from {@link Crystals#facet}; numbers in {@link LiquidShape}. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Liquids {
    private Liquids() {}

    private static final LiquidShape.Mesh BLOB = LiquidShape.icosphere(2), DROP = LiquidShape.icosphere(1);
    private static final int MAX_DROPS = 160, MAX_MARKS = 48;
    private static final int REACH_STEPS = 16;

    private static final List<Drop> DROPS = new ArrayList<>();
    private static final List<Mark> MARKS = new ArrayList<>();

    // --- public API ---------------------------------------------------------------------------

    /**
     * Draws one wobbling body of liquid at {@code center}, stretched along {@code vel}. Vertices are
     * written relative to {@code origin}; {@code seed} keeps each blob's wobble its own.
     */
    public static void drawBlob(VertexConsumer vc, PoseStack.Pose pose, Vec3 origin, Vec3 eye, Vec3 center, double radius, Vec3 vel,
                                float time, LiquidShape.Liquid liquid, int rgb, long seed, int light, boolean small) {
        LiquidShape.Mesh mesh = small ? DROP : BLOB;
        double speed = vel.length();
        Vec3 d = speed > 1e-6 ? vel.scale(1 / speed) : new Vec3(0, 1, 0);
        double stretch = LiquidShape.stretch(speed);
        double[] k1 = axis(seed), k2 = axis(seed * 31 + 7);
        double[][] verts = mesh.vertices();
        Vec3[] p = new Vec3[verts.length];
        for (int i = 0; i < verts.length; i++) {
            double[] v = verts[i];
            double w = small ? 1 : LiquidShape.wobble(v[0], v[1], v[2], time, k1, k2, liquid.thickness());
            Vec3 off = new Vec3(v[0], v[1], v[2]).scale(radius * w);
            double along = off.dot(d);
            off = off.add(d.scale(LiquidShape.stretchAlong(along, stretch) - along));
            p[i] = center.add(off);
        }
        for (int[] f : mesh.faces()) Crystals.facet(vc, pose, origin, eye, light, rgb, liquid.alpha(), p[f[0]], p[f[1]], p[f[2]]);
    }

    /** A drop of liquid thrown from {@code pos}; it falls and splats where it lands. */
    public static void drop(Vec3 pos, Vec3 vel, float size, LiquidShape.Liquid liquid, int rgb) {
        if (!inRange(pos)) return;
        if (DROPS.size() >= MAX_DROPS) DROPS.remove(0);
        DROPS.add(new Drop(pos, vel, size, liquid, rgb));
    }

    /** A landing of {@code size} on the ground at {@code ground}: crown, drops, a puddle and a stain. */
    public static void splash(ClientLevel level, Vec3 ground, double size, LiquidShape.Liquid liquid, int rgb, Vec3 along) {
        if (!inRange(ground)) return;
        long now = level.getGameTime();
        double[] reach = reach(level, ground, 1.2 + size * 0.6);
        int life = (int) (50 + 40 * liquid.thickness());
        addMark(new Mark(Mark.Type.STAIN, ground, scaled(reach, 1.15), now, liquid.stainTicks(), liquid, liquid.stainRgb()));
        addMark(new Mark(Mark.Type.PUDDLE, ground, reach, now, life, liquid, rgb));
        addMark(new Mark(Mark.Type.CROWN, ground, reach, now, LiquidShape.CROWN_TICKS, liquid, rgb).size(size));
        Vec3 push = along.lengthSqr() < 1e-6 ? Vec3.ZERO : new Vec3(along.x, 0, along.z).normalize().scale(0.05);
        int n = LiquidShape.drops(size, liquid.thickness());
        for (int i = 0; i < n; i++) {
            double ang = i * Math.PI * 2 / n + Fx.RANDOM.nextDouble() * 0.3;
            double out = (0.06 + Fx.RANDOM.nextDouble() * 0.07) * (1 - 0.4 * liquid.thickness());
            Vec3 vel = new Vec3(Math.cos(ang) * out, (0.16 + Fx.RANDOM.nextDouble() * 0.16) * (1 - 0.3 * liquid.thickness()), Math.sin(ang) * out).add(push);
            drop(ground.add(Math.cos(ang) * 0.3 * size, 0.1, Math.sin(ang) * 0.3 * size), vel,
                    (float) ((0.05 + Fx.RANDOM.nextDouble() * 0.06) * (0.8 + 0.4 * liquid.thickness())), liquid, rgb);
        }
    }

    /** Drops burst from a hit in the air (on a creature); they fall and splat. */
    public static void burst(Vec3 at, int count, LiquidShape.Liquid liquid, int rgb) {
        for (int i = 0; i < count; i++) {
            Vec3 vel = Fx.randomDir().scale(0.06 + Fx.RANDOM.nextDouble() * 0.1).add(0, 0.08, 0);
            drop(at.add(Fx.jitter(0.2), Fx.jitter(0.2), Fx.jitter(0.2)), vel, 0.05f + Fx.RANDOM.nextFloat() * 0.05f, liquid, rgb);
        }
    }

    /**
     * A standing pool for a lingering zone. Sending it again for the same spot keeps it full; left alone,
     * it soaks away {@code hold} ticks later and leaves a stain.
     */
    public static void pool(ClientLevel level, Vec3 ground, double radius, LiquidShape.Liquid liquid, int rgb, int hold) {
        if (!inRange(ground)) return;
        long now = level.getGameTime();
        for (Mark m : MARKS) {
            if (m.type == Mark.Type.POOL && m.center.distanceToSqr(ground) < 0.09 && now < m.born + m.life) {
                m.heldUntil = now + hold;
                // rf454: a pool fed or drawn from again (hemomancy's spilled blood) takes its new size and colour.
                double[] fresh = reach(level, ground, radius);
                System.arraycopy(fresh, 0, m.reach, 0, Math.min(fresh.length, m.reach.length));
                m.rgb = rgb;
                return;
            }
        }
        double[] reach = reach(level, ground, radius);
        Mark pool = new Mark(Mark.Type.POOL, ground, reach, now, hold + 40, liquid, rgb);
        pool.heldUntil = now + hold;
        addMark(pool);
    }

    // --- internals ------------------------------------------------------------------------------

    private static boolean inRange(Vec3 at) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return cam.distanceToSqr(at) < Rubble.RANGE * Rubble.RANGE;
    }

    private static void addMark(Mark m) {
        if (MARKS.size() >= MAX_MARKS) MARKS.remove(0);
        MARKS.add(m);
    }

    private static double[] axis(long seed) {
        java.util.Random r = new java.util.Random(seed);
        double x = r.nextGaussian(), y = r.nextGaussian(), z = r.nextGaussian(), l = Math.sqrt(x * x + y * y + z * z) + 1e-9;
        return new double[]{x / l, y / l, z / l};
    }

    private static double[] scaled(double[] reach, double k) {
        double[] out = new double[reach.length];
        for (int i = 0; i < reach.length; i++) out[i] = reach[i] * k;
        return out;
    }

    /**
     * How far a puddle at {@code ground} can spread in each of {@link #REACH_STEPS} directions, up to
     * {@code max}: it stops where the surface steps up or down, so a puddle stays on its own level
     * instead of hanging over a ledge or climbing a wall.
     */
    private static double[] reach(ClientLevel level, Vec3 ground, double max) {
        double[] out = new double[REACH_STEPS];
        for (int k = 0; k < REACH_STEPS; k++) {
            double ang = k * Math.PI * 2 / REACH_STEPS, r = 0.2;
            while (r < max) {
                double next = Math.min(max, r + 0.25);
                double x = ground.x + Math.cos(ang) * next, z = ground.z + Math.sin(ang) * next;
                double top = surface(level, x, ground.y, z);
                if (Double.isNaN(top) || Math.abs(top - ground.y) > 0.2) break;
                r = next;
            }
            out[k] = Math.max(0.2, r);
        }
        return out;
    }

    /** Top of the solid surface under (x, z) near height y, or NaN if there is none close. */
    private static double surface(ClientLevel level, double x, double y, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y + 0.6), Mth.floor(z));
        for (int i = 0; i < 3; i++) {
            BlockState s = level.getBlockState(p);
            VoxelShape shape = s.getCollisionShape(level, p);
            if (!shape.isEmpty()) return p.getY() + shape.max(Direction.Axis.Y);
            p.move(Direction.DOWN);
        }
        return Double.NaN;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            DROPS.clear();
            MARKS.clear();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            DROPS.clear();
            MARKS.clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = level.getGameTime();
        List<Drop> landed = new ArrayList<>();
        DROPS.removeIf(d -> {
            int r = d.tick(level);
            if (r == 1) landed.add(d);
            return r != 0;
        });
        for (Drop d : landed) {
            double[] reach = new double[REACH_STEPS];
            java.util.Arrays.fill(reach, d.size * 2.2);
            addMark(new Mark(Mark.Type.RIPPLE, d.pos, reach, now, 10, d.liquid, d.rgb));
            addMark(new Mark(Mark.Type.PUDDLE, d.pos, reach, now, 30 + (int) (30 * d.liquid.thickness()), d.liquid, d.rgb));
        }
        Iterator<Mark> it = MARKS.iterator();
        while (it.hasNext()) {
            Mark m = it.next();
            if (m.type == Mark.Type.POOL) {
                // A held pool stays full; once let go it soaks away over its last 40 ticks.
                if (now < m.heldUntil) m.life = (int) (m.heldUntil - m.born) + 40;
                if (m.liquid.bubbles() && Fx.RANDOM.nextFloat() < 0.35f) m.bubble(level, now);
            }
            if (now - m.born > m.life) {
                if (m.type == Mark.Type.POOL) {
                    m.type = Mark.Type.STAIN;
                    m.rgb = m.liquid.stainRgb();
                    m.born = now;
                    m.life = m.liquid.stainTicks();
                } else it.remove();
            }
        }
        for (Mark m : MARKS) m.bubbles.removeIf(b -> now - b[3] > 9);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (DROPS.isEmpty() && MARKS.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        float now = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Mark m : MARKS) m.render(level, vc, pose, cam, now);
        for (Drop d : DROPS) {
            Vec3 at = d.prev.lerp(d.pos, pt);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(at));
            drawBlob(vc, pose, cam, cam, at, d.size, d.vel, now, d.liquid, d.rgb, 0, light, true);
        }
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    // --- drops --------------------------------------------------------------------------------

    private static final class Drop {
        Vec3 pos, prev, vel;
        final float size;
        final LiquidShape.Liquid liquid;
        final int rgb;
        int age;

        Drop(Vec3 pos, Vec3 vel, float size, LiquidShape.Liquid liquid, int rgb) {
            this.pos = this.prev = pos;
            this.vel = vel;
            this.size = size;
            this.liquid = liquid;
            this.rgb = rgb;
        }

        /** 0 still falling, 1 landed on a surface (splat), 2 gone. */
        int tick(ClientLevel level) {
            prev = pos;
            if (++age > 100) return 2;
            vel = vel.add(0, -0.04 * (1 + 0.3 * liquid.thickness()), 0).scale(0.98);
            double h = size * 0.5;
            AABB box = new AABB(pos.x - h, pos.y - h, pos.z - h, pos.x + h, pos.y + h, pos.z + h);
            Vec3 moved = Entity.collideBoundingBox(null, vel, box, level, List.of());
            pos = pos.add(moved);
            // Into a pond or lava: it just joins it.
            if (!level.getFluidState(BlockPos.containing(pos)).isEmpty()) return 2;
            if (moved.y != vel.y && vel.y < 0) {
                pos = new Vec3(pos.x, pos.y - h, pos.z);
                return 1;
            }
            // A drop that hits a wall runs down it: it loses its sideways speed.
            if (moved.x != vel.x || moved.z != vel.z) vel = new Vec3(0, Math.min(vel.y, 0), 0);
            return 0;
        }
    }

    // --- marks on the ground ------------------------------------------------------------------

    private static final class Mark {
        enum Type { PUDDLE, STAIN, CROWN, RIPPLE, POOL }

        Type type;
        final Vec3 center;
        final double[] reach;
        long born;
        int life;
        final LiquidShape.Liquid liquid;
        int rgb;
        double size = 1;
        long heldUntil;
        /** Corrosive fizz: {x, y, z, born} per bubble. */
        final List<double[]> bubbles = new ArrayList<>();

        Mark(Type type, Vec3 center, double[] reach, long born, int life, LiquidShape.Liquid liquid, int rgb) {
            this.type = type;
            this.center = center;
            this.reach = reach;
            this.born = born;
            this.life = life;
            this.liquid = liquid;
            this.rgb = rgb;
        }

        Mark size(double size) {
            this.size = size;
            return this;
        }

        void bubble(ClientLevel level, long now) {
            int k = Fx.RANDOM.nextInt(REACH_STEPS);
            double ang = k * Math.PI * 2 / REACH_STEPS, rr = Math.sqrt(Fx.RANDOM.nextDouble()) * reach[k] * 0.85;
            bubbles.add(new double[]{center.x + Math.cos(ang) * rr, center.y + 0.02, center.z + Math.sin(ang) * rr, now});
            if (Fx.RANDOM.nextFloat() < 0.15f) {
                ClientSounds.play(level, center.x, center.y, center.z, SoundEvents.LAVA_POP, SoundSource.PLAYERS, 0.15f, 1.6f + Fx.RANDOM.nextFloat() * 0.3f);
            }
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float now) {
            float age = now - born;
            if (age < 0) return;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(center.x, center.y + 0.5, center.z));
            switch (type) {
                case STAIN -> {
                    float fade = 1 - Mth.clamp((age - life * 0.6f) / (life * 0.4f), 0, 1);
                    float grow = Mth.clamp(age / 6f, 0, 1);
                    surfaceFan(vc, pose, cam, light, 1.0 * grow, 0.006, liquid.stainAlpha() * fade, false);
                }
                case PUDDLE -> {
                    double maxR = 1;
                    double r = LiquidShape.puddleRadius(age, maxR, life);
                    if (r > 0.01) surfaceFan(vc, pose, cam, light, r, 0.014 + liquid.thickness() * 0.01, liquid.alpha() * 0.85f, true);
                }
                case POOL -> {
                    float soak = now < heldUntil ? 1 : 1 - Mth.clamp((now - heldUntil) / 40f, 0, 1);
                    double r = Mth.clamp(age / 8f, 0, 1) * soak;
                    if (r > 0.01) surfaceFan(vc, pose, cam, light, r, 0.02, liquid.alpha() * 0.8f, true);
                    for (double[] b : bubbles) {
                        float ba = now - (float) b[3];
                        double br = 0.03 + 0.05 * Mth.clamp(ba / 8f, 0, 1);
                        drawBlob(vc, pose, cam, cam, new Vec3(b[0], b[1], b[2]), br, Vec3.ZERO, now, liquid,
                                lighten(rgb), 0, light, true);
                    }
                }
                case CROWN -> {
                    double[] c = LiquidShape.crown(age, size, liquid.thickness());
                    if (c != null) crown(vc, pose, cam, light, c);
                }
                case RIPPLE -> {
                    float k = Mth.clamp(age / life, 0, 1);
                    double r = reach[0] * (0.4 + k * 1.4);
                    ring(vc, pose, cam, light, r, r + 0.04, 0.03, lighten(rgb), 0.5f * (1 - k));
                }
            }
        }

        /** The puddle's surface: a fan out to each direction's reach (times {@code k}), its edge rippling. */
        private void surfaceFan(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, double k, double lift, float alpha, boolean glossy) {
            if (alpha < 0.01f) return;
            Vec3 c = center.add(0, lift, 0);
            double t = born * 0.37;
            for (int i = 0; i < REACH_STEPS; i++) {
                int j = (i + 1) % REACH_STEPS;
                double a0 = i * Math.PI * 2 / REACH_STEPS, a1 = j * Math.PI * 2 / REACH_STEPS;
                double r0 = reach[i] * k * (1 + 0.08 * Math.sin(a0 * 5 + t)), r1 = reach[j] * k * (1 + 0.08 * Math.sin(a1 * 5 + t));
                Vec3 p0 = c.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), p1 = c.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1);
                if (glossy) {
                    Crystals.facet(vc, pose, cam, light, rgb, alpha, c, p0, p1);
                } else {
                    flat(vc, pose, cam, light, rgb, alpha, c, p0, p1, p1);
                }
            }
        }

        private void crown(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, double[] c) {
            int segs = 18;
            for (int i = 0; i < segs; i++) {
                double a0 = i * Math.PI * 2 / segs, a1 = (i + 1) * Math.PI * 2 / segs;
                Vec3 b0 = center.add(Math.cos(a0) * c[0], 0.03, Math.sin(a0) * c[0]), b1 = center.add(Math.cos(a1) * c[0], 0.03, Math.sin(a1) * c[0]);
                Vec3 t0 = center.add(Math.cos(a0) * c[1], c[2], Math.sin(a0) * c[1]), t1 = center.add(Math.cos(a1) * c[1], c[2], Math.sin(a1) * c[1]);
                Crystals.facet(vc, pose, cam, light, rgb, liquid.alpha() * 0.85f, b0, b1, t1, t0);
            }
        }

        private void ring(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, double r0, double r1, double lift, int colour, float alpha) {
            if (alpha < 0.01f) return;
            int segs = 14;
            Vec3 c = center.add(0, lift, 0);
            for (int i = 0; i < segs; i++) {
                double a0 = i * Math.PI * 2 / segs, a1 = (i + 1) * Math.PI * 2 / segs;
                flat(vc, pose, cam, light, colour, alpha,
                        c.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), c.add(Math.cos(a1) * r0, 0, Math.sin(a1) * r0),
                        c.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1), c.add(Math.cos(a0) * r1, 0, Math.sin(a0) * r1));
            }
        }

        private static void flat(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, int light, int rgb, float alpha, Vec3... p) {
            for (Vec3 q : p) {
                Crystals.vertex(vc, pose, q.x - cam.x, q.y - cam.y, q.z - cam.z,
                        ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha, light, Crystals.UP);
            }
        }
    }

    static int lighten(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return (r + (255 - r) / 2) << 16 | (g + (255 - g) / 2) << 8 | (b + (255 - b) / 2);
    }
}
