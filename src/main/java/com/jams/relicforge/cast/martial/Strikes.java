package com.jams.relicforge.cast.martial;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.ControlResistance;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket.Kind;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The weapon arts: blows struck with what you hold. Sweeping Arc, Heavy Blow, Flurry, Whirlwind, Launcher, Rend,
 * Execute and Riposte.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Strikes {
    private Strikes() {}

    /** Casters whose execute just killed: their cast is refunded (Martial.consumeRefund). */
    static final Set<UUID> REFUNDS = new HashSet<>();

    // --- sweeping arc ---------------------------------------------------------------------------------

    /** Cut 140 degrees in front of you: every creature in the arc takes the weapon and the relic. */
    static void sweep(Martial.Swing s) {
        CastContext ctx = s.ctx;
        double radius = Math.max(ctx.profile().radius(), s.reach() - 0.5);
        Vec3 feet = ctx.feet();
        Vec3 dir = Martial.flatLook(ctx);
        double cos = Math.cos(Math.toRadians(70));
        List<LivingEntity> hits = Targeting.inArea(ctx, feet, radius).stream().filter(e -> {
            Vec3 to = new Vec3(e.getX() - feet.x, 0, e.getZ() - feet.z);
            return to.lengthSqr() < 1.0 || to.normalize().dot(dir) > cos;
        }).toList();
        s.pose(ArtMotion.Phase.STRIKE);
        Visuals.sweep(ctx, feet.add(0, s.caster.getBbHeight() * 0.55, 0), dir, radius);
        Vec3 point = feet.add(dir.scale(radius * 0.6));
        // The cut lands as the arm comes through.
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            boolean first = true;
            for (LivingEntity e : hits) {
                s.hit(e, s.art.weapon, s.art.relic, first ? point : null);
                first = false;
            }
        });
    }

    // --- heavy blow -----------------------------------------------------------------------------------

    /**
     * One crushing blow (the cast key was held to wind it up: the firing's intensity is the charge, 1 to 2). A full
     * charge stuns and breaks a raised shield; a favoured heavy weapon cracks the ground round the blow.
     */
    static void heavyBlow(Martial.Swing s) {
        CastContext ctx = s.ctx;
        boolean full = ctx.intensity() >= MartialRules.HEAVY_FULL;
        s.pose(ArtMotion.Phase.STRIKE);
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            double reach = s.reach();
            List<LivingEntity> hits = Martial.inFront(ctx, reach, 0.75);
            Vec3 point = hits.isEmpty() ? Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), reach) : hits.get(0).position();
            boolean first = true;
            for (LivingEntity e : hits) {
                s.hit(e, s.art.weapon, s.art.relic, first ? point : null);
                Visuals.strike(ctx, e, ctx.eye());
                if (full && e.isAlive()) {
                    if (!EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(),
                            com.jams.relicforge.stats.StatEffects.statusTicks(e, ModEffects.STUNNED.get(), MartialRules.HEAVY_STUN_TICKS), 0, false, true), s.caster);
                    if (e instanceof Player p && p.isBlocking()) p.disableShield(true);
                }
                first = false;
            }
            if (s.favoured()) {
                // The ground cracks under the blow: what stands close takes a share too.
                Vec3 ground = new Vec3(point.x, Math.floor(point.y + 0.01), point.z);
                Visuals.shockwave(ctx, ground, MartialRules.CRACK_RADIUS * (full ? 1.4 : 1));
                for (LivingEntity e : Targeting.inArea(ctx, ground, MartialRules.CRACK_RADIUS * (full ? 1.4 : 1))) {
                    if (!hits.contains(e)) s.hit(e, s.art.weapon * MartialRules.CRACK_SHARE, s.art.relic * MartialRules.CRACK_SHARE, null);
                }
            }
            sound(s.caster, SoundEvents.PLAYER_ATTACK_STRONG, full ? 0.6f : 0.8f);
            if (full) sound(s.caster, SoundEvents.ANVIL_LAND, 0.5f);
        });
    }

    // --- flurry ---------------------------------------------------------------------------------------

    /** A rain of quick blows at whatever stands in front; the last one knocks back. */
    static void flurry(Martial.Swing s) {
        CastContext ctx = s.ctx;
        int n = MartialRules.flurryHits(s.favoured());
        double weapon = s.art.weapon / MartialRules.FLURRY_HITS, relic = s.art.relic / MartialRules.FLURRY_HITS;
        s.pose(ArtMotion.Phase.STRIKE, n);
        RelicScheduler.repeat(3, n, MartialRules.FLURRY_GAP, i -> {
            if (Casters.gone(s.caster)) return;
            List<LivingEntity> hits = Martial.inFront(ctx, s.reach(), MartialRules.FRONT_DOT);
            for (LivingEntity e : hits) {
                s.hit(e, weapon, relic, i == 0 ? e.position() : null);
                if (i == n - 1 && e.isAlive()) e.knockback(1.1, s.caster.getX() - e.getX(), s.caster.getZ() - e.getZ());
            }
            if (!hits.isEmpty()) Visuals.strike(ctx, hits.get(0), ctx.eye());
            sound(s.caster, i == n - 1 ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_SWEEP, 1.3f + 0.08f * i);
        });
    }

    // --- whirlwind ------------------------------------------------------------------------------------

    /** Who is spinning, and the last tick a spin pulsed (a spin no longer pulsing has stopped). */
    private static final Map<UUID, Long> SPINNING = new HashMap<>();

    /** One pulse of a held spin: everything round you is cut; you can only walk. */
    static void whirlwind(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        long now = ctx.level().getGameTime();
        if (SPINNING.put(c.getUUID(), now) == null) {
            s.pose(ArtMotion.Phase.HOLD);
            final RelicGenome g = ctx.genome();
            // A spin that stops pulsing without its key coming up (a mob's) settles by itself.
            ArtTicker.start(age -> {
                Long last = SPINNING.get(c.getUUID());
                if (last == null) return false;
                if (Casters.gone(c) || c.level().getGameTime() - last > 8) {
                    stopSpin(c, g);
                    return false;
                }
                return true;
            });
        }
        double radius = s.reach() + (s.favoured() ? MartialRules.WHIRL_RADIUS_BONUS : 0);
        Vec3 feet = ctx.feet();
        c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 8, 1, false, false));
        double spin = (now % 12) / 12.0 * Math.PI * 2;
        Visuals.sweep(ctx, feet.add(0, c.getBbHeight() * 0.55, 0), new Vec3(Math.cos(spin), 0, Math.sin(spin)), radius);
        boolean first = true;
        for (LivingEntity e : Targeting.inArea(ctx, feet, radius)) {
            s.hit(e, s.art.weapon, s.art.relic, first ? feet : null);
            first = false;
            if (s.favoured() && e.isAlive()) {
                // A favoured spin is a vortex: it drags what it cuts inward.
                Vec3 in = feet.subtract(e.position()).multiply(1, 0, 1);
                if (in.lengthSqr() > 1) {
                    e.setDeltaMovement(e.getDeltaMovement().add(in.normalize().scale(MartialRules.WHIRL_PULL)));
                    e.hurtMarked = true;
                }
            }
        }
        sound(c, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f + 0.1f * (float) Math.sin(spin));
    }

    static void stopSpin(LivingEntity caster, RelicGenome g) {
        if (SPINNING.remove(caster.getUUID()) != null) {
            Martial.pose(caster, g, MartialArt.WHIRLWIND, ArtMotion.Phase.STOP, 0, Martial.weaponClass(caster.getMainHandItem()));
        }
    }

    // --- launcher -------------------------------------------------------------------------------------

    private record Launch(CastContext ctx, UUID target, long until) {}

    private static final Map<UUID, Launch> LAUNCHES = new HashMap<>();

    /** An uppercut that throws the creature in front into the air; sneak-cast soon after leaps up after it. */
    static void launcher(Martial.Swing s) {
        CastContext ctx = s.ctx;
        s.pose(ArtMotion.Phase.STRIKE);
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            LivingEntity t = Martial.aimed(ctx, s.reach());
            sound(s.caster, SoundEvents.PLAYER_ATTACK_STRONG, 1.1f);
            if (t == null) return;
            s.hit(t, s.art.weapon, s.art.relic, t.position());
            if (!t.isAlive() || EffectPrimitives.boss(t)) return;
            if (ControlResistance.tryResist(t, com.jams.relicforge.core.stats.ControlResist.Control.STUN, 30)) return;
            double up = s.favoured() ? MartialRules.LAUNCH_UP_FAVOURED : MartialRules.LAUNCH_UP;
            Vec3 v = new Vec3(0, up, 0).add(Martial.flatLook(ctx).scale(0.12));
            t.setDeltaMovement(v);
            t.hurtMarked = true;
            Visuals.art(ctx, Kind.ART_LAUNCH, t.position(), v, t.getBbWidth(), 1);
            if (s.caster instanceof ServerPlayer) {
                LAUNCHES.put(s.caster.getUUID(), new Launch(ctx, t.getUUID(), ctx.level().getGameTime() + MartialRules.FOLLOW_WINDOW));
            }
        });
    }

    /** True while a launch can be followed (PressBindings gives sneak-cast to it). */
    public static boolean canFollow(ServerPlayer player, RelicGenome g) {
        Launch l = LAUNCHES.get(player.getUUID());
        if (l == null || l.ctx.genome().seed() != g.seed()) return false;
        if (player.level().getGameTime() > l.until) {
            LAUNCHES.remove(player.getUUID());
            return false;
        }
        return true;
    }

    /** Leap after the launched creature and spike it back down. Free: the launch paid for it. */
    public static void follow(ServerPlayer player) {
        Launch l = LAUNCHES.remove(player.getUUID());
        if (l == null) return;
        Entity e = player.serverLevel().getEntity(l.target);
        if (!(e instanceof LivingEntity t) || !t.isAlive() || t.distanceToSqr(player) > 20 * 20) return;
        Martial.Swing s = new Martial.Swing(l.ctx, MartialArt.LAUNCHER);
        Vec3 aim = t.position().add(t.getDeltaMovement().scale(4)).add(0, t.getBbHeight() * 0.5, 0);
        Vec3 to = aim.subtract(player.position());
        Vec3 v = to.scale(1 / 4.5).add(0, 0.35, 0);
        if (v.length() > 2.2) v = v.normalize().scale(2.2);
        player.setDeltaMovement(v);
        player.hurtMarked = true;
        player.fallDistance = 0;
        sound(player, SoundEvents.ENDER_DRAGON_FLAP, 1.6f);
        Visuals.dash(l.ctx, player.position(), player.position().add(v.scale(3)));
        ArtTicker.start(age -> {
            if (Casters.gone(player) || age > MartialRules.FOLLOW_REACH_TICKS + 40) return false;
            player.fallDistance = 0;
            if (age > MartialRules.FOLLOW_REACH_TICKS) return !player.onGround(); // keep forgiving the fall until you land
            if (!t.isAlive()) return age < MartialRules.FOLLOW_REACH_TICKS;
            if (player.getBoundingBox().inflate(1.6).intersects(t.getBoundingBox())) {
                s.pose(ArtMotion.Phase.FOLLOW);
                RelicScheduler.later(2, () -> {
                    if (!t.isAlive()) return;
                    s.hit(t, s.art.weapon * MartialRules.AIR_SHARE, s.art.relic * MartialRules.AIR_SHARE, null);
                    t.setDeltaMovement(new Vec3(t.getDeltaMovement().x * 0.3, -MartialRules.SPIKE_DOWN, t.getDeltaMovement().z * 0.3));
                    t.hurtMarked = true;
                    Visuals.strike(l.ctx, t, player.getEyePosition());
                    sound(player, SoundEvents.PLAYER_ATTACK_CRIT, 0.8f);
                    Footwork.watchSlam(s, t, 20, 0.6, true);
                });
                return false;
            }
            return true;
        });
    }

    // --- rend -----------------------------------------------------------------------------------------

    private static final class Rend {
        final CastContext ctx;
        int charges;
        long until;
        final Map<Integer, Integer> marks = new HashMap<>();

        Rend(CastContext ctx, int charges, long until) {
            this.ctx = ctx;
            this.charges = charges;
            this.until = until;
        }
    }

    private static final Map<UUID, Rend> RENDS = new HashMap<>();

    /** A raking cut; the next few hits you land each leave a mark of the element. Sneak-cast ruptures them all. */
    static void rend(Martial.Swing s) {
        CastContext ctx = s.ctx;
        long now = ctx.level().getGameTime();
        Rend r = RENDS.get(s.caster.getUUID());
        int charges = s.favoured() ? MartialRules.REND_CHARGES_FAVOURED : MartialRules.REND_CHARGES;
        if (r == null || r.ctx.genome().seed() != ctx.genome().seed()) {
            r = new Rend(ctx, charges, now + MartialRules.REND_TICKS);
            RENDS.put(s.caster.getUUID(), r);
        } else {
            r.charges = charges;
            r.until = now + MartialRules.REND_TICKS;
        }
        s.pose(ArtMotion.Phase.STRIKE);
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            for (LivingEntity e : Martial.inFront(ctx, s.reach(), MartialRules.FRONT_DOT)) s.hit(e, s.art.weapon, s.art.relic, null);
            sound(s.caster, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4f);
        });
    }

    /** Melee hits by a caster with rend charges left mark what they hit. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (RENDS.isEmpty()) return;
        DamageSource src = event.getSource();
        if (!(src.getEntity() instanceof LivingEntity attacker) || src.getDirectEntity() != attacker) return;
        if (!src.is(DamageTypes.PLAYER_ATTACK) && !src.is(DamageTypes.MOB_ATTACK) && !src.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return;
        Rend r = RENDS.get(attacker.getUUID());
        if (r == null || r.charges <= 0) return;
        LivingEntity target = event.getEntity();
        if (attacker.level().getGameTime() > r.until || !Targeting.isValidTarget(r.ctx, target)) return;
        r.charges--;
        int n = Math.min(MartialRules.REND_MAX_MARKS, r.marks.merge(target.getId(), 1, Integer::sum));
        r.marks.put(target.getId(), n);
        Visuals.art(r.ctx, Kind.ART_MARK, target.position(), Vec3.ZERO, n, target.getId());
    }

    /** True while this rend relic's marks are out (PressBindings gives sneak-cast to the rupture). */
    public static boolean hasMarks(ServerPlayer player, RelicGenome g) {
        Rend r = RENDS.get(player.getUUID());
        if (r == null || r.ctx.genome().seed() != g.seed()) return false;
        if (player.level().getGameTime() > r.until + 40) {
            RENDS.remove(player.getUUID());
            return false;
        }
        return !r.marks.isEmpty();
    }

    /** Every mark ruptures at once, each for its share of a hit. */
    public static void rupture(ServerPlayer player) {
        Rend r = RENDS.remove(player.getUUID());
        if (r == null) return;
        Martial.Swing s = new Martial.Swing(r.ctx, MartialArt.REND);
        s.pose(ArtMotion.Phase.FOLLOW);
        RelicScheduler.later(3, () -> {
            for (Map.Entry<Integer, Integer> m : r.marks.entrySet()) {
                Entity e = player.serverLevel().getEntity(m.getKey());
                if (!(e instanceof LivingEntity t) || !t.isAlive() || t.distanceToSqr(player) > 32 * 32) continue;
                int n = m.getValue();
                Visuals.art(r.ctx, Kind.ART_MARK, t.position(), Vec3.ZERO, -1, t.getId());
                Visuals.rupture(r.ctx, t.getBoundingBox().getCenter(), 1.0 + 0.2 * n);
                s.hit(t, MartialRules.REND_MARK_WEAPON * n, MartialRules.REND_MARK_RELIC * n, null);
            }
            sound(player, SoundEvents.PLAYER_ATTACK_CRIT, 0.7f);
        });
    }

    // --- execute --------------------------------------------------------------------------------------

    /** A finishing blow that hits harder the more the target is hurt; a kill gives back the Stamina and the cooldown. */
    static void execute(Martial.Swing s) {
        CastContext ctx = s.ctx;
        s.pose(ArtMotion.Phase.STRIKE);
        RelicScheduler.later(7, () -> {
            if (Casters.gone(s.caster)) return;
            LivingEntity t = Martial.aimed(ctx, s.reach() + 0.5);
            sound(s.caster, SoundEvents.PLAYER_ATTACK_STRONG, 0.6f);
            if (t == null) return;
            double missing = 1 - t.getHealth() / Math.max(1e-3, t.getMaxHealth());
            double scale = MartialRules.executeScale(missing);
            s.hit(t, s.art.weapon * scale, s.art.relic * scale, t.position());
            Visuals.strike(ctx, t, ctx.eye());
            if (!t.isAlive() || t.isDeadOrDying()) {
                Visuals.rupture(ctx, t.getBoundingBox().getCenter(), 1.5);
                if (s.caster instanceof ServerPlayer p) refund(p, ctx);
            }
        });
    }

    /** The executing relic's Stamina comes back and it's ready again. */
    private static void refund(ServerPlayer p, CastContext ctx) {
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SLOTS; i++) {
                RelicGenome g = core.genome(i);
                if (g == null || g.seed() != ctx.genome().seed()) continue;
                core.setCooldown(i, 0);
                Casters.restore(p, ResourceKind.STAMINA, ctx.profile().cost());
                core.markStateDirty();
                p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.relicforge.execute_refund", g.name())
                        .withStyle(net.minecraft.ChatFormatting.GOLD), true);
                return;
            }
        });
    }

    // --- riposte --------------------------------------------------------------------------------------

    private static final class Guard {
        final CastContext ctx;
        final long until;
        long lastCounter = Long.MIN_VALUE;

        Guard(CastContext ctx, long until) {
            this.ctx = ctx;
            this.until = until;
        }
    }

    private static final Map<UUID, Guard> GUARDS = new HashMap<>();

    /** A brief guard: a blow or a shot caught in it is turned aside and answered. */
    static void riposte(Martial.Swing s) {
        CastContext ctx = s.ctx;
        int ticks = s.favoured() ? MartialRules.GUARD_TICKS_FAVOURED : MartialRules.GUARD_TICKS;
        GUARDS.put(s.caster.getUUID(), new Guard(ctx, ctx.level().getGameTime() + ticks));
        s.pose(ArtMotion.Phase.STRIKE);
        Visuals.art(ctx, Kind.ART_GUARD, ctx.hand(), ctx.look(), 0, ticks);
        sound(s.caster, SoundEvents.ARMOR_EQUIP_IRON, 1.3f);
    }

    private static Guard guard(LivingEntity e) {
        Guard g = GUARDS.get(e.getUUID());
        if (g == null) return null;
        if (e.level().getGameTime() > g.until || !e.isAlive()) {
            GUARDS.remove(e.getUUID());
            return null;
        }
        return g;
    }

    /** A melee blow into a raised guard: turned aside and answered with a counter. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (GUARDS.isEmpty()) return;
        LivingEntity defender = event.getEntity();
        Guard g = guard(defender);
        if (g == null) return;
        DamageSource src = event.getSource();
        if (!(src.getDirectEntity() instanceof LivingEntity attacker) || attacker == defender) return;
        if (src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        // Only blows from in front can be parried.
        Vec3 to = attacker.position().subtract(defender.position()).multiply(1, 0, 1);
        Vec3 facing = Vec3.directionFromRotation(0, defender.getYRot());
        if (to.lengthSqr() > 1e-4 && to.normalize().dot(facing) < -0.2) return;
        event.setCanceled(true);
        long now = defender.level().getGameTime();
        if (now - g.lastCounter < 5) return;
        g.lastCounter = now;
        Martial.Swing s = new Martial.Swing(g.ctx, MartialArt.RIPOSTE);
        s.pose(ArtMotion.Phase.FOLLOW);
        Visuals.art(g.ctx, Kind.ART_GUARD, defender.getEyePosition().add(to.normalize().scale(0.6)).add(0, -0.3, 0), to, 1, 0);
        sound(defender, SoundEvents.SHIELD_BLOCK, 1.4f);
        RelicScheduler.later(2, () -> {
            if (!attacker.isAlive() || Casters.gone(defender)) return;
            s.hit(attacker, s.art.weapon, s.art.relic, attacker.position());
            com.jams.relicforge.stats.StatEffects.critFlourish(g.ctx.level(), attacker);
            if (attacker.isAlive() && !EffectPrimitives.boss(attacker)) {
                attacker.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), MartialRules.RIPOSTE_STUN_TICKS, 0, false, true), defender);
            }
            sound(defender, SoundEvents.PLAYER_ATTACK_CRIT, 1.2f);
        });
    }

    /** A shot into a raised guard goes back the way it came, now the defender's. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onProjectile(ProjectileImpactEvent event) {
        if (GUARDS.isEmpty() || !(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity defender)) return;
        Guard g = guard(defender);
        if (g == null) return;
        Projectile p = event.getProjectile();
        if (p.getOwner() == defender) return;
        event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        p.setDeltaMovement(p.getDeltaMovement().scale(-MartialRules.REFLECT_SPEED));
        p.setOwner(defender);
        p.hurtMarked = true;
        Visuals.art(g.ctx, Kind.ART_GUARD, p.position(), p.getDeltaMovement(), 1, 0);
        sound(defender, SoundEvents.SHIELD_BLOCK, 1.7f);
    }

    // --- shared ---------------------------------------------------------------------------------------

    static void sound(LivingEntity at, net.minecraft.sounds.SoundEvent sound, float pitch) {
        RelicSounds.play(at.level(), at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 0.8f, pitch);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Martial.forget(event.getEntity());
    }

    @SubscribeEvent
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) Martial.forget(event.getEntity());
    }

    static void forget(LivingEntity e) {
        UUID id = e.getUUID();
        SPINNING.remove(id);
        LAUNCHES.remove(id);
        RENDS.remove(id);
        GUARDS.remove(id);
        REFUNDS.remove(id);
    }

    static void clear() {
        SPINNING.clear();
        LAUNCHES.clear();
        RENDS.clear();
        GUARDS.clear();
        REFUNDS.clear();
    }
}
