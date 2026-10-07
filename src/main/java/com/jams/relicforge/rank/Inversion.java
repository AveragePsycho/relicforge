package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Inversion set piece in play (rf118, core.rite.InversionRite): a bubble where gravity points one way
 * along an axis. Creatures and loose things inside (items, falling blocks, arrows, lit TNT) lose their own
 * gravity and fall that way instead; a creature that slams into what it falls onto takes a hit of the relic's
 * payloads. When the bubble goes, gravity comes back and whatever hung on the ceiling falls back down (and
 * takes ordinary fall damage). Players are pulled on their own client ({@code client.vfx.InversionFx}), since a
 * player's movement is theirs; the caster is never pulled. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Inversion {
    private Inversion() {}

    /** Fastest a thing falls along the bubble's gravity, blocks a tick. */
    static final double TERMINAL = 1.4;
    /** A creature landing faster than this (blocks a tick) takes a hit; the hit is full at {@link #FULL_SLAM}. */
    static final double SLAM = 0.45, FULL_SLAM = 1.1;
    /** Ticks between one creature's slams. */
    static final int SLAM_REST = 10;
    /** Ticks between the bubble's state packets. */
    static final int SYNC = 5;

    static final class Bubble {
        final CastContext ctx;
        final ServerLevel level;
        final Vec3 centre;
        final double radius;
        final Vec3 down;
        final double pull;
        final long end;
        /** Things it holds, by entity id: their own gravity before, to give back. */
        final Map<Integer, Boolean> held = new HashMap<>();
        final Map<Integer, Double> lastFall = new HashMap<>();
        final Map<Integer, Long> slammedAt = new HashMap<>();

        Bubble(CastContext ctx, Vec3 centre, double radius, Vec3 down, int ticks, double pull) {
            this.ctx = ctx;
            this.level = ctx.level();
            this.centre = centre;
            this.radius = radius;
            this.down = down;
            this.pull = pull;
            this.end = level.getGameTime() + ticks;
        }

        boolean inside(Entity e) {
            return e.getBoundingBox().getCenter().distanceToSqr(centre) <= radius * radius;
        }
    }

    private static final List<Bubble> ACTIVE = new ArrayList<>();

    /** The axis direction nearest {@code look}: where gravity points in a bubble cast that way. */
    public static Vec3 snap(Vec3 look) {
        Direction d = Direction.getNearest(look.x, look.y, look.z);
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    public static void open(CastContext ctx, Vec3 centre, double radius, Vec3 down, int ticks, double pull) {
        Bubble b = new Bubble(ctx.withIntensity(1.0), centre, radius, down, ticks, pull);
        ACTIVE.add(b);
        sync(b, ticks);
        RelicSounds.play(b.level, centre.x, centre.y, centre.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4f, 0.6f);
        RelicSounds.play(b.level, centre.x, centre.y, centre.z, SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.6f, 0.6f, 40);
    }

    /**
     * Tells clients where it is: a its centre, b the way gravity points scaled by (caster id + 2) so a client
     * can tell the caster apart, radius, and the ticks left (0 when it ends).
     */
    private static void sync(Bubble b, int ticksLeft) {
        Visuals.send(b.level, VfxPacket.Kind.INVERSION, b.ctx.genome(), b.centre, b.down.scale(b.ctx.caster().getId() + 2),
                (float) b.radius, ticksLeft);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Bubble b : List.copyOf(ACTIVE)) {
            long now = b.level.getGameTime();
            if (now >= b.end || !b.ctx.caster().isAlive() || b.level.getServer() == null) {
                close(b);
                continue;
            }
            if ((b.end - now) % SYNC == 0) sync(b, (int) (b.end - now));
            tick(b, now);
        }
    }

    private static void tick(Bubble b, long now) {
        Set<Integer> seen = new HashSet<>();
        AABB box = new AABB(b.centre, b.centre).inflate(b.radius);
        for (Entity e : b.level.getEntities((Entity) null, box, e -> e != b.ctx.caster() && !e.isSpectator())) {
            if (!b.inside(e) || e instanceof Player) continue;
            if (!(e instanceof LivingEntity) && !StillTime.hangs(e)) continue;
            if (StillTime.held(e)) continue; // stopped time wins over turned gravity
            seen.add(e.getId());
            if (!b.held.containsKey(e.getId())) {
                b.held.put(e.getId(), e.isNoGravity());
                e.setNoGravity(true);
                e.fallDistance = 0;
            }
            Vec3 v = e.getDeltaMovement();
            double fall = v.dot(b.down);
            if (fall < TERMINAL) v = v.add(b.down.scale(Math.min(b.pull, TERMINAL - fall)));
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            if (e instanceof LivingEntity living) slam(b, living, now);
        }
        // Whatever left the bubble gets its own gravity back.
        b.held.entrySet().removeIf(h -> {
            if (seen.contains(h.getKey())) return false;
            Entity e = b.level.getEntity(h.getKey());
            if (e != null) e.setNoGravity(h.getValue());
            b.lastFall.remove(h.getKey());
            return true;
        });
    }

    /** A creature that was falling fast and has just stopped hit what it fell onto. */
    private static void slam(Bubble b, LivingEntity e, long now) {
        double fall = e.getDeltaMovement().dot(b.down);
        Double before = b.lastFall.put(e.getId(), fall);
        boolean stopped = (e.horizontalCollision || e.verticalCollision) && fall < 0.15;
        if (before == null || before < SLAM || !stopped) return;
        if (now - b.slammedAt.getOrDefault(e.getId(), Long.MIN_VALUE / 2) < SLAM_REST) return;
        b.slammedAt.put(e.getId(), now);
        double worth = Math.min(1.0, 0.35 + 0.65 * (before - SLAM) / (FULL_SLAM - SLAM));
        if (Targeting.isValidTarget(b.ctx, e)) PayloadApplier.applyTo(b.ctx.withIntensity(worth), e);
        Vec3 at = e.position().add(e.getBbWidth() * 0.5 * b.down.x, e.getBbHeight() * 0.5 + e.getBbHeight() * 0.5 * b.down.y,
                e.getBbWidth() * 0.5 * b.down.z);
        Visuals.send(b.level, VfxPacket.Kind.INVERSION, b.ctx.genome(), at, b.down.scale(-1), (float) worth, -1);
        RelicSounds.play(b.level, at.x, at.y, at.z, SoundEvents.GENERIC_BIG_FALL, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void close(Bubble b) {
        ACTIVE.remove(b);
        for (var h : b.held.entrySet()) {
            Entity e = b.level.getEntity(h.getKey());
            if (e != null) e.setNoGravity(h.getValue());
        }
        sync(b, 0);
        RelicSounds.play(b.level, b.centre.x, b.centre.y, b.centre.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2f, 0.7f);
    }

    /** Whether a player-side pull applies (other systems can ask): any bubble in their level holds them. */
    public static boolean pulls(ServerPlayer p) {
        for (Bubble b : ACTIVE) if (b.level == p.level() && p != b.ctx.caster() && b.inside(p)) return true;
        return false;
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
