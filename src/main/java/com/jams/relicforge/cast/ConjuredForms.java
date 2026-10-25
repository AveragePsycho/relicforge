package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.compat.BetterCombatCompat;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.item.ConjuredItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What each conjured form does when used: weapon hits and their form effects (flurry, cleave,
 * shockwave, finisher), the bow, the returning chakram, shield bashes and thrown charges, plus
 * the form motifs that ride on them (momentum, riposte, ricochet, volley, aftershock, tether).
 * Every number lives in core.conjure.ConjuredSpec, which the explanation reads too.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ConjuredForms {
    private ConjuredForms() {}

    /** Hits in a row (within ConjuredSpec.STREAK_WINDOW ticks of each other), per player. */
    private static final class Streak {
        long last;
        int count;
        /** The tick of the current swing: one swing can hit several creatures (Better Combat sweeps). */
        long swingTick = Long.MIN_VALUE;
        float swingCharge = 1f;
        /** Ticks since the hit before this swing (katana: a long gap means it was sheathed). */
        long swingGap = Long.MAX_VALUE;
        /** Rapier: hits in a row on the same creature. */
        UUID lastTarget;
        int sameTarget;
    }

    private static final Map<UUID, Streak> STREAKS = new HashMap<>();
    /** Attack charge (0..1) captured before vanilla resets it, per player. */
    private static final Map<UUID, Float> ATTACK_CHARGE = new HashMap<>();
    private static final Map<UUID, Long> LAST_BASH = new HashMap<>();

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) ATTACK_CHARGE.put(p.getUUID(), p.getAttackStrengthScale(0.5f));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STREAKS.remove(id);
        ATTACK_CHARGE.remove(id);
        LAST_BASH.remove(id);
        LAST_HOOK.remove(id);
    }

    /** A mob caster leaving takes its streaks with it. */
    public static void forget(UUID id) {
        STREAKS.remove(id);
        ATTACK_CHARGE.remove(id);
        LAST_BASH.remove(id);
        LAST_HOOK.remove(id);
    }

    private static CastContext context(LivingEntity p, ItemStack stack, double intensity) {
        RelicGenome g = ConjuredItem.genome(stack).orElseThrow();
        return CastContext.of(p, g, intensity * ConjuredItem.power(stack));
    }

    /** Payload damage lands a tick after the weapon's, past its invulnerability frames. */
    private static void deliver(CastContext ctx, LivingEntity target) {
        RelicScheduler.later(1, () -> {
            if (!target.isAlive() || ctx.caster().isRemoved()) return;
            target.invulnerableTime = 0;
            EffectRunner.resolve(ctx, List.of(target), target.position());
        });
    }

    private static void deliver(CastContext ctx, List<LivingEntity> targets, Vec3 point) {
        if (targets.isEmpty()) return;
        RelicScheduler.later(1, () -> {
            if (ctx.caster().isRemoved()) return;
            List<LivingEntity> alive = targets.stream().filter(LivingEntity::isAlive).toList();
            for (LivingEntity t : alive) t.invulnerableTime = 0;
            EffectRunner.resolve(ctx, alive, point);
        });
    }

    // --- melee ------------------------------------------------------------------------------

    /** A melee hit with a conjured weapon, by a player or a relic-bearing mob. */
    public static void meleeHit(LivingEntity p, ItemStack stack, LivingEntity target) {
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return;
        // The weapon's trick (rf242: a form written as data may have another weapon's, FormSpec): dispatched as that weapon's.
        String form = com.jams.relicforge.core.conjure.FormSpec.TRICKS.getOrDefault(spec.trick(), "");
        long now = p.level().getGameTime();
        Streak streak = STREAKS.computeIfAbsent(p.getUUID(), k -> new Streak());
        // Every creature a swing hits gets the relic, but the swing counts once towards streaks
        // and its form effect (flurry, shockwave, finisher) goes off once.
        boolean firstOfSwing = streak.swingTick != now;
        if (firstOfSwing) {
            streak.swingTick = now;
            streak.swingCharge = ATTACK_CHARGE.getOrDefault(p.getUUID(), 1f);
            streak.swingGap = streak.count == 0 ? Long.MAX_VALUE : now - streak.last;
            streak.count = now - streak.last <= ConjuredSpec.STREAK_WINDOW ? streak.count + 1 : 1;
            streak.last = now;
            boolean same = target.getUUID().equals(streak.lastTarget) && streak.swingGap <= ConjuredSpec.STREAK_WINDOW;
            streak.sameTarget = same ? streak.sameTarget + 1 : 1;
            streak.lastTarget = target.getUUID();
        }
        ATTACK_CHARGE.remove(p.getUUID());
        float charge = streak.swingCharge;
        // A spammed swing delivers little, as in vanilla: 20% plus 80% of the charge squared.
        double swing = 0.2 + 0.8 * charge * charge;

        double intensity = spec.hitIntensity() * swing;
        RelicGenome g = ConjuredItem.genome(stack).orElseThrow();
        if (g.activeMotifs().contains("momentum")) {
            intensity *= 1 + Math.min(ConjuredSpec.MOMENTUM_MAX, ConjuredSpec.MOMENTUM_STEP * (streak.count - 1));
        }
        boolean finisher = form.equals("gauntlet") && streak.count % ConjuredSpec.COMBO_HITS == 0;
        if (finisher) intensity *= ConjuredSpec.COMBO_MULTIPLIER;
        boolean full = charge >= ConjuredSpec.FULL_SWING;
        // rf84 forms: the tricks that change how hard this hit lands.
        boolean backstab = form.equals("dagger") && behind(p, target);
        boolean draw = form.equals("katana") && firstOfSwing && streak.swingGap >= ConjuredSpec.SHEATHE_TICKS;
        boolean thrust = form.equals("rapier") && streak.sameTarget % ConjuredSpec.THRUST_EVERY == 0;
        boolean braced = form.equals("halberd") && comingAt(target, p);
        // rf252: the sai pins every third hit in a row on one creature.
        boolean pin = form.equals("pin") && streak.sameTarget % ConjuredSpec.PIN_EVERY == 0;
        if (backstab) intensity *= ConjuredSpec.BACKSTAB_MULTIPLIER;
        if (draw) intensity *= ConjuredSpec.DRAW_MULTIPLIER;
        if (thrust) intensity *= ConjuredSpec.THRUST_MULTIPLIER;
        if (braced) intensity *= ConjuredSpec.BRACE_MULTIPLIER;
        if (pin) intensity *= ConjuredSpec.PIN_MULTIPLIER;

        CastContext ctx = context(p, stack, intensity);
        if (!Targeting.isValidTarget(ctx, target)) return;
        Visuals.strike(ctx, target, p.getEyePosition());
        deliver(ctx, target);

        Vec3 at = target.position();
        if (backstab || thrust) {
            p.level().playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1f, backstab ? 0.8f : 1.4f);
            Visuals.burst(ctx, target.getBoundingBox().getCenter(), 8);
            ownSound(ctx, at);
        }
        if (pin) pin(ctx, p, target);
        if (form.equals("scythe")) reap(p, ctx, target);
        if (!firstOfSwing) return;
        switch (form) {
            case "greatsword" -> {
                if (full) {
                    rift(ctx, p, target);
                    ownSound(ctx, at);
                }
            }
            case "katana" -> {
                if (draw) {
                    drawCut(ctx, p, target);
                    ownSound(ctx, at);
                }
            }
            case "hook" -> {
                if (full) hook(ctx, p, target);
            }
            case "scythe" -> {
                if (BetterCombatCompat.loaded() && spec.form().equals("scythe")) break; // Better Combat's scythe swing already reaps the arc
                CastContext arc = ctx.withIntensity(ctx.intensity() * ConjuredSpec.REAP_SHARE);
                Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
                List<LivingEntity> others = others(Targeting.inArea(arc, p.position(), ConjuredSpec.REAP_RADIUS), target)
                        .stream().filter(e -> e.position().subtract(p.position()).multiply(1, 0, 1).normalize().dot(look) > -0.4).toList();
                for (LivingEntity e : others) reap(p, arc, e);
                Visuals.sweep(arc, p.position().add(0, p.getBbHeight() * 0.45, 0), look, ConjuredSpec.REAP_RADIUS);
                ownSound(ctx, at);
                deliver(arc, others, at);
            }
            case "mace" -> {
                if (full) {
                    if (!EffectPrimitives.boss(target)) {
                        target.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.STUNNED.get(),
                                ConjuredSpec.CRUSH_STUN_TICKS, 0, false, true), p);
                    }
                    Visuals.shockwave(ctx, at, 1.5);
                    p.level().playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 0.7f);
                    ownSound(ctx, at);
                }
            }
            case "halberd" -> {
                if (braced) {
                    Vec3 push = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
                    target.setDeltaMovement(push.x * 1.2, 0.35, push.z * 1.2);
                    target.hurtMarked = true;
                    p.level().playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1f, 0.6f);
                    Visuals.strike(ctx, target, p.getEyePosition());
                    ownSound(ctx, at);
                }
            }
            case "blade" -> {
                if (streak.count % ConjuredSpec.FLURRY_EVERY == 0) {
                    CastContext sweep = ctx.withIntensity(ctx.intensity() * ConjuredSpec.FLURRY_SHARE);
                    List<LivingEntity> others = others(Targeting.around(sweep, target.getBoundingBox().getCenter(), ConjuredSpec.FLURRY_RADIUS), target);
                    Visuals.sweep(sweep, target.getBoundingBox().getCenter(), p.getLookAngle(), ConjuredSpec.FLURRY_RADIUS);
                    ownSound(ctx, at);
                    deliver(sweep, others, at);
                }
            }
            case "greataxe" -> {
                if (BetterCombatCompat.loaded() && spec.form().equals("greataxe")) break; // Better Combat's double-axe swing already cuts the arc
                CastContext cleave = ctx.withIntensity(ctx.intensity() * ConjuredSpec.CLEAVE_SHARE);
                Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
                List<LivingEntity> others = others(Targeting.inArea(cleave, p.position(), ConjuredSpec.CLEAVE_RADIUS + spec.reachBonus()), target)
                        .stream().filter(e -> e.position().subtract(p.position()).multiply(1, 0, 1).normalize().dot(look) > 0.3).toList();
                Visuals.sweep(cleave, p.position().add(0, p.getBbHeight() * 0.55, 0), look, ConjuredSpec.CLEAVE_RADIUS);
                ownSound(ctx, at);
                deliver(cleave, others, at);
            }
            case "hammer" -> {
                shockwave(ctx, target, at, ConjuredSpec.SHOCKWAVE_RADIUS, ConjuredSpec.SHOCKWAVE_SHARE);
                ownSound(ctx, at);
            }
            case "gauntlet" -> {
                if (finisher) {
                    Vec3 push = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
                    target.push(push.x * 1.1, 0.4, push.z * 1.1);
                    target.hurtMarked = true;
                    Visuals.shockwave(ctx, at, 2.0);
                    com.jams.relicforge.effect.RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1f, 0.6f);
                    ownSound(ctx, at);
                }
            }
            default -> {}
        }
        if (g.activeMotifs().contains("aftershock") && heavy(g.form())) {
            aftershock(ctx, at);
        }
    }

    // --- rf252: the forms written as data -------------------------------------------------------

    /** Last hook per wielder, so a kusarigama can't haul something in on every swing. */
    private static final Map<UUID, Long> LAST_HOOK = new HashMap<>();

    /**
     * The sound a form written as data plays at its own moment (FormSpec "sound"): its trick going off, a throw leaving
     * the hand, a trap springing. A built-in form has none beyond its trick's own.
     */
    public static void ownSound(CastContext ctx, Vec3 at) {
        ownSound(ctx.level(), ctx.genome(), at, 1f);
    }

    public static void ownSound(net.minecraft.world.level.Level level, RelicGenome g, Vec3 at, float volume) {
        if (!g.hasForm()) return;
        String id = com.jams.relicforge.core.conjure.FormSpec.soundOf(com.jams.relicforge.RelicContent.pool(), g.form());
        net.minecraft.resources.ResourceLocation rl = id.isEmpty() ? null : net.minecraft.resources.ResourceLocation.tryParse(id);
        if (rl == null) return;
        net.minecraft.sounds.SoundEvent sound = net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (sound == null) sound = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(rl); // a pack's own sound, by its sounds.json alone
        float pitch = 0.92f + 0.16f * level.getRandom().nextFloat();
        com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /**
     * Kusarigama: a full swing throws the chain round the creature and hauls it in to stand in front of you, slowed for
     * a moment. Not a boss, and only so often.
     */
    private static void hook(CastContext ctx, LivingEntity p, LivingEntity target) {
        long now = p.level().getGameTime();
        Long last = LAST_HOOK.get(p.getUUID());
        if (last != null && now - last < ConjuredSpec.HOOK_COOLDOWN) return;
        LAST_HOOK.put(p.getUUID(), now);
        Vec3 hand = Targeting.handPos(p);
        Visuals.tether(ctx, hand, target.getBoundingBox().getCenter());
        ownSound(ctx, target.position());
        if (EffectPrimitives.boss(target)) return;
        Vec3 pull = p.position().subtract(target.position()).multiply(1, 0, 1);
        double d = pull.length();
        if (d > ConjuredSpec.HOOK_STOP) {
            Vec3 v = pull.normalize().scale(Math.min(1.5, 0.3 + (d - ConjuredSpec.HOOK_STOP) * 0.32));
            target.setDeltaMovement(v.x, 0.3, v.z);
            target.hurtMarked = true;
        }
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.HOOK_SLOW_TICKS, 2, false, true), p);
    }

    /** Sai: the third hit in a row on one creature catches it between the tines and pins it where it stands. */
    private static void pin(CastContext ctx, LivingEntity p, LivingEntity target) {
        Vec3 c = target.getBoundingBox().getCenter();
        Visuals.burst(ctx, c, 10);
        Visuals.tether(ctx, target.position().add(0, 0.05, 0), c);
        ownSound(ctx, c);
        if (EffectPrimitives.boss(target)) return;
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.PIN_TICKS, 6, false, true), p);
        target.setDeltaMovement(0, Math.min(0, target.getDeltaMovement().y), 0);
        target.hurtMarked = true;
    }

    /**
     * The forms aftershock rides on: the heavy swingers, by the relic's own form's "heavy" tag, so a data form
     * made like a light weapon (nodachi, like a katana) still counts when it says it's heavy.
     */
    static boolean heavy(String form) {
        return com.jams.relicforge.RelicContent.pool().get(com.jams.relicforge.core.axis.AxisType.FORM, form)
                .map(e -> e.provides().contains("heavy")).orElse(false);
    }

    /** Dagger: the target has its back to you. */
    private static boolean behind(LivingEntity p, LivingEntity target) {
        Vec3 toTarget = target.position().subtract(p.position()).multiply(1, 0, 1);
        if (toTarget.lengthSqr() < 1e-4) return false;
        Vec3 facing = Vec3.directionFromRotation(0, target.getYHeadRot());
        return facing.dot(toTarget.normalize()) > ConjuredSpec.BACKSTAB_DOT;
    }

    /** Halberd: the target is moving at you. */
    private static boolean comingAt(LivingEntity target, LivingEntity p) {
        Vec3 toMe = p.position().subtract(target.position()).multiply(1, 0, 1);
        if (toMe.lengthSqr() < 1e-4) return false;
        Vec3 v = target.getDeltaMovement().multiply(1, 0, 1);
        return v.dot(toMe.normalize()) > ConjuredSpec.BRACE_SPEED;
    }

    /**
     * Greatsword: a full-strength swing tears a rift along the ground straight ahead, a block a tick,
     * the turf heaving and breaking where it runs; everything it passes under is hit once.
     */
    private static void rift(CastContext ctx, LivingEntity p, LivingEntity target) {
        Vec3 dir = p.getLookAngle().multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        Vec3 d = dir.normalize();
        Vec3 start = p.position().add(d.scale(1.0));
        CastContext rift = ctx.withIntensity(ctx.intensity() * ConjuredSpec.RIFT_SHARE);
        Set<LivingEntity> hit = new HashSet<>();
        hit.add(target);
        int steps = (int) ConjuredSpec.RIFT_LENGTH;
        ctx.level().playSound(null, start.x, start.y, start.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
        RelicScheduler.repeat(1, steps, 1, i -> {
            if (ctx.caster().isRemoved()) return;
            Vec3 at = start.add(d.scale(i + 1));
            Visuals.shockwave(rift, at, ConjuredSpec.RIFT_WIDTH);
            List<LivingEntity> cut = Targeting.inArea(rift, at, ConjuredSpec.RIFT_WIDTH).stream().filter(hit::add).toList();
            for (LivingEntity e : cut) {
                e.push(0, 0.3, 0);
                e.hurtMarked = true;
            }
            if (!cut.isEmpty()) deliver(rift, cut, at);
        });
    }

    /** Katana: the draw cut runs on through the target to whoever stands behind it in line. */
    private static void drawCut(CastContext ctx, LivingEntity p, LivingEntity target) {
        Vec3 dir = target.position().subtract(p.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        Vec3 d = dir.normalize();
        Vec3 from = target.position();
        List<LivingEntity> behind = others(Targeting.around(ctx, from.add(d.scale(ConjuredSpec.DRAW_THROUGH / 2)), ConjuredSpec.DRAW_THROUGH), target)
                .stream().filter(e -> {
                    Vec3 rel = e.position().subtract(from).multiply(1, 0, 1);
                    double along = rel.dot(d);
                    return along > 0 && along <= ConjuredSpec.DRAW_THROUGH && rel.subtract(d.scale(along)).length() < 1.0;
                }).toList();
        Vec3 c = target.getBoundingBox().getCenter();
        Visuals.line(ctx, c.subtract(d.scale(1.5)), c.add(d.scale(ConjuredSpec.DRAW_THROUGH)), 3);
        p.level().playSound(null, c.x, c.y, c.z, SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6f, 1.8f);
        deliver(ctx, behind, c);
    }

    /** Scythe: whatever it reaps is dragged a step toward you, and if it dies of the cut you're healed. */
    private static void reap(LivingEntity p, CastContext ctx, LivingEntity e) {
        Vec3 pull = p.position().subtract(e.position()).multiply(1, 0, 1);
        if (pull.lengthSqr() > 1.5 * 1.5 && !EffectPrimitives.boss(e)) {
            Vec3 v = pull.normalize().scale(ConjuredSpec.REAP_PULL);
            e.push(v.x, 0.05, v.z);
            e.hurtMarked = true;
        }
        RelicScheduler.later(3, () -> {
            if (!e.isAlive() && p.isAlive()) {
                p.heal(ConjuredSpec.REAP_HEAL);
                Visuals.heal(ctx, p);
            }
        });
    }

    /** Hammer: the ground ripples out from the target, hitting everything else in reach and lifting it. */
    private static void shockwave(CastContext ctx, LivingEntity target, Vec3 at, double radius, double share) {
        CastContext wave = ctx.withIntensity(ctx.intensity() * share);
        List<LivingEntity> others = others(Targeting.inArea(wave, at, radius), target);
        for (LivingEntity e : others) {
            e.push(0, 0.35, 0);
            e.hurtMarked = true;
        }
        Visuals.shockwave(wave, at, radius);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.35f, 1.6f);
        deliver(wave, others, at);
    }

    /** aftershock: a second, weaker ring a second later where the first one landed. */
    public static void aftershock(CastContext ctx, Vec3 at) {
        RelicScheduler.later(ConjuredSpec.AFTERSHOCK_DELAY, () -> {
            if (ctx.caster().isRemoved()) return;
            CastContext wave = ctx.withIntensity(ctx.intensity() * ConjuredSpec.AFTERSHOCK_SHARE);
            List<LivingEntity> hit = Targeting.inArea(wave, at, ConjuredSpec.AFTERSHOCK_RADIUS);
            Visuals.shockwave(wave, at, ConjuredSpec.AFTERSHOCK_RADIUS);
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundSource.PLAYERS, 0.4f, 1.4f);
            for (LivingEntity e : hit) e.invulnerableTime = 0;
            EffectRunner.resolve(wave, hit, at);
        });
    }

    private static List<LivingEntity> others(List<LivingEntity> list, LivingEntity except) {
        return list.stream().filter(e -> e != except).toList();
    }

    // --- shield -------------------------------------------------------------------------------

    /** Blocking with a conjured shield bashes the attacker with the relic (riposte: a full hit, thrown back). */
    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ItemStack stack = p.getUseItem();
        if (!ConjuredItem.isConjured(stack) || !ConjuredItem.mayUse(p, stack)) return;
        if (!(event.getDamageSource().getEntity() instanceof LivingEntity attacker) || attacker == p) return;
        long now = p.level().getGameTime();
        if (now - LAST_BASH.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < 10) return;
        LAST_BASH.put(p.getUUID(), now);
        RelicGenome g = ConjuredItem.genome(stack).orElse(null);
        if (g == null) return;
        boolean riposte = g.activeMotifs().contains("riposte");
        CastContext ctx = context(p, stack, riposte ? 1.0 : ConjuredSpec.BASH_SHARE);
        if (!Targeting.isValidTarget(ctx, attacker) || attacker.distanceToSqr(p) > 64) return;
        if (riposte) {
            Vec3 push = attacker.position().subtract(p.position()).multiply(1, 0, 1).normalize();
            attacker.push(push.x * 0.9, 0.3, push.z * 0.9);
            attacker.hurtMarked = true;
        }
        Visuals.strike(ctx, attacker, p.getEyePosition());
        com.jams.relicforge.effect.RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1f, riposte ? 0.6f : 1.2f);
        ownSound(ctx, attacker.position()); // P7b: a shield written as data bashes with its own sound (the Hardback's slam)
        deliver(ctx, attacker);
    }

    // --- bow ----------------------------------------------------------------------------------

    /** A relic bolt per release; volley turns a full draw into a fan of three. */
    public static void fireBow(ServerPlayer p, ItemStack stack, float draw) {
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return;
        CastContext ctx = context(p, stack, spec.hitIntensity() * draw);
        RelicGenome g = ctx.genome();
        int volley = g.activeMotifs().contains("volley") && draw >= 1f ? ConjuredSpec.VOLLEY_ARROWS - 1 : 0;
        Vec3 look = p.getLookAngle();
        int arrows = RelicProjectile.specFor(g).count() + volley + ctx.profile().extraTargets();
        loose(ctx, look, ctx.intensity(), 0.5 + 0.5 * draw, arrows, Math.toRadians(6), ctx.effects().split(), 0.1);
        Visuals.cast(ctx, Targeting.handPos(p), look);
        com.jams.relicforge.effect.RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1f, 1.2f + 0.3f * draw);
    }

    /**
     * A conjured weapon's shots: {@code shots} fanned {@code spread} radians apart, each landing its relic's shot share
     * (rf201, ProjectileSpec: a form or modifier may set count and share, as for any missile) of {@code intensity}; a
     * split cast looses each as two, {@code splitOff} radians either side, at half.
     */
    static void loose(CastContext ctx, Vec3 look, double intensity, double speedScale, int shots, double spread, boolean split, double splitOff) {
        double each = intensity * RelicProjectile.specFor(ctx.genome()).share();
        for (int i = 0; i < shots; i++) {
            double offset = (i - (shots - 1) / 2.0) * spread;
            if (split) {
                RelicProjectile.launch(ctx, look.yRot((float) (offset + splitOff)), each * 0.5, speedScale);
                RelicProjectile.launch(ctx, look.yRot((float) (offset - splitOff)), each * 0.5, speedScale);
            } else {
                RelicProjectile.launch(ctx, look.yRot((float) offset), each, speedScale);
            }
        }
    }

    /**
     * A throw's shots, by a player or a relic-bearing mob: the shot's count plus extra targets, 7 degrees apart; a split
     * throw looses the shot's count twice over at half (extra targets don't add to a split, as for any missile).
     */
    public static void throwShots(CastContext ctx, Vec3 look, double intensity, double speedScale) {
        int count = RelicProjectile.specFor(ctx.genome()).count();
        if (ctx.effects().split()) loose(ctx, look, intensity, speedScale, count, Math.toRadians(7), true, 0.12);
        else loose(ctx, look, intensity, speedScale, count + ctx.profile().extraTargets(), Math.toRadians(7), false, 0);
    }

    // --- throwables ---------------------------------------------------------------------------

    /** One javelin, harpoon, flask or grenade. A full wind-up throws harder and further. */
    public static boolean throwOne(ServerPlayer p, ItemStack stack, float charge) {
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return false;
        double strength = 0.5 + 0.5 * charge;
        CastContext ctx = context(p, stack, spec.hitIntensity() * strength);
        Vec3 look = p.getLookAngle();
        throwShots(ctx, look, ctx.intensity(), strength);
        boolean lobbed = spec.form().equals("flask") || spec.form().equals("grenade");
        com.jams.relicforge.effect.RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), lobbed ? SoundEvents.SPLASH_POTION_THROW : SoundEvents.TRIDENT_THROW,
                SoundSource.PLAYERS, 1f, 0.9f + 0.3f * charge);
        ownSound(ctx, p.position());
        Visuals.cast(ctx, Targeting.handPos(p), look);
        return true;
    }

    /** Projectile landing hooks for thrown and shot forms: harpoon pull, tether, ricochet. */
    public static void onProjectileHit(CastContext ctx, Vec3 at, LivingEntity direct) {
        RelicGenome g = ctx.genome();
        if (direct == null || !g.hasForm() || ctx.depth() > 0) return;
        if (com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), g.form()).equals("harpoon")) {
            Vec3 pull = ctx.caster().position().subtract(direct.position());
            double d = pull.length();
            if (d > 1.5) {
                Vec3 v = pull.normalize().scale(Math.min(1.6, 0.4 + d * 0.12));
                direct.setDeltaMovement(v.x, 0.35 + v.y * 0.3, v.z);
                direct.hurtMarked = true;
            }
            Visuals.tether(ctx, Targeting.handPos(ctx.caster()), direct.getBoundingBox().getCenter());
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.7f);
        }
        if (g.activeMotifs().contains("tether")) tether(ctx, direct);
        if (g.activeMotifs().contains("ricochet")) ricochet(ctx, direct);
    }

    /** tether: the target is bound in place for a few seconds. */
    public static void tether(CastContext ctx, LivingEntity target) {
        // Slowness VII takes away all walking speed: rooted, though still able to fight back.
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.TETHER_TICKS, 6, false, true));
        target.setDeltaMovement(0, Math.min(0, target.getDeltaMovement().y), 0);
        target.hurtMarked = true;
        Vec3 ground = target.position();
        Visuals.tether(ctx, ground.add(0, 0.05, 0), target.getBoundingBox().getCenter());
    }

    /** ricochet: the hit leaps on to the nearest other creature, weaker. */
    static void ricochet(CastContext ctx, LivingEntity from) {
        LivingEntity next = Targeting.around(ctx, from.position(), ConjuredSpec.RICOCHET_HOP).stream()
                .filter(e -> e != from).min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElse(null);
        if (next == null) return;
        CastContext hop = ctx.deeper(ConjuredSpec.RICOCHET_SHARE);
        Visuals.line(hop, from.getBoundingBox().getCenter(), next.getBoundingBox().getCenter(), 2);
        Visuals.burst(hop, next.getBoundingBox().getCenter(), 6);
        deliver(hop, next);
    }

    // --- staff and claws (rf84) ----------------------------------------------------------------

    /** Staff: right-click looses the relic's bolt along your aim. */
    public static void focus(ServerPlayer p, ItemStack stack) {
        if (p.getCooldowns().isOnCooldown(stack.getItem())) return;
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return;
        CastContext ctx = context(p, stack, ConjuredSpec.FOCUS_SHARE);
        Vec3 look = p.getLookAngle();
        loose(ctx, look, ctx.intensity(), 1.0, RelicProjectile.specFor(ctx.genome()).count(), Math.toRadians(7), ctx.effects().split(), 0.1);
        p.getCooldowns().addCooldown(stack.getItem(), ConjuredSpec.FOCUS_COOLDOWN);
        Visuals.cast(ctx, Targeting.handPos(p), look);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /**
     * Claws: right-click pounces on the creature you're looking at (within 7 blocks): you leap at it and,
     * reaching it, rake it with a full hit. No fall damage from the leap.
     */
    public static void pounce(ServerPlayer p, ItemStack stack) {
        if (p.getCooldowns().isOnCooldown(stack.getItem())) return;
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return;
        CastContext ctx = context(p, stack, spec.hitIntensity() * ConjuredSpec.POUNCE_SHARE);
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity prey = p.level().getEntitiesOfClass(LivingEntity.class,
                        p.getBoundingBox().expandTowards(look.scale(ConjuredSpec.POUNCE_RANGE)).inflate(1.5),
                        e -> Targeting.isValidTarget(ctx, e) && e.distanceTo(p) <= ConjuredSpec.POUNCE_RANGE)
                .stream().filter(e -> e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > 0.93)
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
        if (prey == null) return;
        p.getCooldowns().addCooldown(stack.getItem(), ConjuredSpec.POUNCE_COOLDOWN);
        Vec3 to = prey.position().subtract(p.position());
        Vec3 leap = to.multiply(1, 0, 1).normalize().scale(Math.min(1.4, 0.45 + to.length() * 0.14));
        p.setDeltaMovement(leap.x, 0.42 + Math.max(0, to.y) * 0.1, leap.z);
        p.hurtMarked = true;
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.3f, 1.8f);
        Visuals.dash(ctx, p.position(), prey.position());
        boolean[] landed = {false};
        RelicScheduler.repeat(1, 20, 1, i -> {
            if (landed[0] || p.isRemoved()) return;
            p.fallDistance = 0;
            if (!prey.isAlive() || p.distanceTo(prey) > 2.6) return;
            landed[0] = true;
            Visuals.strike(ctx, prey, p.getEyePosition());
            p.level().playSound(null, prey.getX(), prey.getY(), prey.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 0.7f);
            deliver(ctx, prey);
        });
    }

    // --- chakram ------------------------------------------------------------------------------

    /**
     * The chakram flies out along your aim, turns at full range or the first wall, and comes back
     * to you, cutting each creature once on the way out and once on the way back.
     */
    public static void throwChakram(ServerPlayer p, ItemStack stack) {
        if (p.getCooldowns().isOnCooldown(stack.getItem())) return;
        ConjuredSpec spec = ConjuredItem.spec(stack);
        if (spec == null) return;
        CastContext ctx = context(p, stack, spec.hitIntensity());
        ServerLevel level = ctx.level();
        double range = ConjuredSpec.CHAKRAM_RANGE * ctx.profile().range() / 24.0;
        Vec3 dir = p.getLookAngle();
        Vec3 start = Targeting.handPos(p);
        Vec3 end = Targeting.blockEnd(ctx, p.getEyePosition(), dir, range);
        p.getCooldowns().addCooldown(stack.getItem(), ConjuredSpec.CHAKRAM_COOLDOWN);
        // P7b: a chakram written as data (the Saw Blade, the Life Ring) flies as its own model and sounds as itself.
        boolean drawn = !com.jams.relicforge.core.conjure.FormSpec.builtIn(ctx.genome().form());
        int device = drawn ? com.jams.relicforge.network.FormDevicePacket.nextId() : 0;
        if (drawn) {
            ownSound(ctx, start);
            com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), start, 0, 10,
                    com.jams.relicforge.network.FormDevicePacket.FLY);
        } else {
            com.jams.relicforge.effect.RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.7f, 1.6f);
        }

        final double outSpeed = 1.4, backSpeed = 1.6;
        Vec3[] pos = {start};
        boolean[] returning = {false};
        Set<LivingEntity> hitOut = new HashSet<>(), hitBack = new HashSet<>();
        boolean ricochet = ctx.genome().activeMotifs().contains("ricochet");
        long seed = ctx.genome().seed();
        // Long enough to fly out and back with room to chase a running thrower.
        int maxTicks = (int) Math.ceil(range / outSpeed + range / backSpeed) + 30;
        RelicScheduler.repeat(1, maxTicks, 1, i -> {
            if (pos[0] == null) return;
            // The disc only exists while its chakram does: dissolved, replaced or dropped, it's gone.
            if (p.isRemoved() || p.level() != level || !carries(p, seed)) {
                if (!p.isRemoved()) Visuals.dissolve(level, ctx.genome(), pos[0]);
                if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), pos[0], 0, 0,
                        com.jams.relicforge.network.FormDevicePacket.GONE);
                pos[0] = null;
                return;
            }
            Vec3 here = pos[0];
            Vec3 next;
            if (!returning[0]) {
                Vec3 toEnd = end.subtract(here);
                if (toEnd.length() <= outSpeed) {
                    next = end;
                    returning[0] = true;
                    if (drawn) ownSound(level, ctx.genome(), end, 0.8f);
                    else com.jams.relicforge.effect.RelicSounds.play(level, end.x, end.y, end.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.6f, 1.6f);
                } else {
                    next = here.add(toEnd.normalize().scale(outSpeed));
                }
            } else {
                Vec3 home = p.getEyePosition().add(0, -0.4, 0);
                Vec3 toHome = home.subtract(here);
                if (toHome.length() <= backSpeed || i == maxTicks - 1) {
                    pos[0] = null;
                    Visuals.chakram(level, ctx.genome(), home, toHome, i);
                    if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), home, 0, 0,
                            com.jams.relicforge.network.FormDevicePacket.GONE);
                    return;
                }
                next = here.add(toHome.normalize().scale(backSpeed));
            }
            Set<LivingEntity> already = returning[0] ? hitBack : hitOut;
            List<LivingEntity> cut = new ArrayList<>();
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(here, next).inflate(0.6),
                    e -> Targeting.isValidTarget(ctx, e) && !already.contains(e))) {
                already.add(e);
                cut.add(e);
            }
            for (LivingEntity e : cut) {
                Visuals.strike(ctx, e, here);
                e.invulnerableTime = 0;
                EffectRunner.resolve(ctx, List.of(e), e.position());
                if (ricochet) ricochet(ctx, e);
            }
            Visuals.chakram(level, ctx.genome(), next, next.subtract(here), i);
            if (drawn) com.jams.relicforge.network.FormDevicePacket.move(level, device, next, i * 36f, 10);
            pos[0] = next;
        });
    }

    /** Whether the player still has the conjured item from relic {@code seed} anywhere in their inventory. */
    private static boolean carries(ServerPlayer p, long seed) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ConjuredItem.isConjured(s) && ConjuredItem.sourceSeed(s) == seed) return true;
        }
        return false;
    }

    public static void clear() {
        STREAKS.clear();
        ATTACK_CHARGE.clear();
        LAST_BASH.clear();
    }
}
