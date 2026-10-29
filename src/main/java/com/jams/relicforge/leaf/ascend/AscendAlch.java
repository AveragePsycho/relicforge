package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.alchemy.AlchemyService;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * The Alchemist's Ascendancy (New Leaf depth pass, step 5b). Roots: Strong Stomach, Measured Dose, Lingering Draught.
 * Toxicologist leans into toxicity and splash flasks, Physician doses the crew, Transmuter turns a dose into power and
 * into a relic's element. Trials: a dose drunk at nine tenths toxicity and lived through, fifty doses, eight different
 * brews, and a boss brought down soon after a dose. Tells: the brew's own mist, green fumes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendAlch {
    private AscendAlch() {}

    static final int TEAL = 0x3FB0A0;
    /** Measured Dose: refills this much more. Lingering Draught: the dose's strength lasts this many times as long. */
    static final double MEASURED = 0.1, LINGERING = 2;
    /** Tolerance: brews are this toxic. Fumes: above this toxicity, foes this close are poisoned. */
    static final double TOLERANCE = 0.75, FUMES_AT = 50, FUMES_RANGE = 3;
    /** Wide Splash: splash flasks burst this much wider. Plague Flask: bursts again this many times, this far apart. */
    static final double WIDE_SPLASH = 1.5;
    static final int PLAGUE_BURSTS = 2, PLAGUE_GAP = 40;
    static final double PLAGUE_STRENGTH = 0.6;
    /** Shared Cup: crew this close get this share of your refill. Steady Pulse: a dose heals this share. */
    static final double SHARED_RANGE = 6, SHARED_SHARE = 0.25, STEADY_PULSE = 0.1;
    /** Field Surgery: crew this close heal this share of their health. Catalyst: the share off every cooldown. */
    static final double SURGERY_RANGE = 8, SURGERY = 0.2, CATALYST = 0.2;
    /** Philosopher's Draught: how long a dose's element holds. */
    static final int PHILOSOPHER_TICKS = 400;
    /** Trials: how toxic counts as the brink, how long to live after, kinds of brew, how soon after a dose a boss falls. */
    static final double BRINK = 90;
    static final int BRINK_LIVE = 600, KINDS = 8, BOSS_AFTER = 400;

    private static final class Live {
        long brinkAt = Long.MIN_VALUE, lastDose = Long.MIN_VALUE / 2, spokenUntil = Long.MIN_VALUE;
        String spoken;
        final Set<String> kinds = new HashSet<>();
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.ALCHEMIST, id);
    }

    // ---- what the game's code asks ----------------------------------------------------------------------------------

    public static double refill(ServerPlayer p) {
        return PathRules.ALCHEMIST_DOSE_REFILL + (has(p, "measured_dose") ? MEASURED : 0);
    }

    public static int empowerTicks(ServerPlayer p) {
        return (int) (PathRules.ALCHEMIST_EMPOWER_TICKS * (has(p, "lingering_draught") ? LINGERING : 1));
    }

    public static double toxicBy(ServerPlayer p) {
        return has(p, "tolerance") ? TOLERANCE : 1;
    }

    public static double splashBy(ServerPlayer p) {
        return has(p, "wide_splash") ? WIDE_SPLASH : 1;
    }

    /** Philosopher's Draught: the element a recent dose lends every relic, or null. */
    public static String spoken(ServerPlayer p) {
        Live l = LIVE.peek(p);
        return l != null && l.spoken != null && p.level().getGameTime() < l.spokenUntil ? l.spoken : null;
    }

    /** Plague Flask: the flask's burst goes off again on the spot, weaker. */
    public static void splashed(ServerPlayer p, ServerLevel level, Vec3 at, Brew brew, double freshness) {
        if (!has(p, "plague_flask")) return;
        RelicScheduler.repeat(PLAGUE_GAP, PLAGUE_BURSTS, PLAGUE_GAP, i -> AlchemyService.splash(level, at, brew, p, freshness * PLAGUE_STRENGTH, false));
    }

    /** A dose drunk by {@code p}. */
    static void drank(ServerPlayer p, Brew brew) {
        if (!AscendKit.walks(p, Path.ALCHEMIST)) return;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        l.lastDose = now;
        AscendService.advance(p, "alch_doses", 1);
        if (brew != null && l.kinds.add(brew.name()) && l.kinds.size() <= KINDS) AscendService.advance(p, "alch_kinds", 1);
        if (AlchemyService.toxicity(p) >= BRINK && l.brinkAt == Long.MIN_VALUE) l.brinkAt = now;
        if (has(p, "steady_pulse")) p.heal((float) (p.getMaxHealth() * STEADY_PULSE));
        if (has(p, "catalyst")) AscendKit.cooldowns(p, CATALYST);
        if (brew != null && !brew.element().isEmpty() && has(p, "philosophers_draught")) {
            l.spoken = brew.element();
            l.spokenUntil = now + PHILOSOPHER_TICKS;
        }
        boolean cup = has(p, "shared_cup"), surgery = has(p, "field_surgery");
        if (!cup && !surgery) return;
        for (ServerPlayer o : Crews.near(p, p.position(), Math.max(SHARED_RANGE, SURGERY_RANGE))) {
            if (o == p) continue;
            double d = o.distanceTo(p);
            if (cup && d <= SHARED_RANGE) SpatialCore.get(o).ifPresent(core -> {
                for (ResourceKind k : ResourceKind.values()) {
                    var pool = core.pool(k);
                    double max = SpatialCore.max(o, k);
                    pool.set(Math.min(max, pool.current() + max * refill(p) * SHARED_SHARE), max);
                }
                core.markResourcesDirty();
            });
            if (surgery && d <= SURGERY_RANGE) o.heal((float) (o.getMaxHealth() * SURGERY));
            AscendKit.motes(o, TEAL, 6, 0.8f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        if (dead instanceof ServerPlayer p) {
            Live l = LIVE.peek(p);
            if (l != null) l.brinkAt = Long.MIN_VALUE;
            return;
        }
        if (!AscendKit.boss(dead)) return;
        long now = dead.level().getGameTime();
        for (ServerPlayer p : AscendKit.walkersNear(dead, Path.ALCHEMIST))
            if (now - LIVE.of(p).lastDose <= BOSS_AFTER) AscendService.advance(p, "alch_boss", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!AscendKit.walks(p, Path.ALCHEMIST) || !p.isAlive()) return;
        Live l = LIVE.peek(p);
        if (l != null && l.brinkAt != Long.MIN_VALUE && p.level().getGameTime() - l.brinkAt >= BRINK_LIVE) {
            l.brinkAt = Long.MIN_VALUE;
            AscendService.advance(p, "alch_brink", 1);
        }
        // Fumes: deep in toxicity, what stands close to you chokes.
        if (has(p, "fumes") && AlchemyService.toxicity(p) >= FUMES_AT) {
            boolean any = false;
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(FUMES_RANGE))) {
                if (m.distanceTo(p) > FUMES_RANGE || !Allies.foe(p, m)) continue;
                m.addEffect(new MobEffectInstance(MobEffects.POISON, 40, 0));
                any = true;
            }
            if (any) AscendKit.motes(p, 0x6E9A2A, 4, 1f);
        }
    }
}
