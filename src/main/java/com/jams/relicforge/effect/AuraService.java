package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Tenet;
import com.jams.relicforge.core.signature.TenetBook;
import com.jams.relicforge.core.signature.Tenets;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Aura signatures in play (rf121, the aura {@link Tenet}): a small field always around the bearer while
 * the relic is equipped, free and never switched off. Unlike the aura delivery (a toggled, paid zone
 * that hits everything in it with the relic's payloads once a second), it hits nothing: it changes what
 * happens within it. Enemies' blows miss (falter), their healing fails (hush), projectiles at you and your
 * allies turn aside (stillness), enemies stepping in are thrown back (repulse), and part of what an ally
 * takes comes to you instead (warden). Fields are refreshed each second from {@link TenetService}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AuraService {
    private AuraService() {}

    /** One bearer's field from one relic. */
    static final class Field {
        LivingEntity owner;
        RelicGenome genome;
        Tenet tenet;
        double boost = 1;
        long seen, outpourUntil, stillSince;
        Vec3 lastPos;
        final Map<UUID, Long> thrown = new HashMap<>();

        double reach(long now) {
            return tenet.num("reach") * (now < outpourUntil ? 2 : 1);
        }

        double value(String effect) {
            return Tenets.auraValue(tenet, effect, boost);
        }

        boolean holds(LivingEntity e, long now) {
            double r = reach(now);
            return e.level() == owner.level() && e.distanceToSqr(owner) <= r * r;
        }
    }

    /** Fields by level, then by owner, then by relic seed. */
    private static final Map<ServerLevel, Map<UUID, Map<Long, Field>>> LIVE = new WeakHashMap<>();
    /** A field not refreshed for this long is gone (its bearer unequipped it, died or left). */
    private static final int STALE = 45;
    /** Set while warden passes hurt to its bearer, so two wardens can't pass it back and forth. */
    private static boolean warding;

    /** From TenetService each second: the bearer's fields, their shapes worked out afresh. */
    static void refresh(LivingEntity e, List<RelicGenome> equipped, long now) {
        if (!(e.level() instanceof ServerLevel level)) return;
        Map<UUID, Map<Long, Field>> byOwner = LIVE.computeIfAbsent(level, k -> new HashMap<>());
        Map<Long, Field> mine = byOwner.get(e.getUUID());
        Set<Long> keep = new HashSet<>();
        boolean hiding = com.jams.relicforge.entity.MimicFacsimile.hiding(e); // no aura gives a disguised mimic away
        for (RelicGenome g : equipped) {
            Tenet t = TenetBook.awake(g);
            if (hiding || !t.is(Tenet.AURA)) continue;
            if (mine == null) mine = byOwner.computeIfAbsent(e.getUUID(), k -> new HashMap<>());
            Field f = mine.computeIfAbsent(g.seed(), k -> new Field());
            boolean fresh = f.owner == null;
            f.owner = e;
            f.genome = g;
            f.tenet = t;
            f.seen = now;
            Vec3 pos = e.position();
            if (f.lastPos == null || pos.distanceToSqr(f.lastPos) > 0.02) f.stillSince = now;
            f.lastPos = pos;
            int crowd = t.str("shape").equals("crowded") ? enemiesWithin(f, now).size() : 0;
            f.boost = Tenets.shapeBoost(t, (now - f.stillSince) / 20.0, e.getHealth() / Math.max(1, e.getMaxHealth()), crowd);
            if (fresh) ring(level, f, now);
            keep.add(g.seed());
        }
        if (mine != null) {
            mine.keySet().removeIf(k -> !keep.contains(k));
            if (mine.isEmpty()) byOwner.remove(e.getUUID());
        }
    }

    /** From TenetService on a kill: an outpouring aura doubles its reach for a while. */
    static void onKill(LivingEntity killer) {
        if (!(killer.level() instanceof ServerLevel level)) return;
        Map<UUID, Map<Long, Field>> byOwner = LIVE.get(level);
        Map<Long, Field> mine = byOwner == null ? null : byOwner.get(killer.getUUID());
        if (mine == null) return;
        long now = level.getGameTime();
        for (Field f : mine.values()) {
            if (!f.tenet.twist().equals(Tenets.OUTPOUR)) continue;
            boolean was = now < f.outpourUntil;
            f.outpourUntil = now + Tenets.OUTPOUR_SECONDS * 20L;
            if (!was) {
                ring(level, f, now);
                RelicSounds.play(level, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 1.3f);
            }
        }
    }

    // --- who stands where ---------------------------------------------------------------------------

    /** Live fields in a level (stale ones dropped). */
    private static List<Field> fields(ServerLevel level, long now) {
        Map<UUID, Map<Long, Field>> byOwner = LIVE.get(level);
        if (byOwner == null || byOwner.isEmpty()) return List.of();
        List<Field> out = new ArrayList<>();
        Iterator<Map<Long, Field>> it = byOwner.values().iterator();
        while (it.hasNext()) {
            Map<Long, Field> mine = it.next();
            mine.values().removeIf(f -> now - f.seen > STALE || f.owner.isRemoved() || !f.owner.isAlive());
            if (mine.isEmpty()) it.remove();
            else out.addAll(mine.values());
        }
        return out;
    }

    /** Fields with {@code effect} whose bearer is {@code e} or would stand up for it. */
    private static List<Field> guarding(LivingEntity e, String effect, long now) {
        if (!(e.level() instanceof ServerLevel level)) return List.of();
        List<Field> out = new ArrayList<>();
        for (Field f : fields(level, now)) {
            if (f.value(effect) > 0 && (f.owner == e || ally(f.owner, e)) && f.holds(e, now)) out.add(f);
        }
        return out;
    }

    /** Your allies: your team, your pets, and other players when neither of you is on a team. */
    static boolean ally(LivingEntity owner, @Nullable Entity e) {
        if (e == null || e == owner) return false;
        if (owner.isAlliedTo(e)) return true;
        if (e instanceof TamableAnimal pet && pet.isOwnedBy(owner)) return true;
        return owner instanceof Player && e instanceof Player p && owner.getTeam() == null && p.getTeam() == null;
    }

    /** What an aura works against: monsters and anything hunting its bearer (a creature's: what it hunts). Never players. */
    static boolean hostile(LivingEntity owner, LivingEntity e) {
        if (e == owner || !e.isAlive() || e.isSpectator() || ally(owner, e)) return false;
        if (owner instanceof Player) return !(e instanceof Player) && (e instanceof Enemy || (e instanceof Mob m && m.getTarget() == owner));
        return owner instanceof Mob om && om.getTarget() == e;
    }

    private static List<LivingEntity> enemiesWithin(Field f, long now) {
        double r = f.reach(now);
        return f.owner.level().getEntitiesOfClass(LivingEntity.class, f.owner.getBoundingBox().inflate(r),
                e -> hostile(f.owner, e) && e.distanceToSqr(f.owner) <= r * r);
    }

    // --- falter: blows from within miss ---------------------------------------------------------

    @SubscribeEvent
    public static void attack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !(victim.level() instanceof ServerLevel level)) return;
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == victim) return;
        long now = level.getGameTime();
        for (Field f : guarding(victim, "falter", now)) {
            if (attacker == f.owner || ally(f.owner, attacker) || !f.holds(attacker, now)) continue;
            if (attacker.getRandom().nextDouble() >= f.value("falter")) continue;
            event.setCanceled(true);
            Vec3 at = attacker.getEyePosition();
            Visuals.tinted(level, 0xB0B0B8, com.jams.relicforge.core.visual.PowerCue.FALTER, at, victim.getBoundingBox().getCenter(), 0, 0);
            RelicSounds.play(level, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8f, 0.7f);
            return;
        }
    }

    // --- hush: no healing within --------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void heal(LivingHealEvent event) {
        LivingEntity who = event.getEntity();
        if (!(who.level() instanceof ServerLevel level) || who.level().isClientSide()) return;
        long now = level.getGameTime();
        double hush = 0;
        for (Field f : fields(level, now)) {
            if (f.value("hush") > 0 && f.holds(who, now) && hostile(f.owner, who)) hush = Math.max(hush, f.value("hush"));
        }
        if (hush > 0) event.setAmount((float) (event.getAmount() * (1 - hush)));
    }

    // --- stillness: projectiles turn aside ---------------------------------------------------------

    private static final String STILLED = "relicforge_aura_still";

    @SubscribeEvent
    public static void projectile(ProjectileImpactEvent event) {
        Projectile proj = event.getProjectile();
        if (!(proj.level() instanceof ServerLevel level) || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity target)) return;
        // Each projectile is weighed once, however many ticks it spends against a target.
        if (proj.getPersistentData().getBoolean(STILLED)) return;
        long now = level.getGameTime();
        Entity shooter = proj.getOwner();
        for (Field f : guarding(target, "stillness", now)) {
            if (shooter == f.owner || ally(f.owner, shooter)) continue;
            proj.getPersistentData().putBoolean(STILLED, true);
            if (level.random.nextDouble() >= f.value("stillness")) return;
            event.setCanceled(true);
            proj.setDeltaMovement(proj.getDeltaMovement().scale(-0.25).add(0, 0.1, 0));
            proj.hurtMarked = true;
            Vec3 at = proj.position();
            Visuals.cue(level, f.genome, com.jams.relicforge.core.visual.PowerCue.DEFLECT, at, proj.getDeltaMovement(), 0, 0);
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.6f, 1.5f);
            return;
        }
    }

    // --- warden: an ally's hurt shared with you ---------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (warding || !(victim.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        long now = level.getGameTime();
        for (Field f : guarding(victim, "warden", now)) {
            if (f.owner == victim) continue;
            float spared = (float) (event.getAmount() * f.value("warden"));
            if (spared <= 0) continue;
            event.setAmount(event.getAmount() - spared);
            warding = true;
            try {
                f.owner.hurt(level.damageSources().magic(), (float) (spared * Tenets.WARDEN_TAKEN));
            } finally {
                warding = false;
            }
            Visuals.send(level, VfxPacket.Kind.TETHER, f.genome, f.owner.getBoundingBox().getCenter(), victim.getBoundingBox().getCenter(), 0.15f, 1);
            return;
        }
    }

    // --- repulse and the ring -------------------------------------------------------------------------

    @SubscribeEvent
    public static void levelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % 5 != 0) return;
        for (Field f : fields(level, now)) {
            if (now % 40 == 0) ring(level, f, now);
            double push = f.value("repulse");
            if (push <= 0) continue;
            f.thrown.values().removeIf(t -> now - t > Tenets.REPULSE_GAP);
            for (LivingEntity e : enemiesWithin(f, now)) {
                if (f.thrown.containsKey(e.getUUID())) continue;
                f.thrown.put(e.getUUID(), now);
                Vec3 away = e.position().subtract(f.owner.position());
                away = new Vec3(away.x, 0, away.z);
                away = away.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : away.normalize();
                e.setDeltaMovement(e.getDeltaMovement().add(away.scale(push)).add(0, 0.25, 0));
                e.hurtMarked = true;
                Visuals.send(level, VfxPacket.Kind.BURST, f.genome, e.getBoundingBox().getCenter(), e.getBoundingBox().getCenter(), 0.4f, 6);
                RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6f, 0.9f);
            }
        }
    }

    /** A faint ring on the ground at the field's edge: nothing like the aura delivery's dome. */
    private static void ring(ServerLevel level, Field f, long now) {
        if (f.owner.isInvisible()) return;
        Vec3 feet = f.owner.position().add(0, 0.1, 0);
        Visuals.send(level, VfxPacket.Kind.RING, f.genome, feet, feet, (float) f.reach(now), -1f); // below 0: the edge alone
    }
}
