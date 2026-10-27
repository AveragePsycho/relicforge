package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The movement primitives of rf204: {@code teleport} (to where a power landed, beside the creature it
 * hit, behind it, or (rf279) somewhere out of its sight) and {@code recall} (the first firing leaves an anchor, the next brings the caster
 * back to it). Each moves the caster once per firing, however many creatures the power hits, and only
 * to a spot their body fits.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Anchors {
    private Anchors() {}

    /** How far behind (or before) a creature a teleport lands. */
    static final double BESIDE = 1.4;
    /** How often an anchor shimmers while it waits. */
    static final int SHIMMER_EVERY = 10;

    private record Key(UUID caster, long relic) {}

    private record Anchor(ResourceKey<Level> dimension, Vec3 at, float yRot, float xRot, long until) {}

    private static final Map<Key, Anchor> ANCHORS = new HashMap<>();
    private static final Map<UUID, Long> MOVED = new HashMap<>();

    /** Whether the caster already moved on this firing (a power that hits five creatures moves you once). */
    private static boolean movedThisTick(LivingEntity caster) {
        long now = caster.level().getGameTime();
        if (MOVED.size() > 256) MOVED.values().removeIf(t -> t < now); // only this tick matters
        Long last = MOVED.put(caster.getUUID(), now);
        return last != null && last == now;
    }

    // --- teleport ---------------------------------------------------------------------------------

    public static void teleport(CastContext ctx, String to, @Nullable LivingEntity target, Vec3 point) {
        LivingEntity caster = ctx.caster();
        if (ctx.fromAfar()) return;
        Vec3 dest;
        float yRot = caster.getYRot(), xRot = caster.getXRot();
        switch (to) {
            case "target", "behind" -> {
                if (target == null || target == caster || target.level() != caster.level()) return;
                Vec3 back = Vec3.directionFromRotation(0, target.yBodyRot).scale(-1);
                Vec3 toward = caster.position().subtract(target.position()).multiply(1, 0, 1);
                Vec3 side = to.equals("behind") ? back : toward.lengthSqr() < 1e-4 ? back : toward.normalize();
                dest = target.position().add(side.scale(BESIDE + target.getBbWidth() / 2));
                Vec3 face = target.position().subtract(dest);
                yRot = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
            }
            case "unseen" -> {
                // rf279: away from whoever it's aimed at (the one who struck you), somewhere they can't see.
                if (target == null || target == caster || target.level() != caster.level()) return;
                dest = unseen(ctx.level(), caster, target);
                if (dest == null) return;
            }
            case "through" -> {
                // Nether/End step 7 (slip): a few blocks on through the glue, walls and all, never into a claim.
                dest = through(ctx, caster);
                if (dest == null) return;
            }
            default -> dest = point;
        }
        Vec3 fit = to.equals("through") ? dest : fit(ctx.level(), caster, dest);
        if (fit == null) return;
        // rf245: beside a creature means on its side of any wall: never through a thin wall or a pane to get there.
        if ((to.equals("target") || to.equals("behind")) && !clear(ctx.level(), caster, target.getBoundingBox().getCenter(), fit.add(0, caster.getBbHeight() / 2, 0))) return;
        if (movedThisTick(caster)) return;
        Vec3 from = caster.position();
        caster.stopRiding();
        Movement.place(caster, ctx.level(), fit, yRot, xRot);
        com.jams.relicforge.interstice.Transit.mark(caster);
        Visuals.blink(ctx, from, fit, 0.6);
        RelicSounds.play(ctx.level(), from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 1.3f);
        RelicSounds.play(ctx.level(), fit.x, fit.y, fit.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 0.9f);
    }

    /** How far a slip goes at most, and how thick a wall it steps through. */
    static final int SLIP_REACH = 6, SLIP_WALL = 4;

    /**
     * Where a slip lands: along the caster's level aim, the farthest spot within {@link #SLIP_REACH} their body fits,
     * through anything solid on the way (at most {@link #SLIP_WALL} blocks of it). Never past a block they couldn't
     * break by hand (bedrock, a claim, spawn protection, a Backrooms wall) and never in the Backrooms or the Annex.
     */
    @Nullable
    static Vec3 through(CastContext ctx, LivingEntity caster) {
        ServerLevel level = ctx.level();
        if (com.jams.relicforge.backrooms.BackroomsLevels.of(level) != null || level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return null;
        Vec3 flat = new Vec3(ctx.look().x, 0, ctx.look().z);
        if (flat.lengthSqr() < 1e-4) return null;
        flat = flat.normalize();
        Vec3 start = caster.position();
        Vec3 best = null;
        int solid = 0;
        for (int i = 1; i <= SLIP_REACH; i++) {
            Vec3 at = start.add(flat.scale(i));
            net.minecraft.core.BlockPos feet = net.minecraft.core.BlockPos.containing(at);
            boolean blocked = false;
            for (int dy = 0; dy < Math.max(1, (int) Math.ceil(caster.getBbHeight())); dy++) {
                net.minecraft.core.BlockPos p = feet.above(dy);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                if (st.getCollisionShape(level, p).isEmpty()) continue;
                blocked = true;
                if (st.getDestroySpeed(level, p) < 0 || !com.jams.relicforge.cast.Casters.mayEdit(ctx, p, null)) return best;
            }
            if (blocked && ++solid > SLIP_WALL) return best;
            if (!blocked && level.getWorldBorder().isWithinBounds(feet)
                    && level.noCollision(caster, caster.getBoundingBox().move(at.subtract(caster.position())))) best = at;
        }
        return best;
    }

    /** How far an "unseen" teleport moves the caster, and how many spots it tries. */
    static final double UNSEEN_MIN = 6, UNSEEN_MAX = 10;
    static final int UNSEEN_TRIES = 40;

    /**
     * A safe standing spot {@link #UNSEEN_MIN} to {@link #UNSEEN_MAX} blocks from the caster that {@code from} has no line of
     * sight to (neither its head nor its feet): loaded, inside the border, dry, on firm ground that doesn't hurt. Null for none.
     */
    @Nullable
    static Vec3 unseen(ServerLevel level, LivingEntity caster, LivingEntity from) {
        net.minecraft.util.RandomSource r = level.random;
        Vec3 eye = from.getEyePosition();
        net.minecraft.core.BlockPos.MutableBlockPos probe = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int i = 0; i < UNSEEN_TRIES; i++) {
            double angle = r.nextDouble() * Math.PI * 2, d = UNSEEN_MIN + r.nextDouble() * (UNSEEN_MAX - UNSEEN_MIN);
            net.minecraft.core.BlockPos column = net.minecraft.core.BlockPos.containing(caster.getX() + Math.cos(angle) * d, caster.getY(),
                    caster.getZ() + Math.sin(angle) * d);
            if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
                net.minecraft.core.BlockPos feet = column.above(dy);
                if (feet.getY() <= level.getMinBuildHeight() || feet.getY() + 2 >= level.getMaxBuildHeight()) continue;
                if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)) continue;
                if (!level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()) continue;
                probe.set(feet);
                if (net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getBlockPathTypeStatic(level, probe)
                        != net.minecraft.world.level.pathfinder.BlockPathTypes.WALKABLE) continue;
                Vec3 at = new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
                if (!level.noCollision(caster, caster.getBoundingBox().move(at.subtract(caster.position())))) continue;
                if (clear(level, caster, eye, at.add(0, caster.getEyeHeight(), 0)) || clear(level, caster, eye, at.add(0, 0.3, 0))) continue;
                return at;
            }
        }
        return null;
    }

    /** Whether nothing solid stands between two points. */
    private static boolean clear(ServerLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        return level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, caster)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** A spot near {@code at} the caster's body fits, trying a little higher and lower; null for none. */
    @Nullable
    static Vec3 fit(ServerLevel level, LivingEntity e, Vec3 at) {
        for (double dy : new double[]{0, 0.5, 1.0, -0.5, 1.5, -1.0}) {
            for (double[] d : new double[][]{{0, 0}, {0.6, 0}, {-0.6, 0}, {0, 0.6}, {0, -0.6}}) {
                Vec3 feet = at.add(d[0], dy, d[1]);
                if (level.noCollision(e, e.getBoundingBox().move(feet.subtract(e.position())))) return feet;
            }
        }
        return null;
    }

    // --- recall -----------------------------------------------------------------------------------

    public static void recall(CastContext ctx, int ticks) {
        LivingEntity caster = ctx.caster();
        if (ctx.fromAfar() || movedThisTick(caster)) return;
        ServerLevel level = ctx.level();
        Key key = new Key(caster.getUUID(), ctx.genome().seed());
        Anchor a = ANCHORS.get(key);
        long now = level.getGameTime();
        if (a != null && now < a.until && a.dimension == level.dimension()) {
            ANCHORS.remove(key);
            Statuses.end(caster, "recall:" + ctx.genome().seed());
            Vec3 fit = fit(level, caster, a.at);
            if (fit == null) return;
            Vec3 from = caster.position();
            caster.stopRiding();
            Movement.place(caster, level, fit, a.yRot, a.xRot);
            Visuals.blink(ctx, from, fit, 1.0);
            Visuals.summon(level, ctx.genome(), fit.add(0, 1, 0), true);
            RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.8f);
            RelicSounds.play(level, fit.x, fit.y, fit.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.get(), SoundSource.PLAYERS, 0.7f, 1.4f);
            return;
        }
        Anchor set = new Anchor(level.dimension(), caster.position(), caster.getYRot(), caster.getXRot(), now + Math.max(20, ticks));
        ANCHORS.put(key, set);
        Visuals.summon(level, ctx.genome(), set.at.add(0, 0.2, 0), true);
        RelicSounds.play(level, set.at.x, set.at.y, set.at.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, 0.6f, 1.5f);
        shimmer(level, ctx.genome(), key, set);
        // rf258: the anchor waiting, and its time left, on your stack row; it goes when you return or it fades.
        Statuses.show(ctx, caster, com.jams.relicforge.core.ui.LastingStatus.RECALL, (int) (set.until - now), c -> ANCHORS.get(key) == set);
    }

    /** An anchor glimmers where it waits until it's used or runs out. */
    private static void shimmer(ServerLevel level, RelicGenome genome, Key key, Anchor anchor) {
        int times = (int) Math.max(1, (anchor.until - level.getGameTime()) / SHIMMER_EVERY);
        RelicScheduler.repeat(SHIMMER_EVERY, times, SHIMMER_EVERY, i -> {
            if (ANCHORS.get(key) != anchor) return;
            if (level.getGameTime() >= anchor.until) {
                ANCHORS.remove(key);
                Visuals.summon(level, genome, anchor.at.add(0, 0.2, 0), true);
                return;
            }
            Visuals.summon(level, genome, anchor.at.add(0, 0.2, 0), false);
        });
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ANCHORS.keySet().removeIf(k -> k.caster.equals(id));
        MOVED.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ANCHORS.clear();
        MOVED.clear();
    }
}
