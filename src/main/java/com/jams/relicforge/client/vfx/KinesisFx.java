package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.kinesis.KinesisRules;
import com.jams.relicforge.core.kinesis.KinesisRules.Material;
import com.jams.relicforge.core.visual.KinesisShape;
import com.jams.relicforge.core.visual.KinesisShape.Chunk;
import com.jams.relicforge.core.visual.LiquidShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Element kinesis on the client (rf99, {@link KinesisRules}, {@link KinesisShape}). A held earth or ice mass
 * is a clump of the very blocks it tore up, drawn as real block models grinding over each other, shedding
 * chips; a water, blood or lava mass is one wobbling body of the liquid that drips. Material being pulled
 * in flies to the mass on an arc: blocks tear out of the ground with their own break dust, liquid rises in
 * a string of gouts. Let go, the mass flies and bursts: blocks scatter as physical rubble over a heave of
 * the ground, liquids splash, crown and puddle. A whip is a chain of the liquid cracking across in front.
 * Borrowed blocks grind back up into their holes when they return. Your own mass follows your aim every
 * frame rather than waiting on the server. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class KinesisFx {
    private KinesisFx() {}

    private static final RandomSource RANDOM = RandomSource.create();
    /** A mass the server hasn't spoken of for this long is let fall. */
    private static final int STALE_TICKS = 14;
    private static final int MAX = 32;

    private static final Map<Integer, Held> HELD = new HashMap<>();
    private static final List<Pull> PULLS = new ArrayList<>();
    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static final List<Lash> LASHES = new ArrayList<>();

    // --- what the server sends -----------------------------------------------------------------------

    static void mass(Fx f, Vec3 center, Vec3 b, float fill) {
        int id = (int) Math.round(b.x);
        Held h = HELD.get(id);
        if (h == null) {
            h = new Held(f, id, Material.byIndex((int) Math.round(b.z)), center);
            HELD.put(id, h);
            sound(f.level, center, h.material.solid ? SoundEvents.ROOTED_DIRT_BREAK : SoundEvents.BUCKET_FILL, 0.7f, 0.7f);
        }
        h.server = center;
        h.volume = b.y;
        h.lastUpdate = f.level.getGameTime();
        if (!ClientConfig.physicalVfx()) {
            particles(f, center, 0.4 + KinesisRules.radius(h.volume) * 0.5, 3);
        }
    }

    static void pull(Fx f, Vec3 from, Vec3 to, int casterId, int stateId) {
        Material m = KinesisRules.material(f.elements);
        BlockState state = stateId < 0 ? null : Block.stateById(stateId);
        ClientLevel level = f.level;
        BlockPos at = BlockPos.containing(from);
        if (state == null) {
            // Blood drawn out of a creature: it bursts from them and rises in a string toward the mass.
            Liquids.burst(from, 6, LiquidShape.BLOOD, LiquidShape.BLOOD.rgb());
            sound(level, from, SoundEvents.HONEY_BLOCK_BREAK, 0.7f, 0.6f);
        } else if (m.solid && state.getRenderShape() == RenderShape.MODEL) {
            // A block tearing out of the ground: its own break dust, a few chips, the crack of it going.
            level.addDestroyBlockEffect(at, state);
            for (int i = 0; i < 3; i++) {
                Rubble.throwChunk(level, state, at, from.add(Fx.jitter(0.4), 0.4, Fx.jitter(0.4)),
                        new Vec3(Fx.jitter(0.08), 0.15 + RANDOM.nextDouble() * 0.1, Fx.jitter(0.08)), 0.1f + RANDOM.nextFloat() * 0.08f, 30);
            }
            var st = state.getSoundType();
            sound(level, from, st.getBreakSound(), st.getVolume() * 0.8f, st.getPitch() * 0.7f);
        } else {
            LiquidShape.Liquid liquid = liquid(m, f.elements);
            Liquids.burst(from.add(0, 0.4, 0), 4, liquid, liquid.rgb());
            sound(level, from, m == Material.MAGMA ? SoundEvents.BUCKET_FILL_LAVA : SoundEvents.BUCKET_FILL, 0.6f, 0.8f);
        }
        if (!ClientConfig.physicalVfx()) return;
        if (PULLS.size() >= MAX * 2) PULLS.remove(0);
        PULLS.add(new Pull(f, m, from, casterId, state != null && m.solid ? state : null, level.getGameTime()));
    }

    static void release(Fx f, Vec3 to, Vec3 b) {
        int id = (int) Math.round(b.x);
        int mode = (int) Math.round(b.z);
        Held h = HELD.remove(id);
        Material m = h != null ? h.material : KinesisRules.material(f.elements);
        Vec3 from = h != null ? h.shown : from(f.level, id, KinesisRules.radius(b.y));
        List<BlockState> states = h != null ? h.states : new ArrayList<>();
        if (from == null) return;
        if (!ClientConfig.physicalVfx()) {
            particles(f, to, 1 + KinesisRules.radius(b.y), 14);
            return;
        }
        int ticks = mode == 2 ? (int) Math.max(4, Math.sqrt(2 * Math.max(0.1, from.y - to.y) / 0.08))
                : mode == 1 ? 4 : KinesisRules.flightTicks(from.distanceTo(to));
        if (mode == 0) sound(f.level, from, m.solid ? SoundEvents.GRAVEL_BREAK : SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1f, 0.6f);
        if (FLIGHTS.size() >= MAX) FLIGHTS.remove(0);
        FLIGHTS.add(new Flight(f, m, from, to, states, b.y, f.level.getGameTime(), ticks, mode));
    }

    static void whip(Fx f, Vec3 origin, Vec3 dir, float reach, int casterId) {
        Held h = HELD.remove(casterId);
        Material m = h != null ? h.material : KinesisRules.material(f.elements);
        sound(f.level, origin, SoundEvents.TRIDENT_RIPTIDE_1, 0.9f, 1.3f);
        if (!ClientConfig.physicalVfx()) return;
        if (LASHES.size() >= MAX) LASHES.remove(0);
        LASHES.add(new Lash(f, m, origin, dir, reach, f.level.getGameTime()));
    }

    /** A borrowed block grinding back up into its hole. */
    static void returned(ClientLevel level, Vec3 center, int stateId) {
        BlockState state = Block.stateById(stateId);
        if (state.isAir()) return;
        BlockPos pos = BlockPos.containing(center);
        if (state.getRenderShape() == RenderShape.MODEL) {
            if (ClientConfig.physicalVfx()) ConjuredRise.start(level, pos, state, new Vec3(0, -0.9, 0), 0, null);
            level.addDestroyBlockEffect(pos.above(), state);
            if (RANDOM.nextFloat() < 0.4f) {
                var st = state.getSoundType();
                sound(level, center, st.getPlaceSound(), st.getVolume() * 0.6f, st.getPitch() * 0.8f);
            }
        } else if (RANDOM.nextFloat() < 0.4f) {
            boolean lava = state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
            sound(level, center, lava ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY, 0.5f, 0.9f);
        }
    }

    // --- ticking -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    private static void clear() {
        HELD.clear();
        PULLS.clear();
        FLIGHTS.clear();
        LASHES.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = level.getGameTime();
        Iterator<Held> it = HELD.values().iterator();
        while (it.hasNext()) {
            Held h = it.next();
            if (now - h.lastUpdate > STALE_TICKS) {
                // The server stopped speaking of it (a lost packet, out of range): it falls where it is.
                it.remove();
                if (ClientConfig.physicalVfx()) {
                    FLIGHTS.add(new Flight(h.f, h.material, h.shown, h.f.onGround(h.shown), h.states, h.volume, now, 8, 2));
                }
                continue;
            }
            h.tick(level, now);
        }
        PULLS.removeIf(p -> {
            if (now - p.start < KinesisShape.PULL_TICKS) return false;
            Held h = HELD.get(p.casterId);
            if (h != null && p.state != null) h.states.add(p.state);
            return true;
        });
        FLIGHTS.removeIf(fl -> fl.tick(level, now));
        LASHES.removeIf(l -> l.tick(level, now));
    }

    // --- rendering -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (HELD.isEmpty() && PULLS.isEmpty() && FLIGHTS.isEmpty() && LASHES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !ClientConfig.physicalVfx()) return;
        float pt = event.getPartialTick();
        float now = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        Blocks3D blocks = new Blocks3D(mc.getBlockRenderer(), level, stack, buffers, cam);

        // Solids: real block models.
        for (Held h : HELD.values()) {
            if (h.material.solid) solidMass(blocks, h.layout(), h.states(level), h.lerp(pt), KinesisRules.radius(h.shownVolume), now, h.f.seed);
        }
        for (Pull p : PULLS) {
            if (p.state == null) continue;
            double t = (now - p.start) / KinesisShape.PULL_TICKS;
            Vec3 to = target(p);
            double[] q = KinesisShape.pull(arr(p.from), arr(to), t, 1.2);
            float s = (float) Mth.lerp(Mth.clamp(t, 0, 1), 0.95, 0.5);
            blocks.draw(p.state, new Vec3(q[0], q[1], q[2]), s, spin(p.axis, now * 0.25f));
        }
        for (Flight fl : FLIGHTS) {
            if (fl.material.solid && !fl.landed) {
                solidMass(blocks, KinesisShape.chunks(fl.f.seed, chunkCount(fl.volume)), fallbackStates(fl.states, fl.material, level, fl.from),
                        fl.at(now), KinesisRules.radius(fl.volume), now * 2.5f, fl.f.seed);
            }
        }
        blocks.end();

        // Liquids: glassy wobbling bodies.
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        PoseStack.Pose pose = stack.last();
        for (Held h : HELD.values()) {
            if (h.material.solid) continue;
            Vec3 at = h.lerp(pt);
            LiquidShape.Liquid liquid = liquid(h.material, h.f.elements);
            Liquids.drawBlob(vc, pose, cam, cam, at, KinesisRules.radius(h.shownVolume), h.shown.subtract(h.prev), now, liquid,
                    liquid.rgb(), h.f.seed, light(level, at, h.material), false);
        }
        for (Pull p : PULLS) {
            if (p.state != null) continue;
            LiquidShape.Liquid liquid = p.material == Material.BLOOD ? LiquidShape.BLOOD : liquid(p.material, p.f.elements);
            Vec3 to = target(p);
            // A string of gouts along the arc, the leading one biggest.
            for (int i = 0; i < 4; i++) {
                double t = (now - p.start) / KinesisShape.PULL_TICKS - i * 0.08;
                if (t < 0 || t > 1) continue;
                double[] q = KinesisShape.pull(arr(p.from), arr(to), t, 0.9);
                Vec3 at = new Vec3(q[0], q[1], q[2]);
                Liquids.drawBlob(vc, pose, cam, cam, at, 0.2 - i * 0.035, to.subtract(p.from).normalize().scale(0.6), now, liquid,
                        liquid.rgb(), p.f.seed + i, light(level, at, p.material), i > 1);
            }
        }
        for (Flight fl : FLIGHTS) {
            if (fl.material.solid || fl.landed) continue;
            Vec3 at = fl.at(now);
            LiquidShape.Liquid liquid = liquid(fl.material, fl.f.elements);
            Liquids.drawBlob(vc, pose, cam, cam, at, KinesisRules.radius(fl.volume), fl.velocity(), now, liquid, liquid.rgb(),
                    fl.f.seed, light(level, at, fl.material), false);
        }
        for (Lash l : LASHES) l.render(vc, pose, cam, level, now);
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    /** A solid mass: its chunks round the centre, each a real block model turning on its own axis. */
    private static void solidMass(Blocks3D blocks, List<Chunk> layout, List<BlockState> states, Vec3 center, double radius,
                                  float now, long seed) {
        if (states.isEmpty()) return;
        // The whole clump rolls slowly, so its chunks grind past each other.
        Quaternionf roll = new Quaternionf().rotateY(now * 0.04f).rotateX((float) Math.sin(now * 0.05 + seed % 7) * 0.3f);
        Vector3f off = new Vector3f();
        for (int i = 0; i < layout.size(); i++) {
            Chunk c = layout.get(i);
            roll.transform(off.set((float) c.offset()[0], (float) c.offset()[1], (float) c.offset()[2]).mul((float) radius));
            Quaternionf own = new Quaternionf().rotateAxis((float) (c.spin() * now),
                    (float) c.axis()[0], (float) c.axis()[1], (float) c.axis()[2]).premul(roll);
            blocks.draw(states.get(i % states.size()), center.add(off.x, off.y, off.z), (float) (c.scale() * radius), own);
        }
    }

    private static int chunkCount(double volume) {
        return Mth.clamp((int) Math.round(volume * 1.5), 1, KinesisShape.MAX_CHUNKS);
    }

    // --- the parts -----------------------------------------------------------------------------------

    /** A mass being held. */
    private static final class Held {
        final Fx f;
        final int casterId;
        final Material material;
        Vec3 server, shown, prev;
        double volume, shownVolume;
        long lastUpdate;
        final List<BlockState> states = new ArrayList<>();
        private List<Chunk> layout = List.of();
        private int layoutFor = -1;

        Held(Fx f, int casterId, Material material, Vec3 at) {
            this.f = f;
            this.casterId = casterId;
            this.material = material;
            this.server = this.shown = this.prev = at;
            this.lastUpdate = f.level.getGameTime();
        }

        List<Chunk> layout() {
            int n = chunkCount(shownVolume);
            if (n != layoutFor) {
                layout = KinesisShape.chunks(f.seed ^ casterId, n);
                layoutFor = n;
            }
            return layout;
        }

        List<BlockState> states(ClientLevel level) {
            return fallbackStates(states, material, level, shown);
        }

        Vec3 lerp(float pt) {
            return prev.lerp(shown, pt).add(0, Math.sin((f.level.getGameTime() + pt) * 0.15) * 0.04, 0);
        }

        void tick(ClientLevel level, long now) {
            prev = shown;
            shownVolume += (volume - shownVolume) * 0.3;
            double radius = KinesisRules.radius(shownVolume);
            Vec3 want = server;
            Player me = Minecraft.getInstance().player;
            if (me != null && me.getId() == casterId) want = hold(level, me, radius); // your own mass answers your aim at once
            shown = shown.lerp(want, 0.55);
            Vec3 under = shown.add(0, -radius * 0.8, 0);
            if (material.solid) {
                // Grit and the odd chip fall from the grinding clump.
                if (now % 5 == 0 && !states.isEmpty()) {
                    BlockState s = states.get(RANDOM.nextInt(states.size()));
                    Rubble.throwChunk(level, s, BlockPos.containing(under), under.add(Fx.jitter(radius * 0.5), 0, Fx.jitter(radius * 0.5)),
                            new Vec3(Fx.jitter(0.03), -0.02, Fx.jitter(0.03)), 0.06f + RANDOM.nextFloat() * 0.06f, 20);
                }
                if (now % 14 == 0) sound(level, shown, material == Material.ICE ? SoundEvents.GLASS_STEP : SoundEvents.GRAVEL_STEP, 0.5f, 0.5f);
            } else {
                LiquidShape.Liquid liquid = liquid(material, f.elements);
                if (now % 3 == 0) Liquids.drop(under.add(Fx.jitter(radius * 0.4), 0, Fx.jitter(radius * 0.4)), new Vec3(0, -0.02, 0),
                        0.05f + RANDOM.nextFloat() * 0.04f, liquid, liquid.rgb());
                if (material == Material.MAGMA && now % 2 == 0) {
                    level.addParticle(RANDOM.nextFloat() < 0.5f ? ParticleTypes.LARGE_SMOKE : ParticleTypes.LAVA,
                            shown.x + Fx.jitter(radius), shown.y + radius * 0.6, shown.z + Fx.jitter(radius), 0, 0.03, 0);
                }
                if (now % 20 == 0) {
                    sound(level, shown, material == Material.MAGMA ? SoundEvents.LAVA_AMBIENT : SoundEvents.WATER_AMBIENT, 0.4f, 0.8f);
                }
            }
        }
    }

    /** Something on its way into a mass. */
    private record Pull(Fx f, Material material, Vec3 from, int casterId, BlockState state, long start, Vector3f axis) {
        Pull(Fx f, Material material, Vec3 from, int casterId, BlockState state, long start) {
            this(f, material, from, casterId, state, start,
                    new Vector3f(RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f, RANDOM.nextFloat() - 0.5f).normalize());
        }
    }

    private static Vec3 target(Pull p) {
        Held h = HELD.get(p.casterId);
        return h != null ? h.shown : p.from.add(0, 2, 0);
    }

    /** A mass let go: hurled, slammed down into a wall, or dropped. */
    private static final class Flight {
        final Fx f;
        final Material material;
        final Vec3 from, to;
        final List<BlockState> states;
        final double volume;
        final long start;
        final int ticks, mode;
        boolean landed;

        Flight(Fx f, Material material, Vec3 from, Vec3 to, List<BlockState> states, double volume, long start, int ticks, int mode) {
            this.f = f;
            this.material = material;
            this.from = from;
            this.to = to;
            this.states = states;
            this.volume = volume;
            this.start = start;
            this.ticks = ticks;
            this.mode = mode;
        }

        Vec3 at(float now) {
            double t = Mth.clamp((now - start) / ticks, 0, 1);
            if (mode == 2) {
                double k = t * t; // falling: it picks up speed
                return from.lerp(to, k);
            }
            double lift = mode == 1 ? 0 : 0.05 * from.distanceTo(to);
            return from.lerp(to, t).add(0, lift * 4 * t * (1 - t), 0);
        }

        Vec3 velocity() {
            return to.subtract(from).scale(1.0 / Math.max(1, ticks));
        }

        /** True once it has landed and done its landing. */
        boolean tick(ClientLevel level, long now) {
            if (now - start < ticks) return false;
            land(level);
            return true;
        }

        private void land(ClientLevel level) {
            landed = true;
            double radius = KinesisRules.radius(volume);
            Vec3 ground = f.onGround(to);
            Vec3 dir = velocity().lengthSqr() < 1e-6 ? Vec3.ZERO : velocity().normalize();
            if (material.solid) {
                List<BlockState> pieces = fallbackStates(states, material, level, to);
                int n = Math.min(24, 4 + (int) Math.round(volume * 2));
                for (int i = 0; i < n; i++) {
                    BlockState s = pieces.get(i % pieces.size());
                    Vec3 out = Fx.randomDir().multiply(1, 0.4, 1).add(dir.scale(0.6)).normalize();
                    Rubble.throwChunk(level, s, BlockPos.containing(to), to.add(out.scale(radius * 0.4)),
                            out.scale(0.12 + RANDOM.nextDouble() * 0.15).add(0, 0.18 + RANDOM.nextDouble() * 0.12, 0),
                            (float) (0.18 + RANDOM.nextDouble() * 0.2 * radius), 60 + RANDOM.nextInt(60));
                    if (i < 6) level.addDestroyBlockEffect(BlockPos.containing(to.add(out.scale(radius))), s);
                }
                if (material == Material.ICE) {
                    for (int i = 0; i < 8; i++) {
                        Rubble.throwShard(to, Fx.randomDir().scale(0.18).add(0, 0.15, 0), 0.1f + RANDOM.nextFloat() * 0.1f, 0xBFE4FF);
                    }
                }
                Heave.start(level, ground, (float) (1.2 + radius * 1.5), (float) (0.2 + 0.2 * radius));
                var st = pieces.get(0).getSoundType();
                sound(level, to, st.getBreakSound(), 1.2f, st.getPitch() * 0.6f);
                if (volume > 6) sound(level, to, SoundEvents.GENERIC_EXPLODE, 0.5f, 1.4f);
            } else {
                LiquidShape.Liquid liquid = liquid(material, f.elements);
                Liquids.burst(to, 10 + (int) (volume * 2), liquid, liquid.rgb());
                Liquids.splash(level, ground, 0.8 + radius * 1.3, liquid, liquid.rgb(), dir);
                if (material == Material.MAGMA) {
                    for (int i = 0; i < 12; i++) {
                        level.addParticle(i % 3 == 0 ? ParticleTypes.LAVA : ParticleTypes.LARGE_SMOKE,
                                ground.x + Fx.jitter(radius * 1.5), ground.y + 0.2, ground.z + Fx.jitter(radius * 1.5), 0, 0.05, 0);
                    }
                    sound(level, to, SoundEvents.LAVA_EXTINGUISH, 1f, 0.7f);
                } else {
                    sound(level, to, material == Material.BLOOD ? SoundEvents.SLIME_SQUISH : SoundEvents.GENERIC_SPLASH, 1.1f, 0.7f);
                }
            }
        }
    }

    /** A liquid whip cracking across in front of its caster. */
    private static final class Lash {
        final Fx f;
        final Material material;
        final Vec3 origin, dir, right;
        final double reach;
        final long start;
        boolean cracked;

        Lash(Fx f, Material material, Vec3 origin, Vec3 dir, double reach, long start) {
            this.f = f;
            this.material = material;
            this.origin = origin;
            this.dir = dir;
            this.right = new Vec3(-dir.z, 0, dir.x);
            this.reach = reach;
            this.start = start;
        }

        Vec3 point(double[] p) {
            return origin.add(dir.scale(p[0])).add(right.scale(p[2])).add(0, p[1], 0);
        }

        boolean tick(ClientLevel level, long now) {
            double t = (now - start) / (double) KinesisRules.WHIP_TICKS;
            List<double[]> pts = KinesisShape.lash(Math.min(1, t), reach, KinesisRules.WHIP_HALF_ANGLE);
            LiquidShape.Liquid liquid = liquid(material, f.elements);
            if (KinesisShape.cracks(t) && !cracked) {
                cracked = true;
                Vec3 tip = point(pts.get(pts.size() - 1));
                sound(level, tip, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1f, 1.4f);
                sound(level, tip, SoundEvents.TRIDENT_HIT, 0.7f, 0.6f);
            }
            if (t >= 0.4) {
                // Drops fling off the line as it sweeps, thrown along the sweep.
                for (int k = pts.size() / 2; k < pts.size(); k += 2) {
                    Vec3 p = point(pts.get(k));
                    Liquids.drop(p, right.scale(0.15).add(dir.scale(0.05)).add(0, 0.06, 0), 0.06f + RANDOM.nextFloat() * 0.05f, liquid, liquid.rgb());
                }
            }
            if (t < 1) return false;
            // What's left of the whip falls as a spray along its line.
            for (int k = 1; k < pts.size(); k++) {
                Liquids.drop(point(pts.get(k)), new Vec3(Fx.jitter(0.04), 0.02, Fx.jitter(0.04)), 0.08f + RANDOM.nextFloat() * 0.05f, liquid, liquid.rgb());
            }
            Vec3 tip = point(pts.get(pts.size() - 1));
            Liquids.splash(level, f.onGround(tip), 1.0, liquid, liquid.rgb(), right);
            return true;
        }

        void render(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, ClientLevel level, float now) {
            double t = Mth.clamp((now - start) / KinesisRules.WHIP_TICKS, 0, 1);
            List<double[]> pts = KinesisShape.lash(t, reach, KinesisRules.WHIP_HALF_ANGLE);
            LiquidShape.Liquid liquid = liquid(material, f.elements);
            double thick = 0.16 + 0.025 * reach;
            for (int k = 0; k < pts.size(); k++) {
                double s = k / (double) (pts.size() - 1);
                Vec3 p = point(pts.get(k));
                Vec3 next = k + 1 < pts.size() ? point(pts.get(k + 1)) : p.add(p.subtract(point(pts.get(k - 1))));
                // Each bead is drawn out along the line so they run together into one rope of liquid.
                Liquids.drawBlob(vc, pose, cam, cam, p, thick * (1 - 0.6 * s), next.subtract(p).normalize().scale(1.5), now, liquid, liquid.rgb(),
                        f.seed + k, light(level, p, material), s > 0.7);
            }
        }
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** Draws block models at arbitrary places, sizes and turns, lit where they are (entity render types). */
    private static final class Blocks3D {
        final BlockRenderDispatcher dispatcher;
        final ClientLevel level;
        final PoseStack stack;
        final MultiBufferSource.BufferSource buffers;
        final Vec3 cam;
        final RandomSource random = RandomSource.create();
        final Set<RenderType> used = new HashSet<>();

        Blocks3D(BlockRenderDispatcher dispatcher, ClientLevel level, PoseStack stack, MultiBufferSource.BufferSource buffers, Vec3 cam) {
            this.dispatcher = dispatcher;
            this.level = level;
            this.stack = stack;
            this.buffers = buffers;
            this.cam = cam;
        }

        void draw(BlockState state, Vec3 center, float size, Quaternionf rot) {
            if (state.getRenderShape() != RenderShape.MODEL || size < 0.02f) return;
            stack.pushPose();
            stack.translate(center.x - cam.x, center.y - cam.y, center.z - cam.z);
            stack.mulPose(rot);
            stack.scale(size, size, size);
            stack.translate(-0.5, -0.5, -0.5);
            BakedModel model = dispatcher.getBlockModel(state);
            BlockPos at = BlockPos.containing(center);
            random.setSeed(42L);
            for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                used.add(type);
                dispatcher.renderBatched(state, at, level, stack, buffers.getBuffer(type), false, random, ModelData.EMPTY, chunkType);
            }
            stack.popPose();
        }

        void end() {
            for (RenderType type : used) buffers.endBatch(type);
        }
    }

    private static Quaternionf spin(Vector3f axis, float angle) {
        return new Quaternionf().rotateAxis(angle, axis.x, axis.y, axis.z);
    }

    /** The liquid a liquid material looks like: lava for fire, blood for blood, else the relic's own (water or corrosive). */
    static LiquidShape.Liquid liquid(Material m, List<String> elements) {
        return switch (m) {
            case MAGMA -> LiquidShape.LAVA;
            case BLOOD -> LiquidShape.BLOOD;
            default -> {
                LiquidShape.Liquid own = LiquidShape.of(elements);
                yield own == LiquidShape.CORROSIVE ? own : LiquidShape.WATER;
            }
        };
    }

    /** The blocks a solid mass shows: what it pulled in, or (if it joined the view late) the ground's look. */
    private static List<BlockState> fallbackStates(List<BlockState> states, Material m, ClientLevel level, Vec3 near) {
        if (!states.isEmpty()) return states;
        if (m == Material.ICE) return List.of(Blocks.ICE.defaultBlockState(), Blocks.PACKED_ICE.defaultBlockState());
        BlockPos g = Rubble.groundBlock(level, near.add(0, -2, 0));
        BlockState ground = g == null ? Blocks.DIRT.defaultBlockState() : level.getBlockState(g);
        return List.of(ground, Blocks.COBBLESTONE.defaultBlockState(), Blocks.DIRT.defaultBlockState());
    }

    /** Where a mass hangs for {@code me}, by the same rule the server uses (cast.Kinesis#hold). */
    private static Vec3 hold(ClientLevel level, Player me, double radius) {
        Vec3 eye = me.getEyePosition(), look = me.getLookAngle();
        Vec3 want = eye.add(look.scale(KinesisRules.holdDistance(radius)));
        BlockHitResult hit = level.clip(new ClipContext(eye, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
        if (hit.getType() == HitResult.Type.MISS) return want;
        Vec3 at = hit.getLocation().subtract(look.scale(radius));
        return at.distanceToSqr(eye) < 1 ? eye.add(look) : at;
    }

    /** Where a thrown mass starts when this client never saw it held: in front of its caster. */
    private static Vec3 from(ClientLevel level, int casterId, double radius) {
        Entity e = level.getEntity(casterId);
        if (e == null) return null;
        return e.getEyePosition().add(e.getLookAngle().scale(KinesisRules.holdDistance(radius)));
    }

    private static int light(ClientLevel level, Vec3 at, Material m) {
        return m == Material.MAGMA ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level, BlockPos.containing(at));
    }

    /** With physical effects off: a puff of the element's own particles instead of real material. */
    private static void particles(Fx f, Vec3 at, double spread, int base) {
        for (int i = 0; i < f.count(base); i++) {
            f.debris(f.look(i), 0.8f, 14 + RANDOM.nextInt(8)).setMotion(Fx.randomDir().scale(0.05 + RANDOM.nextDouble() * 0.08))
                    .spawn(f.level, at.x + Fx.jitter(spread), at.y + Fx.jitter(spread), at.z + Fx.jitter(spread));
        }
    }

    private static double[] arr(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static void sound(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        ClientSounds.play(level, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.9f + RANDOM.nextFloat() * 0.2f));
    }
}
