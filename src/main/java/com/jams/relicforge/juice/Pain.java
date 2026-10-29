package com.jams.relicforge.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.juice.PainRules;
import com.jams.relicforge.network.JuicePacket;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Pain, server side (2026-10-29): relic damage (the {@code relicforge:variant} damage types) no longer sets off vanilla's
 * hurt shove on every hit, beam pulse and burn tick. Only single blows taking a big share of health still shove
 * ({@link PainRules#shove}); push effects that call {@code knockback} on purpose are untouched. A hurt player is told how
 * much it took and from where, and client.juice.PainClient plays that in place of vanilla's tilt and red flash. The
 * hurt sound others hear plays at most once every half second per creature.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Pain {
    private Pain() {}

    /** A relic hurt under way this tick: its source, the share of health it took and whether it was over time. */
    private static final class Hit {
        final DamageSource source;
        final long tick;
        final PainRules.Kind kind;
        double share;
        boolean shoved;

        Hit(DamageSource source, long tick, PainRules.Kind kind) {
            this.source = source;
            this.tick = tick;
            this.kind = kind;
        }
    }

    /** Relic hurts started this tick, by victim; emptied at the end of each server tick. */
    private static final Map<LivingEntity, Hit> HITS = new IdentityHashMap<>();
    /** When each creature last made its hurt sound for relic damage. */
    private static final Map<LivingEntity, Long> SOUNDED = new WeakHashMap<>();

    /** Whether {@code source} is the relic system's damage. */
    public static boolean relic(DamageSource source) {
        return source != null && source.is(ModDamageTypes.VARIANT);
    }

    /** {@code p} paid {@code share} of their maximum health for a cast: a heartbeat, never the hurt tilt. */
    public static void spent(LivingEntity p, double share) {
        if (p instanceof ServerPlayer sp && share > 0) {
            Juice.send(sp, new JuicePacket(JuicePacket.Kind.PAIN, 0, PainRules.Kind.SPEND.ordinal(), (float) share, Float.NaN));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attacked(LivingAttackEvent event) {
        LivingEntity v = event.getEntity();
        if (v.level().isClientSide) return;
        if (!relic(event.getSource())) {
            HITS.remove(v);
            return;
        }
        PainRules.Kind kind = Juice.quiet() ? PainRules.Kind.TICK : PainRules.Kind.HIT;
        HITS.put(v, new Hit(event.getSource(), v.level().getGameTime(), kind));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        LivingEntity v = event.getEntity();
        Hit hit = HITS.get(v);
        if (hit == null || hit.source != event.getSource() || event.getAmount() <= 0) return;
        hit.share = event.getAmount() / Math.max(1f, v.getMaxHealth());
        if (v instanceof ServerPlayer p) {
            int colour = PainRules.colour(hit.source.typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse(""));
            Juice.send(p, new JuicePacket(JuicePacket.Kind.PAIN, colour, hit.kind.ordinal(), (float) hit.share, from(p, hit.source)));
        }
    }

    /** World yaw from {@code p} to where the hurt came from, NaN when it has no place (or is their own). */
    private static float from(ServerPlayer p, DamageSource source) {
        if (source.getEntity() == p && source.getDirectEntity() == p) return Float.NaN;
        Vec3 at = source.getSourcePosition();
        if (at == null) return Float.NaN;
        double dx = at.x - p.getX(), dz = at.z - p.getZ();
        if (dx * dx + dz * dz < 1e-4) return Float.NaN;
        return PainRules.yaw(dx, dz);
    }

    /**
     * Vanilla's hurt shove is 0.4 along the line to the damage's attacker; when one comes from a relic hurt under way,
     * it keeps only {@link PainRules#shove}'s strength (usually none). Every shove that is let through resyncs, since relic
     * damage is no_impact and no longer does it for them.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void knockBack(LivingKnockBackEvent event) {
        LivingEntity v = event.getEntity();
        if (v.level().isClientSide) return;
        Hit hit = HITS.get(v);
        if (hit != null && !hit.shoved && hit.tick == v.level().getGameTime() && vanillaShove(event, v, hit.source)) {
            hit.shoved = true; // one hurt, one shove: a push effect right after it keeps its own
            float keep = PainRules.shove(hit.kind, hit.share);
            if (keep <= 0) {
                event.setCanceled(true);
                return;
            }
            event.setStrength(keep);
        }
        v.hurtMarked = true;
    }

    private static boolean vanillaShove(LivingKnockBackEvent event, LivingEntity v, DamageSource source) {
        if (event.getOriginalStrength() != 0.4f) return false;
        Entity by = source.getEntity();
        if (by == null) return false;
        double dx = by.getX() - v.getX(), dz = by.getZ() - v.getZ();
        if (dx * dx + dz * dz < 1.0E-4) return Math.abs(event.getOriginalRatioX()) <= 0.02 && Math.abs(event.getOriginalRatioZ()) <= 0.02;
        return event.getOriginalRatioX() == dx && event.getOriginalRatioZ() == dz;
    }

    /** A creature's hurt sound from relic damage plays at most once every {@link PainRules#FLASH_EVERY} ticks. */
    @SubscribeEvent
    public static void sound(PlayLevelSoundEvent.AtPosition event) {
        if (event.getLevel().isClientSide || HITS.isEmpty() || event.getSound() == null) return;
        String path = event.getSound().get().getLocation().getPath();
        if (!path.contains("hurt")) return;
        Vec3 at = event.getPosition();
        long now = event.getLevel().getGameTime();
        for (Map.Entry<LivingEntity, Hit> e : HITS.entrySet()) {
            LivingEntity v = e.getKey();
            if (e.getValue().tick != now || v.getX() != at.x || v.getY() != at.y || v.getZ() != at.z) continue;
            Long last = SOUNDED.get(v);
            if (!PainRules.mayRepeat(last == null ? -1 : last, now)) event.setCanceled(true);
            else SOUNDED.put(v, now);
            return;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) HITS.clear();
    }
}
