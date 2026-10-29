package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.leaf.margin.MarginRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Rubrics and Seals at work, server side (New Leaf depth pass, step 4). Which are lit is kept on the Spatial Core
 * ({@link SpatialCore#marginKeys}, set by {@link MarginLive}); their numbers are in {@link MarginRules}. Each has one
 * small physical tell, never a line of chat.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MarginKeys {
    private MarginKeys() {}

    /** Whether {@code p} has the Rubric or Seal {@code id} lit. */
    public static boolean has(Player p, String id) {
        if (!(p instanceof ServerPlayer sp)) return false;
        return SpatialCore.get(sp).map(core -> core.marginKeys().contains(id)).orElse(false);
    }

    // ---- melee: Plain Strokes, Bare Knuckle, Wild Swing, Spellblade Pommel -----------------------------------------------

    /** Whether a melee blow from {@code p} may crit at all (Plain Strokes: never). */
    public static boolean mayCrit(ServerPlayer p) {
        return !has(p, "plain_strokes");
    }

    /**
     * A melee blow from {@code p} on {@code victim} after its crit was rolled: what the lit keystones make of it, and
     * their tells.
     */
    public static float melee(ServerPlayer p, LivingEntity victim, float amount, boolean crit, double critMultiplier) {
        java.util.Set<String> keys = SpatialCore.get(p).map(SpatialCore::marginKeys).orElse(java.util.Set.of());
        if (keys.isEmpty()) return amount;
        if (keys.contains("plain_strokes") && victim.getArmorValue() > 0) {
            amount *= (float) MarginRules.plainStrokes(victim.getArmorValue());
            // Tell: flakes of the armour it went straight through.
            burst(p, victim, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.IRON_NUGGET)), 4, 0.15);
        }
        if (keys.contains("bare_knuckle")) {
            if (!p.getMainHandItem().isEmpty()) amount *= (float) MarginRules.KNUCKLE_HELD;
            else if (crit) {
                amount *= (float) ((critMultiplier + MarginRules.KNUCKLE_CRIT) / critMultiplier);
                // Tell: a puff of chalk off the knuckles.
                burst(p, victim, ParticleTypes.WHITE_ASH, 8, 0.05);
            }
        }
        if (keys.contains("wild_swing")) amount *= (float) wild(p);
        if (keys.contains("absent_hand")) amount *= (float) MarginRules.ABSENT_DIRECT;
        if (crit && keys.contains("spellblade_pommel")) pommel(p, victim);
        return amount;
    }

    /** Wild Swing: a roll for any hit (melee or relic); 1 without it. */
    public static double wild(Player p) {
        if (!has(p, "wild_swing")) return 1;
        double f = MarginRules.wild(p.getRandom().nextDouble());
        // Tell: the hardest and softest rolls leave a mark, a spark or a puff.
        if (p instanceof ServerPlayer sp && (f > 1.6 || f < 0.6) && sp.level() instanceof ServerLevel level)
            level.sendParticles(f > 1.6 ? ParticleTypes.CRIT : ParticleTypes.POOF, sp.getX(), sp.getY() + 1.2, sp.getZ(), 2, 0.2, 0.2, 0.2, 0.02);
        return f;
    }

    private static final Map<UUID, Long> POMMEL = new HashMap<>();

    /** Spellblade Pommel: a melee crit casts the first seated relic, free, now and then. */
    private static void pommel(ServerPlayer p, LivingEntity victim) {
        long now = p.level().getGameTime();
        Long last = POMMEL.get(p.getUUID());
        if (last != null && now - last < MarginRules.SPELLBLADE_EVERY) return;
        SpatialCore.get(p).ifPresent(core -> {
            int seat = firstCastable(core);
            if (seat < 0) return;
            RelicGenome g = core.genome(seat);
            CastProfile profile = core.profile(seat);
            POMMEL.put(p.getUUID(), now);
            // Tell: the relic's glyph-light runs down the blade (a quick enchant glint off the hand).
            burst(p, victim, ParticleTypes.ENCHANTED_HIT, 6, 0.1);
            EffectRunner.fire(CastContext.of(p, g, profile, 1, false, 0));
        });
    }

    /** The first seat holding an instant relic that can be cast. */
    private static int firstCastable(SpatialCore core) {
        for (int seat = 0; seat < SpatialCore.SEATS; seat++) {
            RelicGenome g = core.genome(seat);
            CastProfile pr = core.profile(seat);
            if (g == null || pr == null || !g.isActive() || pr.mode() != CastMode.INSTANT || core.leafDark(seat)) continue;
            return seat;
        }
        return -1;
    }

    // ---- Finesse: Featherweight, Spent Spark, Close Work, Untouched, Shock Bloom ---------------------------------------

    /** A crit's damage factor as the lit keystones leave it (Spent Spark: crits deal nothing extra). */
    public static double critMultiplier(Player p, double base) {
        return has(p, "spent_spark") ? 1 : base;
    }

    /** Close Work: a relic hit's factor by how far the target stands. */
    public static double close(Player p, LivingEntity target) {
        if (!has(p, "close_work")) return 1;
        double d = p.distanceTo(target);
        double f = MarginRules.close(d);
        // Tell: point-blank hits puff a little ring of smoke.
        if (d <= MarginRules.CLOSE_NEAR && p instanceof ServerPlayer sp) burst(sp, target, ParticleTypes.SMOKE, 5, 0.02);
        return f;
    }

    private static final Map<UUID, Long> LAST_HIT = new HashMap<>();

    /** Featherweight: a quarter of melee blows glance off. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !has(p, "featherweight")) return;
        var src = event.getSource();
        if (!(src.getEntity() instanceof LivingEntity attacker) || src.getDirectEntity() != attacker || src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) return;
        if (p.getRandom().nextDouble() >= MarginRules.FEATHER_GLANCE) return;
        event.setCanceled(true);
        // Tell: a pale sweep where the blow slid past.
        if (p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
    }

    /** Untouched: less damage after a quiet spell, more just after a hit. */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void untouched(LivingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "untouched") || event.getAmount() <= 0) return;
        long now = p.level().getGameTime();
        Long last = LAST_HIT.put(p.getUUID(), now);
        double f = MarginRules.untouched(last == null ? Long.MAX_VALUE : now - last);
        event.setAmount((float) (event.getAmount() * f));
        // Tell: the first blow after a quiet spell scatters a breath of mist off them.
        if (f < 1 && p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1, p.getZ(), 4, 0.3, 0.3, 0.3, 0.01);
    }

    /** Shock Bloom: foes your lightning kills burst, the burst jumping on to a few more. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bloom(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getSource().getEntity() instanceof ServerPlayer p) || !has(p, "shock_bloom")) return;
        if (!"lightning".equals(com.jams.relicforge.stats.StatEffects.elementOf(event.getSource()))) return;
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level)) return;
        float dmg = (float) Math.min(MarginRules.BLOOM_CAP, dead.getMaxHealth() * MarginRules.BLOOM_SHARE);
        var src = com.jams.relicforge.registry.ModDamageTypes.source(level, com.jams.relicforge.registry.ModDamageTypes.SHOCK, p, p);
        int hit = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(MarginRules.BLOOM_REACH))) {
            if (hit >= MarginRules.BLOOM_TARGETS || e == dead || e == p || !e.isAlive() || !com.jams.relicforge.support.Allies.foe(p, e)) continue;
            e.hurt(src, dmg);
            hit++;
            // Tell: the burst's sparks run to each it jumps to.
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 6, 0.2, 0.3, 0.2, 0.1);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, dead.getX(), dead.getY() + dead.getBbHeight() / 2, dead.getZ(), 14, 0.4, 0.4, 0.4, 0.25);
    }

    // ---- Vitality: Ward Eater, Blood Debt, Shield First, Slipping Shots, Saturated, Quick Mend, Rot Halo, Reserve Blood

    /** Healing that the keystones let through untouched (a hit's own healing, Quick Mend's mend). */
    private static int healingThrough;
    /** The player whose own tick is running (vanilla regeneration happens inside it). */
    private static ServerPlayer ticking;

    /** Runs a heal that isn't regeneration and isn't "other healing" (hits' healing, mends). */
    public static void healing(Runnable heal) {
        healingThrough++;
        try {
            heal.run();
        } finally {
            healingThrough--;
        }
    }

    /** A hit's healing for {@code p}: Ward Eater turns it into absorption (0 left to heal), Blood Debt doubles it. */
    public static double hitHeal(ServerPlayer p, double amount) {
        java.util.Set<String> keys = SpatialCore.get(p).map(SpatialCore::marginKeys).orElse(java.util.Set.of());
        if (keys.contains("ward_eater")) {
            float was = p.getAbsorptionAmount();
            p.setAbsorptionAmount((float) Math.min(MarginRules.WARD_CAP, Math.max(was, was + amount)));
            // Tell: a faint gold shimmer where the health would have gone.
            if (p.getAbsorptionAmount() > was && p.tickCount % 10 == 0 && p.level() instanceof ServerLevel level)
                level.sendParticles(new DustParticleOptions(new Vector3f(0.95f, 0.8f, 0.3f), 0.7f), p.getX(), p.getY() + 1, p.getZ(), 3, 0.3, 0.4, 0.3, 0);
            return 0;
        }
        if (keys.contains("blood_debt")) amount *= MarginRules.BLOOD_DEBT_HEAL;
        return amount;
    }

    /**
     * Whether the Spatial Core's own health regeneration may heal {@code p} now: not under Blood Debt or Mana Tithe
     * (Mana Tithe pours it into Mana instead).
     */
    public static boolean regenerates(ServerPlayer p, double amount) {
        if (has(p, "mana_tithe")) {
            tithe(p, amount);
            return false;
        }
        return !has(p, "blood_debt");
    }

    private static void tithe(ServerPlayer p, double health) {
        SpatialCore.get(p).ifPresent(core -> {
            double max = SpatialCore.max(p, com.jams.relicforge.core.cast.ResourceKind.MANA);
            var pool = core.pool(com.jams.relicforge.core.cast.ResourceKind.MANA);
            if (pool.current() >= max) return;
            pool.set(Math.min(max, pool.current() + health * MarginRules.TITHE_MANA), max);
            core.markStateDirty();
        });
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void healed(net.minecraftforge.event.entity.living.LivingHealEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || healingThrough > 0) return;
        java.util.Set<String> keys = SpatialCore.get(p).map(SpatialCore::marginKeys).orElse(java.util.Set.of());
        if (keys.isEmpty()) return;
        // Regeneration (food, potions: anything healing inside their own tick) is forbidden by Blood Debt and Mana Tithe.
        if (ticking == p && (keys.contains("blood_debt") || keys.contains("mana_tithe"))) {
            if (keys.contains("mana_tithe")) tithe(p, event.getAmount());
            event.setCanceled(true);
            return;
        }
        if (keys.contains("quick_mend")) event.setAmount((float) (event.getAmount() * MarginRules.QUICK_OTHER));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void own(TickEvent.PlayerTickEvent event) {
        if (!(event.player instanceof ServerPlayer p)) return;
        if (event.phase == TickEvent.Phase.START) ticking = p;
        else if (ticking == p) ticking = null;
    }

    /** Shield First (a raised shield stops every hit) and Slipping Shots (a third of projectiles miss). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void guarded(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        var src = event.getSource();
        if (p.isBlocking() && !src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD) && !src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                && has(p, "shield_first")) {
            event.setCanceled(true);
            ItemStack shield = p.getUseItem();
            if (!shield.isEmpty()) shield.hurtAndBreak(1, p, e -> e.broadcastBreakEvent(p.getUsedItemHand()));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.SHIELD_BLOCK, net.minecraft.sounds.SoundSource.PLAYERS, 0.9f, 0.8f + p.getRandom().nextFloat() * 0.4f);
            return;
        }
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) && has(p, "slipping_shots") && p.getRandom().nextDouble() < MarginRules.SLIP_MISS) {
            event.setCanceled(true);
            // Tell: a little puff where it went past.
            if (p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + 1, p.getZ(), 3, 0.3, 0.3, 0.3, 0.01);
        }
    }

    /** Slipping Shots' cost (melee lands harder) and Quick Mend (a crit heals its striker at once). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void dealt(LivingDamageEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0) return;
        var src = event.getSource();
        if (event.getEntity() instanceof ServerPlayer p && src.getEntity() instanceof LivingEntity a && src.getDirectEntity() == a
                && !src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) && has(p, "slipping_shots"))
            event.setAmount((float) (event.getAmount() * MarginRules.SLIP_MELEE));
        if (src.getEntity() instanceof ServerPlayer striker && striker != event.getEntity() && has(striker, "quick_mend")
                && MarginLive.critNow(striker)) {
            float mend = (float) (event.getAmount() * MarginRules.QUICK_MEND);
            if (mend > 0 && striker.getHealth() < striker.getMaxHealth()) {
                healing(() -> striker.heal(mend));
                // Tell: a bright red mote jumps back to the striker.
                if (striker.level() instanceof ServerLevel level)
                    level.sendParticles(new DustParticleOptions(new Vector3f(0.9f, 0.15f, 0.2f), 1f), striker.getX(), striker.getY() + 1.2, striker.getZ(), 3, 0.2, 0.2, 0.2, 0);
            }
        }
    }

    /** Whether a toggle or a channel is up (Reserve Blood's toughness). */
    public static boolean sustaining(SpatialCore core) {
        return core.toggledMask() != 0 || core.channeling() >= 0;
    }

    /** Reserve Blood: a sustained power's Mana paid in health instead; false when it would take the last of it. */
    public static boolean payInBlood(ServerPlayer p, double mana) {
        float cost = (float) (mana * MarginRules.RESERVE_HEALTH_PER_MANA);
        if (p.getHealth() - cost < 1) return false;
        p.setHealth(p.getHealth() - cost);
        // Tell: now and then a drop of blood runs down into the power.
        if (p.tickCount % 15 == 0 && p.level() instanceof ServerLevel level)
            level.sendParticles(new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.05f), 0.8f), p.getX(), p.getY() + 1.1, p.getZ(), 1, 0.15, 0.1, 0.15, 0);
        return true;
    }

    /** Rot Halo: once a second, corrosion on every foe near; in a fight, the wearer pays a little too. */
    private static void rot(ServerPlayer p) {
        if (!has(p, "rot_halo") || !(p.level() instanceof ServerLevel level)) return;
        double vitality = com.jams.relicforge.stats.StatValues.attributes(p).getOrDefault(com.jams.relicforge.core.stats.Attribute.VITALITY, 0.0);
        float dmg = (float) MarginRules.rot(vitality);
        var src = com.jams.relicforge.registry.ModDamageTypes.source(level, com.jams.relicforge.cast.ElementStyle.of("corrosive").damage(), p, p);
        boolean any = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(MarginRules.ROT_REACH))) {
            if (e == p || !e.isAlive() || e.distanceTo(p) > MarginRules.ROT_REACH || !com.jams.relicforge.support.Allies.foe(p, e)) continue;
            e.hurt(src, dmg);
            any = true;
        }
        boolean fighting = SpatialCore.get(p).map(core -> !core.stats().outOfCombat(level.getGameTime())).orElse(false);
        if (fighting && p.getHealth() > 1) p.setHealth(Math.max(1, p.getHealth() - (float) (p.getMaxHealth() * MarginRules.ROT_SELF)));
        // Tell: a sickly green haze hangs round them while anything is in it.
        if (any || fighting)
            level.sendParticles(new DustParticleOptions(new Vector3f(0.45f, 0.6f, 0.15f), 1.1f), p.getX(), p.getY() + 0.4, p.getZ(), 10, 1.6, 0.3, 1.6, 0);
    }

    // Saturated: the two latest brews' effects, kept up.
    private static final Map<UUID, java.util.LinkedList<List<net.minecraft.world.effect.MobEffectInstance>>> BREWS = new HashMap<>();

    /** What {@code p} has on before a brew is drunk (null without Saturated). */
    public static Map<net.minecraft.world.effect.MobEffect, Integer> effectsBefore(ServerPlayer p) {
        if (!has(p, "saturated")) return null;
        Map<net.minecraft.world.effect.MobEffect, Integer> out = new HashMap<>();
        for (var e : p.getActiveEffects()) out.put(e.getEffect(), e.getDuration());
        return out;
    }

    /** After a brew under Saturated: what it gave is remembered (the two latest); returns how much more toxic it is. */
    public static double drank(ServerPlayer p, Map<net.minecraft.world.effect.MobEffect, Integer> before) {
        List<net.minecraft.world.effect.MobEffectInstance> gave = new ArrayList<>();
        for (var e : p.getActiveEffects()) {
            Integer was = before.get(e.getEffect());
            if ((was == null || e.getDuration() > was) && e.getEffect().isBeneficial()) gave.add(new net.minecraft.world.effect.MobEffectInstance(e));
        }
        if (!gave.isEmpty()) {
            var list = BREWS.computeIfAbsent(p.getUUID(), u -> new java.util.LinkedList<>());
            list.addFirst(gave);
            while (list.size() > 2) list.removeLast();
        }
        return MarginRules.SATURATED_TOXIC;
    }

    private static void saturated(ServerPlayer p) {
        var list = BREWS.get(p.getUUID());
        if (list == null) return;
        if (!has(p, "saturated")) {
            BREWS.remove(p.getUUID());
            return;
        }
        for (var brew : list)
            for (var e : brew) {
                var on = p.getEffect(e.getEffect());
                if (on == null || on.getDuration() < 60)
                    p.addEffect(new net.minecraft.world.effect.MobEffectInstance(e.getEffect(), 220, e.getAmplifier(), false, true, true));
            }
    }

    // ---- Intellect: Single Tongue, Changing Tides, One Colour, Spent Will, Starlit / Favoured Relic, Many Ribbons -------
    // ---- and the afflictions: Long Agony, Slow Fade, Spreading Rot, Tainted Air -----------------------------------------

    private static java.util.Set<String> keys(LivingEntity e) {
        return e instanceof ServerPlayer p ? SpatialCore.get(p).map(SpatialCore::marginKeys).orElse(java.util.Set.of()) : java.util.Set.of();
    }

    /** The one element every relic of {@code p}'s deals (One Colour: void; Single Tongue: their most-cast), or null. */
    public static String spoken(ServerPlayer p) {
        java.util.Set<String> keys = keys(p);
        if (keys.contains("one_colour")) return "void";
        if (keys.contains("single_tongue")) return MarginLive.most(p);
        return null;
    }

    /** Cast levels added to {@code g} (Starlit Relics, Favoured Relic: the first seated relic). */
    public static int levels(ServerPlayer p, RelicGenome g) {
        java.util.Set<String> keys = keys(p);
        if (keys.isEmpty() || g == null) return 0;
        boolean favoured = SpatialCore.get(p).map(core -> {
            int first = firstSeated(core);
            return first >= 0 && core.genome(first).seed() == g.seed();
        }).orElse(false);
        return MarginRules.levels(keys, favoured);
    }

    private static int firstSeated(SpatialCore core) {
        for (int seat = 0; seat < SpatialCore.SEATS; seat++) if (core.genome(seat) != null) return seat;
        return -1;
    }

    /** Changing Tides: the element each foe was last struck by, and until when (entity id). */
    private static final Map<Integer, Object[]> TIDES = new HashMap<>();

    /** A relic hit from {@code p}: One Colour, Spent Will, Many Ribbons, Changing Tides, Shock Bloom's cost. */
    public static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        java.util.Set<String> keys = keys(p);
        if (keys.isEmpty()) return 1;
        String spoken = spoken(p);
        String element = spoken != null ? spoken : ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        double f = 1;
        if (keys.contains("one_colour")) f *= MarginRules.ONE_COLOUR;
        if (keys.contains("nerve_fire")) f *= nerve(p, target);
        if (keys.contains("grounding_rod")) f *= rod(p, target);
        if (keys.contains("shock_bloom") && "lightning".equals(element)) f *= MarginRules.BLOOM_LIGHTNING;
        if (keys.contains("spent_will")) f *= MarginRules.will(MarginLive.spent(p));
        if (keys.contains("many_ribbons")) f *= MarginRules.ribbons(MarginLive.ribbons(p));
        if (keys.contains("changing_tides") && !element.isEmpty()) {
            long now = p.level().getGameTime();
            Object[] mark = TIDES.get(target.getId());
            String marked = mark != null && (long) mark[1] >= now ? (String) mark[0] : null;
            f *= MarginRules.tides(element, marked);
            TIDES.put(target.getId(), new Object[] {element, now + MarginRules.TIDES_TICKS});
            if (TIDES.size() > 512) TIDES.values().removeIf(m -> (long) m[1] < now);
            // Tell: the element's colour flickers on the foe as it changes.
            if (!element.equals(marked) && p.level() instanceof ServerLevel level) {
                int c = com.jams.relicforge.cast.ElementStyle.of(element).color();
                level.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1f),
                        target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(), 5, target.getBbWidth() * 0.3, 0.2, target.getBbWidth() * 0.3, 0);
            }
        }
        return f;
    }

    /** An affliction's stacks laid by {@code caster}: {duration, max} as their keystones have it. */
    public static int[] stacks(LivingEntity caster, int duration, int max) {
        return MarginRules.stacks(duration, max, keys(caster));
    }

    /** What an affliction's tick deals, from {@code p}'s keystones. */
    public static double afflictionTick(ServerPlayer p) {
        return MarginRules.afflictionTick(keys(p));
    }

    /** Tainted Air: every two seconds, the afflictions {@code p} has laid settle on every foe near them. */
    private static void taint(ServerPlayer p) {
        if (!has(p, "tainted_air") || !(p.level() instanceof ServerLevel level)) return;
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(MarginRules.TAINT_REACH),
                e -> e != p && e.isAlive() && e.distanceTo(p) <= MarginRules.TAINT_REACH && com.jams.relicforge.support.Allies.foe(p, e));
        LivingEntity from = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(16), e -> e != p && e.isAlive()))
            if (com.jams.relicforge.effect.AfflictionService.carries(e, p.getUUID())) {
                from = e;
                break;
            }
        if (from == null) return;
        for (LivingEntity e : near) {
            if (e == from || !com.jams.relicforge.effect.AfflictionService.spread(from, e, p.getUUID())) continue;
            // Tell: a thin greyish breath drifts onto each it settles on.
            level.sendParticles(ParticleTypes.ASH, e.getX(), e.getY() + e.getBbHeight() * 0.8, e.getZ(), 8, e.getBbWidth() * 0.4, 0.3, e.getBbWidth() * 0.4, 0);
        }
    }

    /** Spreading Rot: a carrier dies, and what the caster laid on it jumps to the nearest two foes. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void spreadOnDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel level)) return;
        TIDES.remove(dead.getId());
        for (ServerPlayer p : level.players()) {
            if (p.distanceTo(dead) > 48 || !has(p, "spreading_rot") || !com.jams.relicforge.effect.AfflictionService.carries(dead, p.getUUID())) continue;
            List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(MarginRules.ROT_JUMP_REACH),
                    e -> e != dead && e != p && e.isAlive() && com.jams.relicforge.support.Allies.foe(p, e));
            near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(dead)));
            int jumped = 0;
            for (LivingEntity e : near) {
                if (jumped >= MarginRules.ROT_JUMPS) break;
                if (!com.jams.relicforge.effect.AfflictionService.spread(dead, e, p.getUUID())) continue;
                jumped++;
                // Tell: a dark trail of motes from the dead to each it jumps to.
                Vec3 a = dead.position().add(0, dead.getBbHeight() * 0.5, 0), b = e.position().add(0, e.getBbHeight() * 0.5, 0);
                for (int i = 1; i <= 6; i++) {
                    Vec3 at = a.lerp(b, i / 7.0);
                    level.sendParticles(new DustParticleOptions(new Vector3f(0.25f, 0.3f, 0.12f), 0.9f), at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
                }
            }
        }
    }

    // ---- Spirit: One Well, Falling Well -------------------------------------------------------------------------------

    private static final Map<UUID, Long> FALLING = new HashMap<>();

    /** Falling Well: a Mana cast sets the well falling (or keeps it falling) for three seconds. */
    static void fall(ServerPlayer p) {
        if (!has(p, "falling_well")) return;
        SpatialCore.get(p).ifPresent(core -> {
            if (core.pool(com.jams.relicforge.core.cast.ResourceKind.MANA).current() <= 0) return;
            FALLING.put(p.getUUID(), p.level().getGameTime() + MarginRules.WELL_TICKS);
            core.marginFalling(true);
        });
    }

    /**
     * The pools a keystone runs this tick instead of plain regeneration: One Well (both, as one) and Falling Well (Mana
     * drains while it falls, then stays still until it stops).
     */
    public static java.util.Set<com.jams.relicforge.core.cast.ResourceKind> pools(ServerPlayer p, SpatialCore core) {
        java.util.Set<String> keys = core.marginKeys();
        if (keys.isEmpty()) {
            if (core.marginFalling()) core.marginFalling(false);
            return java.util.Set.of();
        }
        var MANA = com.jams.relicforge.core.cast.ResourceKind.MANA;
        var STAMINA = com.jams.relicforge.core.cast.ResourceKind.STAMINA;
        java.util.Set<com.jams.relicforge.core.cast.ResourceKind> own = java.util.EnumSet.noneOf(com.jams.relicforge.core.cast.ResourceKind.class);
        Long until = FALLING.get(p.getUUID());
        boolean falling = keys.contains("falling_well") && until != null && p.level().getGameTime() <= until;
        var mana = core.pool(MANA);
        double manaMax = SpatialCore.max(p, MANA);
        if (falling) {
            double left = mana.current() - manaMax * MarginRules.WELL_DRAIN / 20.0;
            mana.set(Math.max(0, left), manaMax);
            if (left <= 0) FALLING.remove(p.getUUID());
            // Tell: blue motes run off the hands while the well falls.
            if (p.tickCount % 6 == 0 && p.level() instanceof ServerLevel level)
                level.sendParticles(new DustParticleOptions(new Vector3f(0.35f, 0.5f, 1f), 0.7f), p.getX(), p.getY() + 1, p.getZ(), 2, 0.3, 0.2, 0.3, 0);
            own.add(MANA);
        } else if (until != null) FALLING.remove(p.getUUID());
        core.marginFalling(falling && FALLING.containsKey(p.getUUID()));
        if (keys.contains("one_well") && !falling) {
            var stamina = core.pool(STAMINA);
            double staminaMax = SpatialCore.max(p, STAMINA);
            double[] both = MarginRules.oneWell(mana.current(), manaMax, SpatialCore.regen(p, MANA), stamina.current(), staminaMax,
                    core.flying() ? 0 : SpatialCore.regen(p, STAMINA));
            mana.set(both[0], manaMax);
            stamina.set(both[1], staminaMax);
            own.add(MANA);
            own.add(STAMINA);
        }
        return own;
    }

    // ---- Resolve: Mind Ballast, Nerve Fire, Absent Hand, Volatile Kin, Grounding Rod -----------------------------------

    /** Mind Ballast: part of the damage comes off Mana first. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void ballast(LivingDamageEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0 || !has(p, "mind_ballast")) return;
        SpatialCore.get(p).ifPresent(core -> {
            var mana = core.pool(com.jams.relicforge.core.cast.ResourceKind.MANA);
            double soaked = MarginRules.ballast(event.getAmount(), mana.current());
            if (soaked <= 0) return;
            mana.set(mana.current() - soaked, SpatialCore.max(p, com.jams.relicforge.core.cast.ResourceKind.MANA));
            core.markStateDirty();
            event.setAmount((float) (event.getAmount() - soaked));
            // Tell: a blue flash off them where the Mana took it.
            if (p.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.ENCHANT, p.getX(), p.getY() + 1, p.getZ(), 10, 0.3, 0.5, 0.3, 0.4);
        });
    }

    /** Nerve Fire: relic hits are stronger below half health (tell: embers off the hit). */
    public static double nerve(ServerPlayer p, LivingEntity target) {
        if (!has(p, "nerve_fire") || p.getHealth() >= p.getMaxHealth() * MarginRules.NERVE_UNDER) return 1;
        burst(p, target, ParticleTypes.SMALL_FLAME, 3, 0.02);
        return MarginRules.NERVE_POWER;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void nerveHeal(net.minecraftforge.event.entity.living.LivingHealEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer p && has(p, "nerve_fire"))
            event.setAmount((float) (event.getAmount() * MarginRules.NERVE_HEAL));
    }

    /** Absent Hand: how many more sentinels and summons {@code owner} may keep. */
    public static int moreHands(LivingEntity owner) {
        return owner instanceof ServerPlayer p && has(p, "absent_hand") ? MarginRules.ABSENT_MORE : 0;
    }

    /** Volatile Kin: a summon's life. */
    public static int summonLife(LivingEntity owner, int life) {
        return owner instanceof ServerPlayer p && has(p, "volatile_kin") ? (int) Math.round(life * MarginRules.KIN_LIFE) : life;
    }

    /** Volatile Kin: a summon bursts as it dies, hurting its owner's foes round it. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void kinBurst(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel level)) return;
        var tag = dead.getPersistentData().getCompound(com.jams.relicforge.effect.Summons.TAG);
        if (!tag.hasUUID("Owner") || !(level.getPlayerByUUID(tag.getUUID("Owner")) instanceof ServerPlayer owner) || !has(owner, "volatile_kin")) return;
        float dmg = (float) (MarginRules.KIN_FLAT + dead.getMaxHealth() * MarginRules.KIN_SHARE);
        var src = com.jams.relicforge.registry.ModDamageTypes.source(level, com.jams.relicforge.registry.ModDamageTypes.KINETIC, dead, owner);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(MarginRules.KIN_REACH),
                e -> e != dead && e != owner && e.isAlive() && com.jams.relicforge.support.Allies.foe(owner, e)))
            e.hurt(src, dmg);
        level.sendParticles(ParticleTypes.EXPLOSION, dead.getX(), dead.getY() + dead.getBbHeight() / 2, dead.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** Grounding Rod: the reader's armour (without the rod's own taking) by player, for relic hits. */
    private static final Map<UUID, Double> ROD = new HashMap<>();
    private static final UUID ROD_ARMOUR = UUID.nameUUIDFromBytes("relicforge:margin/grounding_rod".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    /** Grounding Rod: armour no longer stops damage, but feeds relic hits on foes near (looked at once a second). */
    private static void rod(ServerPlayer p) {
        var inst = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
        if (inst == null) return;
        if (!has(p, "grounding_rod")) {
            ROD.remove(p.getUUID());
            set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, ROD_ARMOUR, 0);
            return;
        }
        var mine = inst.getModifier(ROD_ARMOUR);
        double armour = inst.getValue() - (mine == null ? 0 : mine.getAmount());
        ROD.put(p.getUUID(), armour);
        set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, ROD_ARMOUR, -armour);
    }

    /** Grounding Rod: a relic hit's factor (tell: a crackle where it grounds through the foe). */
    public static double rod(ServerPlayer p, LivingEntity target) {
        Double armour = ROD.get(p.getUUID());
        if (armour == null || armour <= 0 || p.distanceTo(target) > MarginRules.ROD_REACH) return 1;
        burst(p, target, ParticleTypes.ELECTRIC_SPARK, 3, 0.05);
        return MarginRules.rod(armour);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void jumpCrit(CriticalHitEvent event) {
        // Plain Strokes: no jump crits either.
        if (event.getEntity() instanceof ServerPlayer p && has(p, "plain_strokes")) event.setResult(Event.Result.DENY);
    }

    // ---- Unflinching ---------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void knocked(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !has(p, "unflinching")) return;
        event.setCanceled(true);
        // Tell: the ground underfoot scuffs where the blow should have moved them.
        if (p.level() instanceof ServerLevel level) {
            BlockState under = level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ()));
            if (!under.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), p.getX(), p.getY() + 0.05, p.getZ(), 8, 0.3, 0.02, 0.3, 0.05);
        }
    }

    // ---- Borrowed Hours ------------------------------------------------------------------------------------------------

    private record Debt(double perTick, int left) {}

    private static final Map<UUID, List<Debt>> OWED = new HashMap<>();
    private static boolean paying;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingDamageEvent event) {
        if (paying || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "borrowed_hours")) return;
        float amount = event.getAmount();
        if (!MarginRules.borrows(amount, p.getMaxHealth())) return;
        event.setAmount(0);
        OWED.computeIfAbsent(p.getUUID(), u -> new ArrayList<>()).add(new Debt(amount / (double) MarginRules.BORROW_TICKS, MarginRules.BORROW_TICKS));
    }

    private static final UUID FEATHER_ARMOUR = UUID.nameUUIDFromBytes("relicforge:margin/featherweight/armour".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final UUID FEATHER_TOUGH = UUID.nameUUIDFromBytes("relicforge:margin/featherweight/toughness".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    /** Featherweight: armour heavier than leather counts for nothing (looked at once a second). */
    private static void featherweight(ServerPlayer p) {
        double armour = 0, tough = 0;
        if (has(p, "featherweight")) {
            for (ItemStack worn : p.getArmorSlots()) {
                if (worn.getItem() instanceof net.minecraft.world.item.ArmorItem a && a.getMaterial() != net.minecraft.world.item.ArmorMaterials.LEATHER) {
                    armour += a.getDefense();
                    tough += a.getToughness();
                }
            }
        }
        set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, FEATHER_ARMOUR, -armour);
        set(p, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS, FEATHER_TOUGH, -tough);
    }

    private static void set(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount) {
        var inst = p.getAttribute(attribute);
        if (inst == null) return;
        var now = inst.getModifier(id);
        if (now != null && Math.abs(now.getAmount() - amount) < 1e-9) return;
        if (now != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id, "margin", amount,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % 20 == 7) {
            featherweight(p);
            rod(p);
            saturated(p);
        }
        if (p.tickCount % 20 == 11) rot(p);
        if (p.tickCount % MarginRules.TAINT_EVERY == 13) taint(p);
        List<Debt> debts = OWED.get(p.getUUID());
        if (debts == null) return;
        if (!p.isAlive()) {
            OWED.remove(p.getUUID());
            return;
        }
        double due = 0;
        List<Debt> next = new ArrayList<>();
        for (Debt d : debts) {
            due += d.perTick();
            if (d.left() > 1) next.add(new Debt(d.perTick(), d.left() - 1));
        }
        if (next.isEmpty()) OWED.remove(p.getUUID());
        else OWED.put(p.getUUID(), next);
        float health = p.getHealth() - (float) due;
        if (health > 0) p.setHealth(health);
        else {
            paying = true;
            try {
                p.invulnerableTime = 0;
                p.hurt(p.damageSources().magic(), (float) due + 1);
            } finally {
                paying = false;
            }
        }
        // Tell: while owing, slow dark drops fall from them.
        if (p.tickCount % 10 == 0 && p.level() instanceof ServerLevel level)
            level.sendParticles(new DustParticleOptions(new Vector3f(0.35f, 0.02f, 0.04f), 0.8f), p.getX(), p.getY() + 0.9, p.getZ(), 1, 0.2, 0.3, 0.2, 0);
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_HIT.remove(event.getEntity().getUUID());
        BREWS.remove(event.getEntity().getUUID());
        FALLING.remove(event.getEntity().getUUID());
        ROD.remove(event.getEntity().getUUID());
        OWED.remove(event.getEntity().getUUID());
        POMMEL.remove(event.getEntity().getUUID());
    }

    static void burst(ServerPlayer p, LivingEntity at, net.minecraft.core.particles.ParticleOptions particle, int count, double speed) {
        if (p.level() instanceof ServerLevel level)
            level.sendParticles(particle, at.getX(), at.getY() + at.getBbHeight() * 0.6, at.getZ(), count, at.getBbWidth() * 0.3, 0.2, at.getBbWidth() * 0.3, speed);
    }
}
