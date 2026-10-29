package com.jams.relicforge.effect;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.effect.AfflictionState;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Applies, ticks and pays off afflictions. Server side only. */
public final class AfflictionService {
    private AfflictionService() {}

    public static final int PRISON_TICKS = 120;
    public static final double PRISON_FIRE_BREAK = 50;   // variant fire damage that thaws a prisoner (book)
    public static final int SUNDER_TICKS = 160;
    public static final double SUNDER_MULTIPLIER = 1.5;

    // --- applying ---------------------------------------------------------------------------

    /**
     * Adds stacks of this relic's affliction, then runs its stack rules (core.compose): the payoff's
     * when the threshold is crossed, and any "stacks_applied" or "stacks_reached" rules of its
     * motifs or of a rule book. Rules that add stacks can set off more, three deep at most.
     */
    public static void addStacks(CastContext ctx, LivingEntity target, int amount) {
        EffectProfile fx = ctx.effects();
        if (!fx.stacking() || amount <= 0) return;
        // Rules that add stacks may set off more rules, three deep; past that nothing is added at all,
        // so a payoff can't be skipped by stacks that arrived without their rules.
        if (stackDepth >= 3) return;
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.RelicStacks s = entry(ctx, a);
            // The Margin's Long Agony, Slow Fade and Spreading Rot change how long stacks last and how many hold.
            int[] rule = com.jams.relicforge.leaf.margin.MarginKeys.stacks(ctx.caster(), fx.stackDurationTicks(), fx.maxStacks());
            int before = s.state.addFrom(amount, rule[1], rule[0]);
            int after = s.state.stacks();
            if (after > before) onStacks(ctx, target, before, after);
            else if (fx.cascades() && after > fx.threshold()) cascadeNote(ctx, after); // at the cap, as before
        });
    }

    private static int stackDepth;

    private static void onStacks(CastContext ctx, LivingEntity target, int before, int after) {
        stackDepth++;
        try {
            EffectProfile fx = ctx.effects();
            boolean anyStackRules = fx.rules().stream().anyMatch(r -> r.when().startsWith("stacks_"));
            // Only roll the dice when a stack rule could use it (the caster's RNG shapes mob behaviour too).
            MotifRule.Situation now = !anyStackRules ? null
                    : com.jams.relicforge.cast.RuleFacts.situation(ctx.caster(), 0, 0, after, target, ctx.genome().seed());
            boolean paidOff = false;
            if (before < fx.threshold() && after >= fx.threshold()) {
                for (MotifRule r : fx.payoffRules()) {
                    if (!r.when().equals("stacks_reached")) continue;
                    run(ctx, r, target);
                    paidOff = true;
                }
                if (paidOff) tell(ctx, Component.literal(fx.payoffName() + "!").withStyle(ChatFormatting.GOLD));
            }
            for (MotifRule r : anyStackRules ? fx.rules() : List.<MotifRule>of()) {
                boolean fires = switch (r.when()) {
                    case "stacks_reached" -> r.reachedBy(before, after) && r.passes(now);
                    case "stacks_applied" -> r.passes(now);
                    default -> false;
                };
                if (fires && target.isAlive()) run(ctx, r, target);
            }
            if (!paidOff && fx.cascades() && after > fx.threshold()) cascadeNote(ctx, after);
        } finally {
            stackDepth--;
        }
    }

    private static void cascadeNote(CastContext ctx, int stacks) {
        EffectProfile fx = ctx.effects();
        tell(ctx, Component.translatable("message.relicforge.cascade", fx.payoffName(), stacks,
                (int) Math.round(fx.cascadeMultiplier(stacks))).withStyle(ChatFormatting.AQUA));
    }

    private static void run(CastContext ctx, MotifRule r, LivingEntity target) {
        for (EffectSpec a : r.actions()) com.jams.relicforge.cast.EffectPrimitives.apply(ctx, a, target, target.position());
    }

    /**
     * Continuous beam contact. The first contact of an exposure adds a stack; after that one
     * more stack every few seconds of unbroken exposure (the Pressure Washer rule).
     */
    public static void expose(CastContext ctx, LivingEntity target, int ticks) {
        EffectProfile fx = ctx.effects();
        if (!fx.stacking()) return;
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.RelicStacks s = entry(ctx, a);
            int earned = s.state.contact(ctx.level().getGameTime(), ticks, fx.exposureTicksPerStack());
            if (earned > 0) addStacks(ctx, target, earned);
            else s.state.add(0, fx.maxStacks(), fx.threshold(), fx.stackDurationTicks()); // keep it fresh
        });
    }

    public static void applyDot(CastContext ctx, LivingEntity target) {
        EffectProfile fx = ctx.effects();
        if (!fx.dot()) return;
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.Dot dot = a.dots.computeIfAbsent(ctx.genome().seed(), k -> new Afflictions.Dot());
            dot.variantDps = Math.max(dot.variantDps, ctx.profile().damage() * fx.dotDpsFraction() * Math.min(1.0, ctx.intensity() * 2));
            dot.ticksLeft = Math.max(dot.ticksLeft, com.jams.relicforge.leaf.margin.MarginKeys.stacks(ctx.caster(), fx.dotDurationTicks(), 1)[0]);
            dot.style = ctx.primary();
            dot.genome = ctx.genome();
            dot.caster = ctx.caster().getUUID();
        });
    }

    public static double cascadeMultiplier(CastContext ctx, LivingEntity target) {
        EffectProfile fx = ctx.effects();
        if (!fx.cascades()) return 1.0;
        return Afflictions.get(target).map(a -> fx.cascadeMultiplier(a.stacksFrom(ctx.genome().seed()))).orElse(1.0);
    }

    public static boolean imprisoned(LivingEntity target) {
        return Afflictions.get(target).map(Afflictions::imprisoned).orElse(false);
    }

    public static int stacksFrom(LivingEntity target, long relicSeed) {
        return Afflictions.get(target).map(a -> a.stacksFrom(relicSeed)).orElse(0);
    }

    /**
     * The Margin's Tainted Air and Spreading Rot: {@code from}'s afflictions laid by {@code caster} settle on {@code to}
     * as well (stacks and lingering damage, as they stand on {@code from}).
     */
    public static boolean spread(LivingEntity from, LivingEntity to, UUID caster) {
        Afflictions src = Afflictions.get(from).orElse(null), dst = Afflictions.get(to).orElse(null);
        if (src == null || dst == null) return false;
        boolean any = false;
        for (Map.Entry<Long, Afflictions.RelicStacks> e : src.stacks.entrySet()) {
            Afflictions.RelicStacks s = e.getValue();
            if (!caster.equals(s.caster) || s.state.expired() || dst.stacks.containsKey(e.getKey())) continue;
            Afflictions.RelicStacks t = new Afflictions.RelicStacks();
            t.genome = s.genome;
            t.profile = s.profile;
            t.effects = s.effects;
            t.style = s.style;
            t.caster = s.caster;
            t.state.addFrom(s.state.stacks(), s.state.stacks(), s.state.ticksLeft());
            dst.stacks.put(e.getKey(), t);
            any = true;
        }
        for (Map.Entry<Long, Afflictions.Dot> e : src.dots.entrySet()) {
            Afflictions.Dot d = e.getValue();
            if (!caster.equals(d.caster) || d.ticksLeft <= 0 || dst.dots.containsKey(e.getKey())) continue;
            Afflictions.Dot t = new Afflictions.Dot();
            t.genome = d.genome;
            t.variantDps = d.variantDps;
            t.ticksLeft = d.ticksLeft;
            t.style = d.style;
            t.caster = d.caster;
            dst.dots.put(e.getKey(), t);
            any = true;
        }
        return any;
    }

    /** Whether {@code target} carries anything {@code caster} laid on it. */
    public static boolean carries(LivingEntity target, UUID caster) {
        return Afflictions.get(target).map(a -> a.stacks.values().stream().anyMatch(s -> caster.equals(s.caster) && !s.state.expired())
                || a.dots.values().stream().anyMatch(d -> caster.equals(d.caster) && d.ticksLeft > 0)).orElse(false);
    }

    private static Afflictions.RelicStacks entry(CastContext ctx, Afflictions a) {
        Afflictions.RelicStacks s = a.stacks.computeIfAbsent(ctx.genome().seed(), k -> new Afflictions.RelicStacks());
        s.genome = ctx.genome();
        s.profile = ctx.profile();
        s.effects = ctx.effects();
        s.style = ctx.primary();
        s.caster = ctx.caster().getUUID();
        return s;
    }

    // --- payoff actions (core.compose; called by EffectPrimitives) ---------------------------------

    /** consume_stacks: this relic's stacks on the target are spent. */
    public static void consumeStacks(CastContext ctx, LivingEntity target) {
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.RelicStacks s = a.stacks.get(ctx.genome().seed());
            if (s != null) s.state.consume();
        });
    }

    /** cascade: the moment it starts (its damage multiplier is read from the relic's profile while stacks last). */
    public static void cascade(CastContext ctx, LivingEntity target) {
        Vec3 at = target.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.6f);
        Visuals.burst(ctx, at, 20);
    }

    /** freeze: flash-frozen (Cryo-Prison) for {@code ticks}; {@code thaw} fire damage breaks it. */
    public static void freeze(CastContext ctx, LivingEntity target, int ticks, double thaw) {
        Afflictions.get(target).ifPresent(a -> {
            a.prisonTicks = Math.max(a.prisonTicks, ticks);
            a.prisonFireTaken = 0;
            a.prisonThaw = thaw;
            a.prisonGenome = ctx.genome();
        });
        Vec3 at = target.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 1.2f, 0.5f);
        Visuals.shatter(ctx, at, 1.5);
        Visuals.prison(ctx.level(), ctx.genome(), target);
    }

    /** burst: a blast of the relic's damage around the target (Rupture). */
    public static void rupture(CastContext ctx, LivingEntity target, double radius, double share) {
        Vec3 at = target.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.4f);
        Visuals.rupture(ctx, at, radius);
        burst(ctx, at, radius, ctx.profile().damage() * share, null);
    }

    /** amplify: the target takes {@code multiplier} damage from everything (Sunder). */
    public static void amplify(CastContext ctx, LivingEntity target, int ticks, double multiplier) {
        Afflictions.get(target).ifPresent(a -> {
            a.sunderTicks = Math.max(a.sunderTicks, ticks);
            a.sunderMultiplier = Math.max(1, multiplier);
            a.sunderGenome = ctx.genome();
        });
        Vec3 at = target.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
        Visuals.sunder(ctx.level(), ctx.genome(), target);
    }

    /** Creatures within {@code radius} of {@code center} carrying stacks from the relic with this seed. */
    public static int carriersNear(ServerLevel level, Vec3 center, double radius, long seed, LivingEntity except) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e != except && e.isAlive() && stacksFrom(e, seed) > 0).size();
    }

    /** What a detonation did: creatures hit and stacks spent. */
    public record Detonation(int creatures, int stacks) {}

    /** Detonates this relic's stacks on everything within {@code radius} (secondary activation). */
    public static Detonation detonateAll(CastContext ctx, double radius) {
        long seed = ctx.genome().seed();
        Vec3 c = ctx.caster().position();
        int count = 0, spent = 0;
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius),
                e -> e != ctx.caster() && e.isAlive())) {
            int stacks = stacksFrom(e, seed);
            if (stacks <= 0) continue;
            Afflictions.get(e).ifPresent(a -> a.stacks.remove(seed));
            Vec3 at = e.getBoundingBox().getCenter();
            damage(ctx, e, ctx.profile().damage() * 0.4 * stacks);
            Visuals.rupture(ctx, at, 1.5 + stacks * 0.3);
            RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1f, 0.8f);
            count++;
            spent += stacks;
        }
        return new Detonation(count, spent);
    }

    /** Area damage used by payoffs and motifs. Targets use the relic's normal targeting rules. */
    public static void burst(CastContext ctx, Vec3 center, double radius, double variantDamage, LivingEntity except) {
        Visuals.burst(ctx, center, 24);
        Visuals.ring(ctx, center.subtract(0, 0.8, 0), radius);
        double r2 = radius * radius;
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> e != except && Targeting.isValidTarget(ctx, e) && e.getBoundingBox().getCenter().distanceToSqr(center) <= r2)) {
            damage(ctx, e, variantDamage);
        }
    }

    public static boolean damage(CastContext ctx, LivingEntity target, double variantAmount) {
        target.invulnerableTime = 0;
        return VariantHealth.hurt(target, ModDamageTypes.source(ctx.level(), ctx.primary().damage(), ctx.caster()), variantAmount);
    }

    /** rf282: as {@link #damage(CastContext, LivingEntity, double)}, as the damage type {@code type} names ("" for the element's). */
    public static boolean damage(CastContext ctx, LivingEntity target, double variantAmount, String type) {
        if (type == null || type.isEmpty()) return damage(ctx, target, variantAmount);
        target.invulnerableTime = 0;
        return VariantHealth.hurt(target, ModDamageTypes.source(ctx.level(), com.jams.relicforge.cast.ElementStyle.damage(type), ctx.caster()), variantAmount);
    }

    // --- ticking ----------------------------------------------------------------------------

    public static void tick(LivingEntity entity, Afflictions a) {
        if (!(entity.level() instanceof ServerLevel level)) return;
        boolean second = entity.tickCount % 20 == 0;
        boolean visualTick = entity.tickCount % 10 == 0;
        Vec3 head = entity.position().add(0, entity.getBbHeight() + 0.3, 0);

        Iterator<Map.Entry<Long, Afflictions.RelicStacks>> it = a.stacks.entrySet().iterator();
        while (it.hasNext()) {
            Afflictions.RelicStacks s = it.next().getValue();
            s.state.tick();
            if (s.state.expired()) {
                it.remove();
                continue;
            }
            if (second) {
                double mult = s.effects.cascadeMultiplier(s.state.stacks());
                double dps = s.profile.damage() * s.effects.stackDpsFraction() * s.state.stacks() * mult;
                tickDamage(level, entity, s.style, s.caster, dps);
            }
            if (visualTick) Visuals.marks(level, s.genome, entity, s.state.stacks());
        }

        Iterator<Map.Entry<Long, Afflictions.Dot>> dit = a.dots.entrySet().iterator();
        while (dit.hasNext()) {
            Afflictions.Dot d = dit.next().getValue();
            if (--d.ticksLeft <= 0) {
                dit.remove();
                continue;
            }
            if (second) tickDamage(level, entity, d.style, d.caster, d.variantDps);
            if (second && d.genome != null) {
                Vec3 mid = entity.getBoundingBox().getCenter();
                Visuals.send(level, VfxPacket.Kind.BURST, d.genome, mid, mid, entity.getBbWidth() * 0.4f, 3);
            }
        }

        if (a.prisonTicks > 0) {
            a.prisonTicks--;
            holdInPrison(level, entity, a);
        }
        if (a.sunderTicks > 0) {
            a.sunderTicks--;
            if (second && a.sunderGenome != null) Visuals.sunder(level, a.sunderGenome, entity);
        }
        SignatureService.tick(entity, a);
        TenetService.tick(entity, a); // rf119: brands
        Wounds.tick(level, entity, a); // the damage payloads' wounds (2026-10-23)
        if (entity.tickCount % 200 == 0) a.pendingFuses.clear(); // safety net for fuses whose task never ran
    }

    private static void tickDamage(ServerLevel level, LivingEntity entity, ElementStyle style, UUID casterId, double dps) {
        double variantDps = dps;
        if (variantDps <= 0 || !entity.isAlive()) return;
        LivingEntity caster = casterId != null && level.getEntity(casterId) instanceof LivingEntity l ? l : null;
        if (caster instanceof net.minecraft.server.level.ServerPlayer p) variantDps *= com.jams.relicforge.leaf.margin.MarginKeys.afflictionTick(p);
        DamageSource source = ModDamageTypes.source(level, style.damage(), caster);
        entity.invulnerableTime = 0;
        double dealt = variantDps;
        com.jams.relicforge.juice.Juice.quietly(() -> VariantHealth.hurt(entity, source, dealt)); // rf442: ticks don't confirm
    }

    private static void holdInPrison(ServerLevel level, LivingEntity entity, Afflictions a) {
        Vec3 v = entity.getDeltaMovement();
        entity.setDeltaMovement(0, Math.min(0, v.y), 0);
        entity.hurtMarked = true;
        entity.setTicksFrozen(Math.max(entity.getTicksFrozen(), entity.getTicksRequiredToFreeze()));
        if (entity instanceof Mob mob) mob.getNavigation().stop();
        if (entity.tickCount % 10 == 0) {
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 9, false, false));
            entity.addEffect(new MobEffectInstance(MobEffects.JUMP, 15, 128, false, false));
            entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 15, 2, false, false));
            if (a.prisonGenome != null) Visuals.prison(level, a.prisonGenome, entity);
        }
    }

    /** Thaws a prisoner once enough fire damage lands, as the book allows. */
    public static void onFireDamage(LivingEntity entity, Afflictions a, double variantAmount) {
        if (a.prisonTicks <= 0) return;
        a.prisonFireTaken += variantAmount;
        if (a.prisonFireTaken >= a.prisonThaw) {
            a.prisonTicks = 0;
            if (entity.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CLOUD, entity.getX(), entity.getY() + 1, entity.getZ(), 20, 0.4, 0.5, 0.4, 0.05);
                RelicSounds.play(level, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1f, 1f);
            }
        }
    }

    private static void tell(CastContext ctx, Component message) {
        if (ctx.player() != null) ctx.player().displayClientMessage(message, true);
    }
}
