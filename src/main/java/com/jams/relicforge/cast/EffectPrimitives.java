package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.ControlEffects;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The runtime of every effect primitive (see core.compose.Primitives for the vocabulary).
 * Payloads written as data are lists of these; motif rules use them as actions.
 *
 * Who an effect lands on comes from its "target": the creature hit ("target", the default), the
 * caster ("self"), the caster and allied players nearby ("allies"), or the point the power landed
 * ("point", for gravity wells).
 */
public final class EffectPrimitives {
    private EffectPrimitives() {}

    /** The effect primitives of a relic's payloads that are written as data (built-in payloads have none). */
    public static List<EffectSpec> payloadEffects(com.jams.relicforge.core.relic.RelicGenome g) {
        List<EffectSpec> out = new ArrayList<>();
        var pool = com.jams.relicforge.RelicContent.pool();
        for (String p : g.payloads()) pool.get(com.jams.relicforge.core.axis.AxisType.PAYLOAD, p).ifPresent(e -> out.addAll(e.effects()));
        return out;
    }

    private static final java.util.Map<java.util.UUID, Long> LAST_SWAP = new java.util.HashMap<>();

    /** A caster leaving the world. */
    public static void forget(java.util.UUID id) {
        LAST_SWAP.remove(id);
        LAST_RELAY.remove(id);
    }

    /** Effects aimed at the creature hit (and areas around it). Damage is part of the hit itself, so skipped here. */
    public static void applyToTarget(CastContext ctx, List<EffectSpec> effects, LivingEntity target) {
        // rf254: nothing written as data lands on a player the caster may not harm (PvP off, the same team).
        if (!com.jams.relicforge.support.Allies.pvp(ctx.caster(), target)) return;
        for (EffectSpec e : effects) {
            String t = e.target();
            if (!t.equals("target") && !t.equals("area")) continue;
            if (e.type().equals("damage")) continue;
            if (!com.jams.relicforge.core.cast.PressRules.fires(e, ctx.press())) continue; // rf236: tap, hold, sneak, step
            apply(ctx, e, target, target.position());
        }
    }

    /** Effects on the caster and allies: once per firing, whatever (and whether anything) was hit. */
    public static void applyToSelf(CastContext ctx, List<EffectSpec> effects) {
        for (EffectSpec e : effects) {
            String t = e.target();
            if ((t.equals("self") || t.equals("allies")) && com.jams.relicforge.core.cast.PressRules.fires(e, ctx.press())) apply(ctx, e, null, ctx.feet());
        }
    }

    /** Effects anchored where the power landed: once per firing. */
    public static void applyAtPoint(CastContext ctx, List<EffectSpec> effects, Vec3 point) {
        for (EffectSpec e : effects) {
            if (e.target().equals("point") && com.jams.relicforge.core.cast.PressRules.fires(e, ctx.press())) apply(ctx, e, null, point);
        }
    }

    /** Whoever an effect lands on: the target, the caster, or the caster and allies. */
    private static List<LivingEntity> recipients(CastContext ctx, EffectSpec e, @Nullable LivingEntity target) {
        LivingEntity caster = ctx.caster();
        return switch (e.target()) {
            case "self" -> List.of(caster);
            case "allies" -> {
                // Spread from whoever the support went to (the ally being looked at, or the caster): them,
                // and the caster's allies around them (rf80, support/Allies).
                // A data boon's held effect has no support aimed anywhere: it spreads from the wearer (rf249).
                LivingEntity focus = held(e) ? caster : com.jams.relicforge.support.SupportService.focus(ctx);
                List<LivingEntity> out = new ArrayList<>();
                out.add(focus);
                if (focus != caster) out.add(caster);
                for (LivingEntity o : com.jams.relicforge.support.Allies.near(caster, focus.position(), Primitives.ALLY_RADIUS)) {
                    if (!out.contains(o)) out.add(o);
                }
                yield out;
            }
            default -> target == null ? List.of() : List.of(target);
        };
    }

    /** Attributes where less is better for whoever has them (rf254): a gravity or a fall's damage cut is a boon. */
    private static boolean lowerIsBetter(String attribute) {
        return attribute.endsWith("entity_gravity") || attribute.endsWith("fall_damage_multiplier");
    }

    /** An effect a data boon keeps up (rf213, core.role.DataBoons#held): renewed every second, so it shows nothing. */
    private static boolean held(EffectSpec e) {
        return Boolean.TRUE.equals(e.params().get(com.jams.relicforge.core.role.DataBoons.HELD_FLAG));
    }

    private static int ticks(CastContext ctx, EffectSpec e, double fallbackSeconds) {
        return (int) Math.round(Primitives.seconds(e, fallbackSeconds, ctx.sustained()) * 20);
    }

    /**
     * Bosses shrug off the effects that would take them over or move them about. rf290: the mod's own bosses count
     * whether or not a datapack tags them (a Department Head, a Blight Hegemon or Sovereign): no silencing, banishing
     * or picking the pockets of one. Polish package 23: a Mutant Facsimile and a Hive Lord count too, so banish, swap,
     * telekinesis, tame, chain-yank and dominion don't take them out of their own fights.
     */
    public static boolean boss(LivingEntity e) {
        return e.getType().is(Tags.EntityTypes.BOSSES) || e instanceof com.jams.relicforge.entity.DepartmentHead
                || e instanceof com.jams.relicforge.entity.BlightHegemon || e instanceof com.jams.relicforge.entity.BlightSovereign
                || e instanceof com.jams.relicforge.entity.MutantFacsimile || com.jams.relicforge.blight.BlightForms.lord(e);
    }

    /** Effects that only ever help whoever they land on: these still reach a player PvP spares (a friend). */
    private static final java.util.Set<String> HELPS = java.util.Set.of("heal", "mend", "undying", "revive", "ward", "cleanse",
            "restore", "repair", "give", "enchant", "guard");

    /**
     * Whether {@code e} aimed at {@code target} must not land: a player other than the caster, one {@code Allies.pvp}
     * refuses, and an effect that isn't plainly a help (a harmful mob effect or a lowered attribute counts as harm).
     */
    static boolean spared(LivingEntity caster, EffectSpec e, @Nullable LivingEntity target) {
        if (!(target instanceof net.minecraft.world.entity.player.Player) || target == caster) return false;
        String t = e.target();
        if (t.equals("self") || t.equals("allies") || HELPS.contains(e.type())) return false;
        if (e.type().equals("mob_effect")) {
            ResourceLocation id = ResourceLocation.tryParse(e.str("effect", "minecraft:slowness"));
            MobEffect effect = id == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect != null && effect.isBeneficial()) return false;
        }
        if (e.type().equals("resist") && e.num("share", 1) >= 0) return false;
        if (e.type().equals("attribute") && (e.num("amount", 0) >= 0) != lowerIsBetter(e.str("attribute", ""))) return false;
        return !com.jams.relicforge.support.Allies.pvp(caster, target);
    }

    public static void apply(CastContext ctx, EffectSpec e, @Nullable LivingEntity target, Vec3 point) {
        e = com.jams.relicforge.core.compose.Scaling.resolve(e, ctx.scale()); // rf239: numbers that grow
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        double power = ctx.intensity();
        // Every way in (a hit, a motif rule, an artifact's rule, a rite's trigger, a card, a sound) ends here: nothing that
        // works against a player lands on one the caster may not harm (PvP off outside the Backrooms, a grace, a Crew-mate).
        if (spared(caster, e, target)) return;
        switch (e.type()) {
            case "damage" -> {
                if (target != null && target != caster) AfflictionService.damage(ctx, target, ctx.profile().damage() * e.num("share", 0) * power, e.str("type", ""));
            }
            case "mob_effect" -> {
                ResourceLocation id = ResourceLocation.tryParse(e.str("effect", "minecraft:slowness"));
                MobEffect effect = id == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(id);
                if (effect == null) {
                    RelicForge.LOGGER.warn("Unknown mob effect {} in a relic effect", e.str("effect", ""));
                    return;
                }
                int ticks = ticks(ctx, e, 5);
                boolean support = !e.target().equals("target") && !e.target().equals("area");
                for (LivingEntity r : recipients(ctx, e, target)) {
                    // A boon's held effect (rf213) is quiet, like a beacon's: no swirl, no buff tablet.
                    if (held(e)) {
                        r.addEffect(new MobEffectInstance(effect, ticks, e.integer("amplifier", 0), true, false), caster);
                        heldBoon(ctx, e, r);
                        continue;
                    }
                    if (MobVeil.replaces(r, effect)) { // rf557: a relic never turns a mob invisible
                        MobVeil.give(r, ticks, caster);
                        continue;
                    }
                    r.addEffect(new MobEffectInstance(effect, ticks, e.integer("amplifier", 0), false, true), caster);
                    if (support) com.jams.relicforge.support.SupportService.buff(ctx, r, effect, ticks);
                }
            }
            case "knockback" -> {
                if (target != null) {
                    target.knockback(0.8 * e.num("strength", 1) * Math.min(1, power) + 0.2,
                            ctx.feet().x - target.getX(), ctx.feet().z - target.getZ());
                    target.hurtMarked = true;
                }
            }
            case "pull" -> {
                if (target != null) {
                    Vec3 dir = ctx.feet().subtract(target.position()).normalize().scale(0.7 * e.num("strength", 1) * Math.min(1, power) + 0.2);
                    target.setDeltaMovement(target.getDeltaMovement().add(dir.x, 0.25, dir.z));
                    target.hurtMarked = true;
                }
            }
            case "launch" -> {
                if (target != null && !boss(target)) {
                    target.setDeltaMovement(target.getDeltaMovement().add(0, 0.6 * e.num("strength", 1), 0));
                    target.hurtMarked = true;
                }
            }
            case "ignite" -> {
                for (LivingEntity r : recipients(ctx, e, target)) r.setSecondsOnFire((int) Math.ceil(ticks(ctx, e, 4) / 20.0));
            }
            case "heal" -> {
                double amount = ctx.profile().damage() * e.num("share", 0.2) * power * com.jams.relicforge.stats.StatEffects.healing(caster);
                // "max_share" (the Annex's Rewrite, step 7c): a share of the recipient's own max health instead.
                double ofMax = e.num("max_share", 0) * com.jams.relicforge.stats.StatEffects.healing(caster);
                for (LivingEntity r : recipients(ctx, e, target)) {
                    if (!com.jams.relicforge.phoenix.PhoenixService.mayHeal(caster, r)) continue; // the Ashen heal only themselves
                    VariantHealth.heal(r, com.jams.relicforge.leaf.ascend.AscendBlood.lend(caster, r, ofMax > 0 ? r.getMaxHealth() * ofMax : amount));
                    if (!ctx.sustained() || caster.tickCount % 20 == 0) Visuals.heal(ctx, r);
                }
            }
            // rf226: healing over time and coming back (core.compose.MendRules, effect.Mending, effect.Revival).
            case "mend" -> {
                double total = ctx.profile().damage() * e.num("share", 0.4) * power * com.jams.relicforge.stats.StatEffects.healing(caster);
                for (LivingEntity r : recipients(ctx, e, target)) {
                    if (!com.jams.relicforge.phoenix.PhoenixService.mayHeal(caster, r)) continue;
                    com.jams.relicforge.effect.Mending.mend(ctx, r, com.jams.relicforge.leaf.ascend.AscendBlood.lend(caster, r, total), e.num("seconds", 8),
                            Boolean.TRUE.equals(e.params().get("interrupt")));
                }
            }
            case "undying" -> {
                for (LivingEntity r : recipients(ctx, e, target)) {
                    com.jams.relicforge.effect.Mending.undying(ctx, r, (int) Math.round(e.num("seconds", 10) * 20), e.num("health", 0.3));
                }
            }
            case "revive" -> com.jams.relicforge.effect.Revival.revive(ctx, e.target().equals("self") ? ctx.feet() : point,
                    e.num("radius", 4), e.num("window", 60), e.num("health", 0.5));
            case "ward" -> {
                // A barrier shell worth share of the relic's damage, never less than 4 points (two hearts) of the bearer's health.
                double amount = ctx.profile().damage() * e.num("share", 0.3) * power * com.jams.relicforge.stats.StatEffects.healing(caster);
                int ticks = ticks(ctx, e, 10);
                for (LivingEntity r : recipients(ctx, e, target)) {
                    double floor = 4 * VariantHealth.density(r);
                    double held = com.jams.relicforge.core.support.SupportRules.capped(amount, VariantHealth.max(r));
                    com.jams.relicforge.support.SupportService.barrier(ctx, r, Math.max(floor, held), ticks);
                }
            }
            case "cleanse" -> {
                boolean helpful = e.target().equals("target"); // on an enemy it strips their boons instead
                for (LivingEntity r : recipients(ctx, e, target)) {
                    List<MobEffect> remove = new ArrayList<>();
                    for (MobEffectInstance i : r.getActiveEffects()) {
                        MobEffectCategory cat = i.getEffect().getCategory();
                        if (helpful ? cat == MobEffectCategory.BENEFICIAL : cat == MobEffectCategory.HARMFUL) remove.add(i.getEffect());
                    }
                    remove.forEach(r::removeEffect);
                    if (!helpful) r.clearFire();
                }
            }
            case "drain" -> {
                if (target != null) Casters.drain(target, resource(e), ctx.profile().damage() * e.num("share", 0.3) * power);
            }
            case "restore" -> {
                double amount = ctx.profile().damage() * e.num("share", 0.3) * power;
                if (e.target().equals("allies")) for (LivingEntity r : recipients(ctx, e, target)) restore(r, resource(e), amount);
                else restore(caster, resource(e), amount);
            }
            case "root" -> status(target, ModEffects.ROOTED.get(), ticks(ctx, e, 3), 0, caster);
            case "disarm" -> status(target, ModEffects.DISARMED.get(), ticks(ctx, e, 4), 0, caster);
            // rf289: Silenced, no relic casting (effect.NullZones#silenced).
            case "silence" -> {
                if (target != null && !boss(target)) status(target, ModEffects.SILENCED.get(), ticks(ctx, e, 3), 0, caster);
            }
            case "vulnerable" -> status(target, ModEffects.VULNERABLE.get(), ticks(ctx, e, 6), e.integer("amplifier", 0), caster);
            case "mark" -> status(target, ModEffects.MARKED.get(), ticks(ctx, e, 8), 0, caster);
            case "shred" -> status(target, ModEffects.SHREDDED.get(), ticks(ctx, e, 8), Math.min(3, e.integer("amplifier", 0)), caster);
            case "time_slow" -> {
                status(target, ModEffects.TIME_SLOWED.get(), ticks(ctx, e, 5), 0, caster);
                if (target != null) Visuals.swirl(ctx, target.position());
            }
            case "fear" -> {
                if (target != null && !boss(target)) {
                    ControlEffects.remember(target, caster);
                    status(target, ModEffects.FEARED.get(), ticks(ctx, e, 4), 0, caster);
                }
            }
            case "stun" -> {
                // rf81: a short daze (Vitality resists it); bosses don't reel.
                if (target != null && !boss(target)) status(target, ModEffects.STUNNED.get(), ticks(ctx, e, 1.5), 0, caster);
            }
            case "confuse" -> {
                if (target != null && !boss(target)) {
                    ControlEffects.remember(target, caster);
                    status(target, ModEffects.CONFUSED.get(), ticks(ctx, e, 5), 0, caster);
                    if (target instanceof Player) target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, Math.min(ticks(ctx, e, 5), 60) + 40, 0));
                }
            }
            case "puppet" -> {
                // Players are puppeted too, in a player-safe form: a short forced walk (see ControlEffects).
                if ((target instanceof Mob || target instanceof Player) && !boss(target)) {
                    ControlEffects.remember(target, caster);
                    status(target, ModEffects.PUPPETED.get(), ticks(ctx, e, 6), 0, caster);
                    Visuals.tether(ctx, ctx.hand(), target.getBoundingBox().getCenter());
                }
            }
            case "gravity_well" -> gravityWell(ctx, point, e.num("radius", 5), ticks(ctx, e, 3), e.num("strength", 1), e.num("drown", 0));
            case "swap" -> {
                // Once per firing: a power that hits several creatures swaps with the first.
                long now = level.getGameTime();
                if (target != null && !boss(target) && target.level() == caster.level() && !ctx.fromAfar()
                        && LAST_SWAP.getOrDefault(caster.getUUID(), Long.MIN_VALUE) != now) {
                    LAST_SWAP.put(caster.getUUID(), now);
                    swap(ctx, target);
                }
            }
            case "area" -> {
                double radius = e.num("radius", 3);
                // rf282: an area on "self" is round the caster wherever the rule fired from (a "struck" rule's point is its attacker).
                if (e.target().equals("self")) point = ctx.feet();
                if (e.children().stream().anyMatch(c -> c.type().equals("taunt"))) {
                    // rf256: a war cry (an area of taunts) roars like the martial warcry does.
                    Visuals.art(ctx, com.jams.relicforge.network.VfxPacket.Kind.ART_ROAR, point.add(0, caster.getEyeHeight(), 0), ctx.look(), radius, 0);
                    com.jams.relicforge.effect.RelicSounds.play(level, point.x, point.y, point.z, SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.9f, 1.25f);
                } else {
                    Visuals.shockwave(ctx, point, radius);
                }
                List<LivingEntity> inside = Targeting.around(ctx, point.add(0, 0.5, 0), radius);
                // rf291: an area on "self" is a burst round the caster set off by a rule (the Bell, the Car Alarm, a
                // finisher's ring), not aimed: a player's never lands on their allies, pets or a player PvP spares
                // (Allies.foe), as their wells and sigils don't. Aimed areas stay indiscriminate (Targeting.isValidTarget)
                // but, like every hit's data (applyToTarget, rf254), never touch a player the caster may not harm.
                boolean round = e.target().equals("self") && caster instanceof Player;
                for (LivingEntity r : inside) {
                    if (!r.isAlive() || !com.jams.relicforge.support.Allies.pvp(caster, r)) continue;
                    if (round && !com.jams.relicforge.support.Allies.foe(caster, r)) continue;
                    r.invulnerableTime = 0;
                    for (EffectSpec child : e.children()) apply(ctx, child, r, r.position());
                }
            }
            case "self_damage" -> {
                float cost = (float) (caster.getMaxHealth() * e.num("share", 0.05));
                float before = caster.getHealth();
                caster.setHealth(Math.max(1f, before - cost));
                // Pain: no velocity resync (it stalled you mid-move) and a heartbeat in place of the hurt tilt.
                com.jams.relicforge.juice.Pain.spent(caster, (before - caster.getHealth()) / Math.max(1f, caster.getMaxHealth()));
            }
            // Stack actions: this relic's affliction on the target (payoffs and stack rules).
            case "add_stacks" -> {
                if (target != null && target != caster) AfflictionService.addStacks(ctx, target, Math.max(1, e.integer("amount", 1)));
            }
            case "consume_stacks" -> {
                if (target != null) AfflictionService.consumeStacks(ctx, target);
            }
            case "cascade" -> {
                if (target != null) AfflictionService.cascade(ctx, target);
            }
            case "freeze" -> {
                if (target != null && target != caster) AfflictionService.freeze(ctx, target,
                        (int) Math.round(Math.max(0.5, e.num("seconds", 6)) * 20), e.num("thaw", 50));
            }
            case "burst" -> {
                if (target != null) AfflictionService.rupture(ctx, target, e.num("radius", 3), e.num("share", 1.5));
            }
            case "amplify" -> {
                if (target != null && target != caster) AfflictionService.amplify(ctx, target,
                        (int) Math.round(Math.max(0.5, e.num("seconds", 8)) * 20), e.num("multiplier", 1.5));
            }
            case "cast_relic" -> castSelected(ctx, target, e.num("power", 1));
            // Hemomancy (rf454): hemo.Hemomancy.
            case "exsanguinate" -> com.jams.relicforge.hemo.Hemomancy.exsanguinate(ctx, target,
                    ctx.profile().damage() * e.num("share", 0.25) * power);
            case "blood_burst" -> com.jams.relicforge.hemo.Hemomancy.crimsonTide(ctx, target, e.num("radius", 3), e.num("share", 0.5));
            // Necromancy and folding (rf58): summon.ThrallService, cast.Banishment.
            case "draw_card" -> com.jams.relicforge.arcana.ArcanaService.drawFor(ctx, target, point); // rf456
            case "raise_thrall" -> {
                if (target != null && target != caster && !target.isAlive()) com.jams.relicforge.summon.ThrallService.raiseFrom(ctx, target);
            }
            case "grave_mark" -> {
                if (target != null && target != caster && target.isAlive()) {
                    com.jams.relicforge.summon.ThrallService.graveMark(target, caster, ctx.genome(), ticks(ctx, e, 8));
                }
            }
            case "string_up" -> {
                if (target instanceof net.minecraft.world.entity.Mob mob && target != caster && !boss(target))
                    com.jams.relicforge.puppet.PuppetService.stringUp(ctx, mob, ticks(ctx, e, 8));
            }
            case "trial_mark" -> {   // rf447: core.covenant.Trials
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.covenant.CovenantService.mark(target, ticks(ctx, e, 15));
            }
            // The Patron (cornerstone 16): patron.PatronService.
            case "offering_mark" -> {
                if (target != null && target != caster && target.isAlive()) {
                    com.jams.relicforge.patron.PatronService.markOffering(target, caster, ctx.genome(), ticks(ctx, e, 8));
                }
            }
            case "invoke_patron" -> {
                if (target != null && target != caster) com.jams.relicforge.patron.PatronService.invoke(ctx, target, e.num("share", 0.6));
            }
            // Contagion (cornerstone 20): what it hits catches the relic's strain (plague.ContagionService).
            case "infect" -> {
                if (target != null && target != caster) com.jams.relicforge.plague.ContagionService.infectFrom(ctx, target);
            }
            // Release (2026-10-19): release.ReleaseService.
            case "spirit_cut" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.release.ReleaseService.cut(caster, target, ticks(ctx, e, 8));
            }
            case "resonate" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.release.ReleaseService.resonate(ctx, target, e.num("share", 0.2));
            }
            case "command_thralls" -> {
                if (target != null && target != caster) com.jams.relicforge.summon.ThrallService.command(caster, target);
            }
            // Fortune (rf453): the creature's luck turns bad (rite.FortuneService).
            case "jinx" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.rite.FortuneService.jinx(caster, target,
                        ticks(ctx, e, 8), e.num("strength", com.jams.relicforge.core.rite.FortuneRite.JINX_STRENGTH));
            }
            // The Swarm cornerstone: a nest that hatches into a brood (swarm.SwarmService).
            case "infest" -> {
                if (target != null && target != caster && target.isAlive()) {
                    com.jams.relicforge.swarm.SwarmService.nest(ctx, target, ticks(ctx, e, 6), Math.max(1, e.integer("motes", 4)));
                }
            }
            case "banish" -> {
                if (target != null && target != caster && !boss(target)) Banishment.banish(target, ticks(ctx, e, 3));
            }
            // The Grove: a seedling hit and the overgrowth motif (grove.GroveService).
            case "plant_seed" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.grove.GroveService.seed(ctx, target, ticks(ctx, e, 8));
            }
            case "tend_grove" -> {
                if (target != null) com.jams.relicforge.grove.GroveService.tend(ctx, target, e.num("share", 0.04), e.num("radius", 16));
            }
            // Looking-Glass: half into the glass (glass.GlassService).
            case "reflect" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.glass.GlassService.halfIn(target, ticks(ctx, e, 4));
            }
            // Quicksand (rf97d): effect.Quicksand.
            case "quicksand" -> com.jams.relicforge.effect.Quicksand.open(ctx, point, e.num("radius", 3),
                    com.jams.relicforge.core.control.QuicksandRules.ticks(Primitives.seconds(e, 6, ctx.sustained())));
            // Duel (rf97f): caster and target into the relic's own arena, to the death.
            case "duel" -> {
                if (target != null && target != caster) com.jams.relicforge.effect.DuelService.challenge(ctx, target,
                        (int) Math.round(e.num("seconds", 60) * 20));
            }
            // Nullification (rf97e): a ring of dead stones where no relic works.
            case "nullify" -> com.jams.relicforge.effect.NullZones.open(ctx, point, e.num("radius", 4),
                    com.jams.relicforge.core.control.NullRules.ticks(e.num("seconds", 5)));
            // Binding (rf97): effect.ChainService.
            case "chain" -> {
                if (target != null && target != caster) com.jams.relicforge.effect.ChainService.chain(ctx, target,
                        com.jams.relicforge.core.control.ChainRules.chains(e.integer("count", 2), ctx.genome().rarity().ordinal()),
                        ticks(ctx, e, 6));
            }
            // A flare (rf100): effect.Flares.
            case "flare" -> com.jams.relicforge.effect.Flares.light(ctx, point, ticks(ctx, e, 20));
            // Umbral (core.rite.UmbralRite): umbral.UmbralService.
            case "shadow_bind" -> {
                if (target != null && target != caster) {
                    int t = ticks(ctx, e, 3);
                    status(target, ModEffects.ROOTED.get(), t, 0, caster);
                    com.jams.relicforge.umbral.UmbralService.bind(target, t);
                }
            }
            case "nightfall" -> com.jams.relicforge.umbral.UmbralService.nightfall(ctx, point, e.num("radius", 2.5), ticks(ctx, e, 6));
            // Cornerstones 42, 43, 45, 49.
            case "take_lock" -> {
                if (target != null && target != caster) com.jams.relicforge.hex.HexService.lockOfHair(caster, target);
            }
            // Strange side step 3: the Off-Plan floors' odd payloads (strange.OddEffects).
            case "redact" -> {
                if (target != null && target != caster && !boss(target)) com.jams.relicforge.strange.Redactions.redact(ctx, target, ticks(ctx, e, 6));
            }
            // Withheld Index S2, Confiscation (withheld.confiscation.ConfiscationFx).
            case "impound" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.confiscation.ConfiscationFx.impound(ctx, target, ticks(ctx, e, 10));
            }
            case "dispossess" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.confiscation.ConfiscationFx.dispossess(ctx, target);
            }
            case "out_of_service" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.confiscation.ConfiscationFx.outOfService(ctx, target, ticks(ctx, e, 4));
            }
            case "finders_keepers" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.confiscation.ConfiscationFx.findersKeepers(target);
            }
            case "unattended" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.confiscation.ConfiscationFx.unattended(ctx, target);
            }
            // Withheld Index S8, Extrude (withheld.extrude.ExtrudeFx).
            case "wall_flat" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.extrude.ExtrudeFx.wallFlat(ctx, target, ticks(ctx, e, 3));
            }
            case "corner" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.extrude.ExtrudeFx.corner(ctx, target, e.num("radius", 6));
            }
            case "paper_cuts" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.extrude.ExtrudeFx.paperCuts(ctx, target, e.num("share", 0.6));
            }
            case "close_quarters" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.extrude.ExtrudeFx.closeQuarters(ctx, target, e.num("share", 0.5));
            }
            case "unfiled" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.extrude.ExtrudeFx.unfiled(ctx, target);
            }
            // Withheld Index S7, Re-filing (withheld.refiling.RefilingFx).
            case "transpose" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.refiling.RefilingFx.transpose(ctx, target, e.num("radius", 12));
            }
            case "wrong_room" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.refiling.RefilingFx.wrongRoom(target, ticks(ctx, e, 4));
            }
            case "cross_reference" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.refiling.RefilingFx.crossReference(ctx, target, e.num("share", 0.5));
            }
            case "file_away" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.refiling.RefilingFx.fileAway(ctx, target, ticks(ctx, e, 3));
            }
            case "filed_under" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.refiling.RefilingFx.filedUnder(ctx, target, e.num("share", 0.4));
            }
            // Withheld Index S6, Ablative (withheld.ablative.AblativeFx).
            case "rivet" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ablative.AblativeFx.rivet(ctx, target, ticks(ctx, e, 2));
            }
            case "strip" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ablative.AblativeFx.strip(target, ticks(ctx, e, 6));
            }
            case "scrap_plate" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ablative.AblativeFx.scrap(ctx, target);
            }
            case "last_plate" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ablative.AblativeFx.lastPlate(ctx, target, e.num("share", 0.5));
            }
            // Withheld Index S5, Ballast (withheld.ballast.BallastFx).
            case "heavy" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ballast.BallastFx.heavy(target, ticks(ctx, e, 5));
            }
            case "buoy" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ballast.BallastFx.buoy(target, e.num("height", 4));
            }
            case "the_bends" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ballast.BallastFx.bends(ctx, target, ticks(ctx, e, 4), e.num("share", 0.3));
            }
            case "overburden" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.ballast.BallastFx.overburden(ctx, target, e.num("share", 0.6));
            }
            // Withheld Index S4, Cat's Cradle (withheld.cradle.CradleFx).
            case "thrum" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.thrum(ctx, target, ticks(ctx, e, 1), e.num("radius", 1.5));
            }
            case "tension" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.tension(ctx, target, e.num("radius", 8), e.num("share", 0.3));
            }
            case "unravel" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.unravel(ctx, target, ticks(ctx, e, 4));
            }
            case "tied_off" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.tiedOff(ctx, target, ticks(ctx, e, 6), e.num("radius", 5));
            }
            case "drawn_string" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.drawnString(ctx, target, e.num("share", 0.4));
            }
            case "resonant_span" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.cradle.CradleFx.resonantSpan(ctx, target, e.num("share", 0.25));
            }
            // Withheld Index S3, Pipework (withheld.pipework.PipeworkFx).
            case "backflow" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.pipework.PipeworkFx.backflow(ctx, target, ticks(ctx, e, 3));
            }
            case "pressure_drop" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.pipework.PipeworkFx.pressureDrop(ctx, target, e.num("radius", 4), e.num("share", 0.25));
            }
            case "lockout" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.pipework.PipeworkFx.lockout(ctx, target, ticks(ctx, e, 2));
            }
            case "water_hammer" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.pipework.PipeworkFx.waterHammer(ctx, target, e.num("share", 0.4));
            }
            // Withheld Index S1, Rigging (withheld.rigging.RiggingFx).
            case "hoist" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.rigging.RiggingFx.hoist(ctx, target, e.num("height", 6), ticks(ctx, e, 2));
            }
            case "tangle" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.rigging.RiggingFx.tangle(ctx, target, ticks(ctx, e, 4));
            }
            case "flown_out" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.rigging.RiggingFx.flownOut(ctx, target, e.num("distance", 10));
            }
            case "dead_weight" -> {
                if (target != null && target != caster) com.jams.relicforge.withheld.rigging.RiggingFx.deadWeight(ctx, target, ticks(ctx, e, 5));
            }
            case "counterweight" -> {
                if (target != null) com.jams.relicforge.withheld.rigging.RiggingFx.counterweight(ctx, target, e.num("share", 0.5));
            }
            case "fall_up" -> {
                if (target != null && target != caster && !boss(target)) com.jams.relicforge.strange.OddEffects.fallUp(ctx, target, ticks(ctx, e, 2.5));
            }
            case "wrong_number" -> {
                if (target != null && target != caster) com.jams.relicforge.strange.OddEffects.wrongNumber(ctx, target, e.num("share", 0.6) * power);
            }
            case "head_count" -> {
                if (target != null && target != caster && !boss(target)) com.jams.relicforge.strange.OddEffects.headCount(ctx, target, ticks(ctx, e, 10));
            }
            case "fold_over" -> {
                if (target != null && target != caster && !boss(target)) com.jams.relicforge.strange.OddEffects.foldOver(ctx, target);
            }
            case "fate_knot" -> {
                if (target != null && target != caster) com.jams.relicforge.fate.FateService.knot(ctx, target, ticks(ctx, e, 8), e.num("share", 0.4));
            }
            case "clay_seed" -> {
                if (target != null && target != caster) com.jams.relicforge.clay.ClayService.seed(ctx, target, ticks(ctx, e, 4), e.num("share", 0.5));
            }
            case "qi_strike" -> {
                if (target != null && target != caster) com.jams.relicforge.cultivate.CultivationService.qiStrike(ctx, target, e.num("share", 0.25));
            }
            // rf109: a navigation sense does nothing on its own; the survey or waymark reads it (nav.Survey).
            case "sense" -> { }
            // rf236: aim does nothing itself; cast.Presses reads it to make the relic aim then confirm.
            case "aim" -> { }
            // rf238: data resources. Spend is paid as the cast goes off (Resources.pay); gain always goes to the caster.
            case "spend" -> { }
            case "gain" -> Resources.gain(ctx, e);
            // rf204: the world primitives.
            case "summon" -> com.jams.relicforge.effect.Summons.summon(ctx, e, point, ticks(ctx, e, 20));
            case "set_block" -> com.jams.relicforge.effect.BlockWorks.lay(ctx, e, point, ticks(ctx, e, 10));
            case "attribute" -> {
                int ticks = ticks(ctx, e, 10);
                boolean any = false;
                for (LivingEntity r : recipients(ctx, e, target)) {
                    boolean took = com.jams.relicforge.effect.AttributeBuffs.apply(r, e.str("attribute", ""), e.num("amount", 0),
                            e.str("operation", "add"), ticks, ctx.genome().seed());
                    any |= took;
                    if (!took) continue;
                    // rf258: a raised or lowered attribute shows on the stack display while it lasts (a boon's, as the boon).
                    if (held(e)) heldBoon(ctx, e, r);
                    else attributeStatus(ctx, e, r, ticks);
                }
                if (any && !held(e) && (!ctx.sustained() || caster.tickCount % 20 == 0)) {
                    // rf254: the body's own cue, rising for a boon and sinking for a curse (a lowered cost or wait counts as a boon).
                    boolean up = (e.num("amount", 0) >= 0) != lowerIsBetter(e.str("attribute", ""));
                    for (LivingEntity r : recipients(ctx, e, target)) Visuals.worksOn(ctx, Visuals.WORKS_BODY, r, up ? 1 : -1);
                    com.jams.relicforge.effect.RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(),
                            e.num("amount", 0) >= 0 ? SoundEvents.ARMOR_EQUIP_NETHERITE : SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.7f, 1.1f);
                }
            }
            case "teleport" -> com.jams.relicforge.effect.Anchors.teleport(ctx, e.str("to", "point"), target, point);
            case "recall" -> com.jams.relicforge.effect.Anchors.recall(ctx, ticks(ctx, e, 30));
            // rf225: senses and illusions (core.compose.IllusionRules, effect.Illusions), players only.
            case "reveal" -> com.jams.relicforge.effect.Illusions.reveal(ctx, e, (int) Math.round(e.num("seconds", 10) * 20));
            case "scry" -> com.jams.relicforge.effect.Illusions.scry(ctx, target, (int) Math.round(e.num("seconds", 6) * 20));
            case "decoy" -> com.jams.relicforge.effect.Illusions.decoy(ctx, e, e.target().equals("self") ? ctx.feet() : point,
                    (int) Math.round(e.num("seconds", 8) * 20));
            case "images" -> com.jams.relicforge.effect.Illusions.images(ctx, e, (int) Math.round(e.num("seconds", 20) * 20));
            // rf223: mob control and shapes (core.compose.MobRules, effect.Allegiance, effect.Guises).
            case "taunt" -> com.jams.relicforge.effect.Allegiance.taunt(ctx, e, target, ticks(ctx, e, 6));
            case "pacify" -> com.jams.relicforge.effect.Allegiance.pacify(ctx, e, target, ticks(ctx, e, 30));
            case "tame" -> com.jams.relicforge.effect.Allegiance.tame(ctx, e, target);
            case "shape" -> com.jams.relicforge.effect.Guises.take(ctx, e, (int) Math.round(e.num("seconds", 60) * 20));
            // rf220: items (core.compose.ItemRules, effect.ItemWorks), players only.
            case "steal" -> com.jams.relicforge.effect.ItemWorks.steal(ctx, e, target);
            case "transmute" -> com.jams.relicforge.effect.ItemWorks.transmute(ctx, e, target != null ? target.position() : point);
            // The Transmutation cornerstone's deconstruct payload: armour broken into what it was made of.
            case "deconstruct" -> {
                if (target != null) com.jams.relicforge.transmute.TransmuteService.deconstruct(ctx, target, e.num("share", 0.1));
            }
            // Cornerstones 24-30 (2026-10-24).
            case "chart" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.atlas.AtlasService.chart(target, caster, ticks(ctx, e, 30));
            }
            case "chart_echo" -> com.jams.relicforge.atlas.AtlasService.echo(ctx, e.num("power", 0.6));
            case "drowse" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.dream.DreamService.drowse(target, caster, ticks(ctx, e, 6));
            }
            case "nightmare" -> com.jams.relicforge.dream.DreamService.nightmare(ctx, e.num("power", 0.5));
            case "seal_mark" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.seal.SealService.mark(target, caster, ticks(ctx, e, 20));
            }
            case "trap_seal" -> com.jams.relicforge.seal.SealService.trap(ctx, e.num("power", 0.6));
            case "polarize" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.magnet.MagnetService.polarize(target, caster, ctx, ticks(ctx, e, 8));
            }
            case "attraction" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.magnet.MagnetService.attract(target, caster, ctx, ticks(ctx, e, 3));
            }
            case "glare" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.prism.PrismService.glare(target, caster, ticks(ctx, e, 8));
            }
            case "prismatic" -> com.jams.relicforge.prism.PrismService.prismatic(ctx, e.num("power", 0.4));
            case "flash_mark" -> {
                if (target != null && target != caster && target.isAlive()) com.jams.relicforge.flash.FlashService.flashMark(ctx, target, (int) e.num("every", 3));
            }
            case "flash_image" -> com.jams.relicforge.flash.FlashService.afterimage(ctx, e.num("power", 0.5) * power);
            case "enchant" -> com.jams.relicforge.effect.ItemWorks.enchant(ctx, e, ticks(ctx, e, 20));
            case "repair" -> com.jams.relicforge.effect.ItemWorks.repair(ctx, e, recipients(ctx, e, target));
            case "give" -> com.jams.relicforge.effect.ItemWorks.give(ctx, e);
            // rf218: the sky (core.compose.SkyRules, effect.SkyWorks). The world's own timers: never shortened for pulses.
            case "weather" -> com.jams.relicforge.effect.SkyWorks.weather(ctx, e, (int) Math.round(e.num("seconds", 120) * 20));
            case "time" -> com.jams.relicforge.effect.SkyWorks.time(ctx, e, (int) Math.round(Math.max(0, e.num("seconds", 0)) * 20));
            // rf209: damage rules and links (core.compose.DamageRules, effect.DamageLinks).
            case "resist" -> {
                List<String> words = com.jams.relicforge.core.compose.Conditions.words(e.params().get("damage"));
                if (words.isEmpty()) return;
                double share = e.num("share", 1);
                int ticks = ticks(ctx, e, 10);
                for (LivingEntity r : recipients(ctx, e, target)) {
                    // A weakness is a curse: only on what the caster may harm. A resistance is a blessing: never on a foe.
                    if (share < 0 ? r == caster || !Targeting.isValidTarget(ctx, r) : r != caster && !com.jams.relicforge.support.Allies.of(caster, r)) continue;
                    com.jams.relicforge.effect.DamageLinks.resist(r, words, share, ticks, ctx.genome().seed());
                    if (held(e)) {
                        heldBoon(ctx, e, r);
                        continue;
                    }
                    // rf258: resisting (or weak to) the damage it names, on the stack display while it lasts.
                    com.jams.relicforge.core.ui.LastingStatus kind = share >= 1 ? com.jams.relicforge.core.ui.LastingStatus.IMMUNE : share > 0 ? com.jams.relicforge.core.ui.LastingStatus.RESIST : com.jams.relicforge.core.ui.LastingStatus.WEAKNESS;
                    com.jams.relicforge.effect.Statuses.show(r, "resist:" + ctx.genome().seed() + ":" + String.join(",", words), kind,
                            com.jams.relicforge.effect.Statuses.colour(ctx.genome()), ticks, kind.text(com.jams.relicforge.core.ui.LastingStatus.damageArgs(words)), null);
                    Visuals.worksOn(ctx, Visuals.WORKS_WARD, r, share); // rf254: a ward's shell, or a weakness cracking it
                }
            }
            case "guard" -> {
                for (LivingEntity r : recipients(ctx, e, target)) {
                    if (r == caster || !com.jams.relicforge.support.Allies.of(caster, r)) continue;
                    int ticks = ticks(ctx, e, 10);
                    com.jams.relicforge.effect.DamageLinks.guard(caster, r, e.num("share", 0.5), ticks, ctx.genome());
                    Visuals.tether(ctx, caster.position().add(0, caster.getBbHeight() * 0.6, 0), r.position().add(0, r.getBbHeight() * 0.6, 0));
                    // rf258: both ends show it while it lasts (the guard's tether keeps being drawn: DamageLinks).
                    java.util.UUID ward = r.getUUID(), protector = caster.getUUID();
                    com.jams.relicforge.effect.Statuses.show(ctx, caster, com.jams.relicforge.core.ui.LastingStatus.GUARDING, ticks, p -> com.jams.relicforge.effect.DamageLinks.guarding(protector));
                    com.jams.relicforge.effect.Statuses.show(r, "guarded:" + protector, com.jams.relicforge.core.ui.LastingStatus.GUARDED, com.jams.relicforge.effect.Statuses.colour(ctx.genome()), ticks,
                            com.jams.relicforge.core.ui.LastingStatus.GUARDED.text(), w -> com.jams.relicforge.effect.DamageLinks.guarded(ward, protector));
                }
            }
            case "link" -> {
                boolean echo = e.str("mode", "split").equals("echo");
                for (LivingEntity r : recipients(ctx, e, target)) {
                    // rf245: a link puts the caster's wounds on whoever it holds, so another player only with PvP on.
                    if (r == caster || !r.isAlive() || r.isSpectator() || !com.jams.relicforge.support.Allies.pvp(caster, r)) continue;
                    int ticks = ticks(ctx, e, 10);
                    com.jams.relicforge.effect.DamageLinks.link(caster, r, echo, e.num("share", 0.4), ticks, ctx.genome());
                    Visuals.tether(ctx, caster.position().add(0, caster.getBbHeight() * 0.6, 0), r.position().add(0, r.getBbHeight() * 0.6, 0));
                    // rf258: the linked creature shows the link while it lasts, and a caster splitting its wounds shows that.
                    java.util.UUID linked = r.getUUID(), by = caster.getUUID();
                    com.jams.relicforge.effect.Statuses.show(r, "linked:" + by + ":" + echo, echo ? com.jams.relicforge.core.ui.LastingStatus.ECHOED : com.jams.relicforge.core.ui.LastingStatus.LINKED, com.jams.relicforge.effect.Statuses.colour(ctx.genome()), ticks,
                            (echo ? com.jams.relicforge.core.ui.LastingStatus.ECHOED : com.jams.relicforge.core.ui.LastingStatus.LINKED).text(), l -> com.jams.relicforge.effect.DamageLinks.linked(linked, by, echo));
                    if (!echo) com.jams.relicforge.effect.Statuses.show(ctx, caster, com.jams.relicforge.core.ui.LastingStatus.LINKING, ticks, c -> com.jams.relicforge.effect.DamageLinks.splitting(by));
                }
            }
            // rf282: its effects again a while later, on the same one if it's still about (the Parkade's Pay and Display).
            case "later" -> later(ctx, e, e.target().equals("self") ? caster : target, point);
            // rf282: a haze left lying a while that keeps putting its effects on whatever stands in it (the Parkade's Exhaust).
            case "cloud" -> cloud(ctx, e, point);
            case "prop" -> prop(ctx, e, e.target().equals("self") ? caster : target, point);
            case "borrow" -> com.jams.relicforge.effect.Allegiance.borrow(ctx, e, target);
            // The in_sync payload (Manifest): more of a hit on what your spirit (or, for its blow, you) struck a moment ago.
            case "in_sync" -> {
                if (target != null && target != caster && com.jams.relicforge.manifest.ManifestService.inSync(caster, target)) {
                    target.invulnerableTime = 0;
                    AfflictionService.damage(ctx, target, ctx.profile().damage() * e.num("share", 0.5) * power, e.str("type", ""));
                    com.jams.relicforge.effect.RelicSounds.play(level, target.getX(), target.getY() + 1, target.getZ(),
                            SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9f, 1.5f);
                }
            }
            // The damage payloads' wounds (2026-10-23, effect.Wounds). spillover goes off on a kill (PayloadApplier).
            case "rupture" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.rupture(ctx, target, e); }
            case "impact" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.impact(ctx, target, e); }
            case "barbs" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.barbs(ctx, target, e); }
            case "lacerate" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.lacerate(ctx, target, e); }
            case "shrapnel" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.shrapnel(ctx, target, e); }
            case "breach" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.breach(ctx, target, e); }
            case "grievous" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.grievous(ctx, target, e); }
            case "aftershock" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.aftershock(ctx, target, e); }
            case "consume_status" -> { if (target != null && target != caster) com.jams.relicforge.effect.Wounds.consumeStatus(ctx, target); }
            case "spillover" -> { }
            // Cornerstones 32-40 (ideas file 4).
            case "cinder" -> { if (target != null && target != caster) com.jams.relicforge.phoenix.PhoenixService.cinder(ctx, target, e); }
            case "encase" -> { if (target != null && target != caster) com.jams.relicforge.barrier.BarrierService.encase(ctx, target, e); }
            case "intrude" -> { if (target != null && target != caster) com.jams.relicforge.mind.MindlinkService.intrude(ctx, target, e); }
            case "call_to_arms" -> { if (target != null && target != caster) com.jams.relicforge.warband.WarbandService.rally(ctx, target, e); }
            case "devour" -> { if (target != null && target != caster) com.jams.relicforge.ravenous.RavenousService.devour(ctx, target, e); }
            case "anoint" -> { if (target != null && target != caster) com.jams.relicforge.ritual.RitualService.anoint(ctx, target, e); }
            case "starmark" -> { if (target != null && target != caster) com.jams.relicforge.star.StarchartService.starmark(ctx, target, e); }
            // The Bloom's relic versions (core.axis.BloomEntries): spores, bites, the call, mending, lockjaw, knock, host rising.
            case "bloom" -> com.jams.relicforge.bloom.relic.BloomRelicFx.apply(ctx, e, target, point);
            default -> {} // motif actions are handled by MotifRuntime; unknown types do nothing
        }
    }

    /** P7b: "prop": a floor payload's small thing in the world (core.visual.FloorProps) on {@code on}, else at the point. */
    private static void prop(CastContext ctx, EffectSpec e, @Nullable LivingEntity on, Vec3 point) {
        int index = com.jams.relicforge.core.visual.FloorProps.index(e.str("prop", ""));
        if (index < 0) return;
        Vec3 at = on != null ? on.getBoundingBox().getCenter() : point;
        float width = on != null ? on.getBbWidth() : 0.6f;
        Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.PROP, at, ctx.hand(), width, index);
    }

    /** rf282: "later": {@code effects} land {@code seconds} on, on {@code target} (if it's still alive and here) or at the point. */
    private static void later(CastContext ctx, EffectSpec e, @Nullable LivingEntity target, Vec3 point) {
        List<EffectSpec> kids = e.children();
        if (kids.isEmpty()) return;
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        // Strange side (RM14 Unfinished): "stay", only if it's still about where it stood.
        double stay = e.num("stay", 0);
        Vec3 stood = target != null ? target.position() : point;
        com.jams.relicforge.effect.RelicScheduler.later(Math.max(1, ticks(ctx, e, 5)), () -> {
            if (caster.isRemoved() || caster.level() != level) return;
            if (target != null && (!target.isAlive() || target.level() != level)) return;
            if (stay > 0 && target != null && target.position().distanceToSqr(stood) > stay * stay) return;
            Vec3 at = target != null ? target.position() : point;
            Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.LATER, at, at, 0, 0);
            for (EffectSpec c : kids) {
                if (target != null) target.invulnerableTime = 0;
                apply(ctx, c, target, at);
            }
        });
    }

    /**
     * rf282: "cloud": a haze {@code radius} round the point (round and a step behind the caster for "self") for
     * {@code seconds}; twice a second its {@code effects} land on everything in it the caster may hurt.
     */
    private static void cloud(CastContext ctx, EffectSpec e, Vec3 point) {
        List<EffectSpec> kids = e.children();
        double radius = Math.max(0.5, e.num("radius", 2.5));
        Vec3 centre = point;
        if (e.target().equals("self")) {
            Vec3 look = new Vec3(ctx.look().x, 0, ctx.look().z);
            centre = ctx.feet().subtract(look.lengthSqr() < 1e-4 ? Vec3.ZERO : look.normalize().scale(1.5));
        }
        final Vec3 c = centre;
        ServerLevel level = ctx.level();
        int pulses = Math.max(1, ticks(ctx, e, 3) / 10);
        com.jams.relicforge.effect.RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 0.6f);
        com.jams.relicforge.effect.RelicScheduler.repeat(1, pulses, 10, i -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != level) return;
            Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.CLOUD, c, c, (float) radius, 0);
            double r2 = radius * radius;
            for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(c, c).inflate(radius, 2.5, radius),
                    v -> Targeting.isValidTarget(ctx, v) && (v.getX() - c.x) * (v.getX() - c.x) + (v.getZ() - c.z) * (v.getZ() - c.z) <= r2)) {
                for (EffectSpec k : kids) apply(ctx, k, v, v.position());
            }
        });
    }

    /**
     * rf258: a data boon's held effect shows as the boon on whoever it's kept up on (the wearer, and allies under a
     * boon like sanctuary), not as the resist or attribute it is.
     */
    private static void heldBoon(CastContext ctx, EffectSpec e, LivingEntity r) {
        String boon = e.str(com.jams.relicforge.core.role.DataBoons.BOON_KEY, "");
        if (boon.isEmpty()) return;
        com.jams.relicforge.effect.Statuses.hold(r, "boon:" + boon, com.jams.relicforge.core.ui.LastingStatus.BOON,
                com.jams.relicforge.core.ui.LastingStatus.boonGlyph(boon), com.jams.relicforge.effect.Statuses.colour(ctx.genome()),
                com.jams.relicforge.core.ui.LastingStatus.BOON.text("#relicforge.boon." + boon));
    }

    /** rf258: "Armor raised" or "Speed lowered" while an attribute change lasts. */
    private static void attributeStatus(CastContext ctx, EffectSpec e, LivingEntity r, int ticks) {
        ResourceLocation id = ResourceLocation.tryParse(e.str("attribute", ""));
        net.minecraft.world.entity.ai.attributes.Attribute attribute = id == null ? null : ForgeRegistries.ATTRIBUTES.getValue(id);
        if (attribute == null) return;
        boolean up = e.num("amount", 0) >= 0, worse = lowerIsBetter(e.str("attribute", ""));
        com.jams.relicforge.core.ui.LastingStatus kind = up
                ? worse ? com.jams.relicforge.core.ui.LastingStatus.RAISED_HARM : com.jams.relicforge.core.ui.LastingStatus.RAISED
                : worse ? com.jams.relicforge.core.ui.LastingStatus.LOWERED_GOOD : com.jams.relicforge.core.ui.LastingStatus.LOWERED;
        com.jams.relicforge.effect.Statuses.show(r, "attribute:" + ctx.genome().seed() + ":" + id, kind,
                com.jams.relicforge.effect.Statuses.colour(ctx.genome()), ticks, kind.text("#" + attribute.getDescriptionId()), null);
    }

    private static final java.util.Map<java.util.UUID, Long> LAST_RELAY = new java.util.HashMap<>();

    /**
     * cast_relic: the caster's selected relic fires at the target for free, at {@code power}. Players
     * only (a bearer has no selection), cast relics only, and never more than once a second per
     * caster, so a relic whose own hits relay can't loop.
     */
    private static void castSelected(CastContext ctx, @Nullable LivingEntity target, double power) {
        if (!(ctx.caster() instanceof net.minecraft.server.level.ServerPlayer player) || ctx.echo() || ctx.depth() > 0) return;
        long now = ctx.level().getGameTime();
        Long last = LAST_RELAY.get(player.getUUID());
        if (last != null && now - last < 20) return;
        com.jams.relicforge.spatial.SpatialCore.get(player).ifPresent(core -> {
            int slot = core.selected();
            com.jams.relicforge.core.relic.RelicGenome g = core.genome(slot);
            com.jams.relicforge.core.cast.CastProfile p = core.profile(slot);
            if (g == null || p == null || !g.isActive() || p.sustained()) return;
            // Only powers that leave the hand: no free conjured weapons, no dashes or blinks moving you, no touch.
            Targeting.Shape shape = Targeting.shapeOf(g.delivery());
            if (shape == Targeting.Shape.DASH || shape == Targeting.Shape.BLINK || shape == Targeting.Shape.TOUCH
                    || shape == Targeting.Shape.GRAPPLE || shape == Targeting.Shape.TELEKINESIS || shape == Targeting.Shape.MARTIAL) return;
            if (g.hasForm() || Roles.REACTIVE_EXCLUDES.stream().anyMatch(t -> RelicContent.pool().get(
                    com.jams.relicforge.core.axis.AxisType.DELIVERY, g.delivery()).map(e -> e.provides().contains(t)).orElse(false))) return;
            LAST_RELAY.put(player.getUUID(), now);
            CastContext relay = CastContext.of(player, g, p, Math.max(0.05, power), false, 0);
            if (target != null && target.isAlive()) relay = relay.aimed(target.getBoundingBox().getCenter().subtract(player.getEyePosition()));
            EffectRunner.fire(relay);
        });
    }

    private static void status(@Nullable LivingEntity target, MobEffect effect, int ticks, int amplifier, LivingEntity source) {
        if (target == null || !target.isAlive()) return;
        if (target instanceof Player) ticks = Math.min(ticks, playerCap(effect));
        if (!effect.isBeneficial()) ticks = com.jams.relicforge.stats.StatEffects.statusTicks(target, effect, ticks);
        target.addEffect(new MobEffectInstance(effect, ticks, amplifier, false, true), source);
    }

    /**
     * Players get control effects in short bursts: losing your controls for six seconds to a
     * zombie's relic isn't fun, a couple of seconds is a scare.
     */
    private static int playerCap(MobEffect effect) {
        if (effect == ModEffects.PUPPETED.get()) return 40;
        if (effect == ModEffects.STUNNED.get()) return 30;
        if (effect == ModEffects.FEARED.get() || effect == ModEffects.CONFUSED.get() || effect == ModEffects.SILENCED.get()) return 60;
        if (effect == ModEffects.ROOTED.get() || effect == ModEffects.TIME_SLOWED.get() || effect == ModEffects.DISARMED.get()) return 50;
        return Integer.MAX_VALUE;
    }

    private static ResourceKind resource(EffectSpec e) {
        return e.str("resource", "mana").equals("stamina") ? ResourceKind.STAMINA : ResourceKind.MANA;
    }

    /** Puts mana or stamina back into the caster's pool, up to its maximum. */
    public static void restore(LivingEntity caster, ResourceKind kind, double amount) {
        Casters.restore(caster, kind, amount);
    }

    /**
     * Everything within the radius (but the caster) is dragged toward the centre, harder the further out. With
     * {@code drown} (rf282, the Undertow), anything in water is dragged down too and loses that much air a second.
     */
    private static void gravityWell(CastContext ctx, Vec3 center, double radius, int ticks, double strength, double drown) {
        ServerLevel level = ctx.level();
        com.jams.relicforge.effect.RelicSounds.play(level, center.x, center.y, center.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.5f, 1.8f);
        RelicScheduler.repeat(1, ticks, 1, i -> {
            if (Casters.gone(ctx.caster())) return;
            if (i % 6 == 0) {
                Visuals.ring(ctx, center.add(0, 0.1, 0), radius * (1 - (i % 18) / 18.0));
                Visuals.burst(ctx, center.add(0, 0.6, 0), 4);
            }
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                    // rf282: Allies.foe, not just Casters.spares (always false for a player): a player's well (and its
                    // drown) leaves teammates, pets and, with PvP off, other players alone, as the other harmful areas do.
                    e -> e != ctx.caster() && e.isAlive() && !e.isSpectator() && !boss(e) && com.jams.relicforge.support.Allies.foe(ctx.caster(), e))) {
                Vec3 to = center.subtract(e.position());
                double d = to.length();
                if (d < 0.6 || d > radius) continue;
                Vec3 pull = to.normalize().scale(0.09 * strength * Math.min(1.5, d / 2));
                boolean under = drown > 0 && e.isInWater();
                e.setDeltaMovement(e.getDeltaMovement().scale(0.85).add(pull.x, under ? -0.04 : pull.y * 0.3 + 0.01, pull.z));
                if (under && !e.canBreatheUnderwater()) e.setAirSupply(Math.max(-19, e.getAirSupply() - (int) Math.ceil(drown / 20)));
                e.hurtMarked = true;
                e.fallDistance = 0;
            }
        });
    }

    /** Caster and target trade places, keeping where each was facing. */
    private static void swap(CastContext ctx, LivingEntity target) {
        LivingEntity caster = ctx.caster();
        caster.stopRiding();
        target.stopRiding();
        Vec3 a = caster.position(), b = target.position();
        Visuals.blink(ctx, a, b, 1.0);
        caster.teleportTo(b.x, b.y, b.z);
        target.teleportTo(a.x, a.y, a.z);
        target.hurtMarked = true;
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), a.x, a.y, a.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.3f);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), b.x, b.y, b.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.9f);
    }
}
