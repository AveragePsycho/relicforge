package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stopped time (rf118), shared by the World Stops calamity and the Stasis field set piece. Inside a
 * field, nothing but its caster moves: creatures don't tick (no steps, no AI, no breath), arrows,
 * thrown things, dropped items and falling blocks hang where they are, lit TNT holds its fuse, and other
 * players are held in place. The caster's own shots fly a block and a half and then hang too, and all of
 * it goes on its way when time starts again (Dio's knives). Blows struck at anything held are held as
 * well and land together when it ends, at {@code held} times their worth. In memory only: a field
 * outlives no restart, and an entity it held simply carries on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StillTime {
    private StillTime() {}

    /** How far the caster's own shots fly before they hang. */
    static final double SHOT_LEAVE = 1.5;

    public enum Kind { WORLD, STASIS }

    static final class Field {
        final CastContext ctx;
        final ServerLevel level;
        final Vec3 centre;
        final double radius;
        final long end;
        final double held;
        final Kind kind;
        final Runnable onEnd;
        /** Non-living things held: their motion and gravity before, to give back. */
        final Map<Integer, Hung> hung = new HashMap<>();
        /** Players held, and where. */
        final Map<UUID, Vec3> players = new HashMap<>();
        /** Damage held on each creature: total and the last source. */
        final Map<UUID, Held> blows = new HashMap<>();
        /** Creatures held right now (entity ids), for the tick cancel. */
        Set<Integer> frozen = new HashSet<>();
        long lastTick;

        Field(CastContext ctx, Vec3 centre, double radius, int ticks, double held, Kind kind, Runnable onEnd) {
            this.ctx = ctx;
            this.level = ctx.level();
            this.centre = centre;
            this.radius = radius;
            this.end = level.getGameTime() + ticks;
            this.held = held;
            this.kind = kind;
            this.onEnd = onEnd;
        }

        boolean inside(Entity e) {
            return e.getBoundingBox().getCenter().distanceToSqr(centre) <= radius * radius;
        }

        boolean exempt(Entity e) {
            return e == ctx.caster() || e.isSpectator() || (e instanceof ServerPlayer sp && sp.isCreative());
        }
    }

    record Hung(Vec3 pos, Vec3 motion, boolean noGravity) {}

    static final class Held {
        double amount;
        DamageSource source;
        LivingEntity target;
    }

    private static final List<Field> ACTIVE = new ArrayList<>();

    /** Opens a field; {@code onEnd} runs when time starts again (the World Stops' burnout). */
    public static void open(CastContext ctx, Vec3 centre, double radius, int ticks, double held, Kind kind, Runnable onEnd) {
        Field f = new Field(ctx, centre, radius, ticks, held, kind, onEnd);
        ACTIVE.add(f);
        Visuals.send(f.level, VfxPacket.Kind.STILL_OPEN, ctx.genome(), centre,
                new Vec3(ctx.caster().getId(), ticks, kind.ordinal()), (float) radius, (float) held);
        RelicSounds.play(f.level, centre.x, centre.y, centre.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, 1.6f, 0.5f);
        RelicSounds.play(f.level, centre.x, centre.y, centre.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4f, 0.5f);
        hold(f);
    }

    /** Whether anything holds this entity still right now (other systems can ask before moving it). */
    public static boolean held(Entity e) {
        for (Field f : ACTIVE) if (f.level == e.level() && f.frozen.contains(e.getId())) return true;
        return false;
    }

    // --- every tick ----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (ACTIVE.isEmpty()) return;
        if (event.phase == TickEvent.Phase.START) {
            for (Field f : List.copyOf(ACTIVE)) {
                if (f.level.getGameTime() >= f.end || !f.ctx.caster().isAlive() || f.ctx.caster().level() != f.level) close(f);
                else hold(f);
            }
            return;
        }
        for (Field f : ACTIVE) {
            pin(f);
            long left = f.end - f.level.getGameTime();
            // A deep clock beat each second, the last ones quicker.
            if (left > 0 && (left % 20 == 0 || (left < 40 && left % 10 == 0))) {
                RelicSounds.play(f.level, f.centre.x, f.centre.y, f.centre.z, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.PLAYERS,
                        1.2f, left < 40 ? 0.7f : 0.5f);
            }
        }
    }

    /** Finds what's inside and takes hold of it. */
    private static void hold(Field f) {
        Set<Integer> frozen = new HashSet<>();
        for (Entity e : f.level.getEntities((Entity) null, new AABB(f.centre, f.centre).inflate(f.radius), x -> true)) {
            if (!f.inside(e) || f.exempt(e)) continue;
            if (e instanceof ServerPlayer sp) {
                f.players.putIfAbsent(sp.getUUID(), sp.position());
                frozen.add(e.getId());
            } else if (e instanceof LivingEntity) {
                frozen.add(e.getId());
            } else if (hangs(e)) {
                // The caster's own shots get clear of their hand first.
                if (e instanceof Projectile p && p.getOwner() == f.ctx.caster()
                        && e.position().distanceTo(f.ctx.caster().getEyePosition()) < SHOT_LEAVE) continue;
                f.hung.computeIfAbsent(e.getId(), k -> new Hung(e.position(), e.getDeltaMovement(), e.isNoGravity()));
                frozen.add(e.getId());
            }
        }
        f.frozen = frozen;
    }

    static boolean hangs(Entity e) {
        return e instanceof Projectile || e instanceof ItemEntity || e instanceof FallingBlockEntity || e instanceof PrimedTnt
                || e instanceof ExperienceOrb;
    }

    /** After the entities ticked: put back anything that moved. */
    private static void pin(Field f) {
        for (Map.Entry<Integer, Hung> h : f.hung.entrySet()) {
            Entity e = f.level.getEntity(h.getKey());
            if (e == null || e.isRemoved()) continue;
            e.setNoGravity(true);
            e.setDeltaMovement(Vec3.ZERO);
            if (e.position().distanceToSqr(h.getValue().pos()) > 1e-6) e.setPos(h.getValue().pos());
            if (e instanceof PrimedTnt tnt) tnt.setFuse(tnt.getFuse() + 1);
            if (e instanceof ItemEntity item) item.setPickUpDelay(10);
        }
        for (Map.Entry<UUID, Vec3> p : f.players.entrySet()) {
            if (!(f.level.getPlayerByUUID(p.getKey()) instanceof ServerPlayer sp) || !f.frozen.contains(sp.getId())) continue;
            Vec3 at = p.getValue();
            sp.setDeltaMovement(Vec3.ZERO);
            sp.hurtMarked = true;
            if (sp.position().distanceToSqr(at) > 0.01) sp.connection.teleport(at.x, at.y, at.z, sp.getYRot(), sp.getXRot());
        }
    }

    /** A held creature doesn't tick at all: no steps, no AI, no fire burning down. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (ACTIVE.isEmpty() || e.level().isClientSide() || e instanceof ServerPlayer) return;
        if (held(e)) event.setCanceled(true);
    }

    /** Blows on anything held are held too, and land when time starts. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (ACTIVE.isEmpty()) return;
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        for (Field f : ACTIVE) {
            if (f.level != target.level() || !f.frozen.contains(target.getId())) continue;
            event.setCanceled(true);
            Held h = f.blows.computeIfAbsent(target.getUUID(), k -> new Held());
            h.amount += event.getAmount() * f.held;
            h.source = event.getSource();
            h.target = target;
            Visuals.send(f.level, VfxPacket.Kind.STILL_HIT, f.ctx.genome(), target.getBoundingBox().getCenter(),
                    event.getSource().getSourcePosition() == null ? f.ctx.caster().getEyePosition() : event.getSource().getSourcePosition(),
                    (float) Math.min(4, h.amount / 10), 0);
            RelicSounds.play(f.level, target.getX(), target.getY() + 1, target.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.9f, 0.6f);
            return;
        }
    }

    // --- time starts again ---------------------------------------------------------------------

    private static void close(Field f) {
        ACTIVE.remove(f);
        f.frozen = Set.of();
        for (Map.Entry<Integer, Hung> h : f.hung.entrySet()) {
            Entity e = f.level.getEntity(h.getKey());
            if (e == null || e.isRemoved()) continue;
            e.setNoGravity(h.getValue().noGravity());
            e.setDeltaMovement(h.getValue().motion());
            e.hurtMarked = true;
        }
        for (Held h : f.blows.values()) {
            if (h.target == null || !h.target.isAlive()) continue;
            h.target.invulnerableTime = 0;
            DamageSource src = h.source != null ? h.source : f.level.damageSources().magic();
            h.target.hurt(src, (float) h.amount);
            Visuals.send(f.level, VfxPacket.Kind.STILL_HIT, f.ctx.genome(), h.target.getBoundingBox().getCenter(),
                    h.target.getBoundingBox().getCenter(), (float) Math.min(4, h.amount / 10), 1);
        }
        Visuals.send(f.level, VfxPacket.Kind.STILL_CLOSE, f.ctx.genome(), f.centre, new Vec3(f.ctx.caster().getId(), 0, f.kind.ordinal()),
                (float) f.radius, 0);
        RelicSounds.play(f.level, f.centre.x, f.centre.y, f.centre.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.4f, 0.5f);
        RelicSounds.play(f.level, f.centre.x, f.centre.y, f.centre.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.6f, 1.7f);
        if (f.onEnd != null) f.onEnd.run();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
