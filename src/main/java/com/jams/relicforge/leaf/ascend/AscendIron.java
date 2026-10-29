package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.martial.Martial;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * The Iron Hands Ascendancy (New Leaf depth pass, step 5c). Roots: Iron Breath, Hard Palms, Steady Stance. Fist School
 * strikes on and on, Iron Body takes blows on Stamina, Pressure Points numbs and silences. Trials: an elite killed by
 * an art, a thousand art hits, thirty art hits without being hit, and a Department Head beaten casting nothing but
 * arts. Tells: steel-grey motes, a dull clang when Stamina soaks a blow.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendIron {
    private AscendIron() {}

    static final int STEEL = 0x8A8F96;
    /** First Form: arts hit harder. Shatter Point: arts on a slowed foe. Closing Distance: ranged relics cost this, not double. */
    static final double FIRST_FORM = 1.1, SHATTER_POINT = 1.15, CLOSING = 1.5;
    /** Nerve Strike, Numbing Blow and Severed Meridian: how long; how often one foe can be silenced again. */
    static final int NERVE_TICKS = 40, NUMB_TICKS = 40, SILENCE_TICKS = 40, SILENCE_EVERY = 120;
    /** Thousand Palms: an art hit takes this off the arts' cooldowns while Stamina is above half. */
    static final double THOUSAND_PALMS = 0.15;
    /** Unbreaking: a blow past this share of max health lands this much softer. */
    static final double UNBREAKING_AT = 0.25, UNBREAKING = 0.8;
    /** Iron Skin: the share of a blow Stamina takes, and the Stamina a point costs. */
    static final double IRON_SKIN = 0.5, SKIN_COST = 3;
    static final int CREDIT = 10;

    private static final class Live {
        long lastOtherCast = Long.MIN_VALUE / 2, lastArtHit = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    private static final Map<Integer, Long> SILENCED = new HashMap<>();

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.IRON_HANDS, id);
    }

    static double rangedBy(ServerPlayer p) {
        return has(p, "closing_distance") ? CLOSING / PathRules.IRON_RANGED_COST : 1;
    }

    static void cast(ServerPlayer p, CastContext ctx) {
        if (!Martial.is(ctx.genome())) LIVE.of(p).lastOtherCast = p.level().getGameTime();
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p || !Martial.is(ctx.genome())) return 1;
        long now = p.level().getGameTime();
        LIVE.of(p).lastArtHit = now;
        AscendService.advance(p, "iron_arts", 1);
        AscendService.advance(p, "iron_streak", 1);
        double f = 1;
        if (has(p, "first_form")) f *= FIRST_FORM;
        if (has(p, "shatter_point") && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) f *= SHATTER_POINT;
        if (has(p, "numbing_blow")) target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, NUMB_TICKS, 0));
        if (has(p, "severed_meridian") && !AscendKit.boss(target) && now - SILENCED.getOrDefault(target.getId(), Long.MIN_VALUE / 2) >= SILENCE_EVERY) {
            SILENCED.put(target.getId(), now);
            if (SILENCED.size() > 512) SILENCED.values().removeIf(t -> now - t > SILENCE_EVERY);
            target.addEffect(new MobEffectInstance(ModEffects.SILENCED.get(), SILENCE_TICKS, 0));
            AscendKit.motes(target, STEEL, 6, 0.8f);
        }
        if (has(p, "thousand_palms")) SpatialCore.get(p).ifPresent(core -> {
            if (core.pool(ResourceKind.STAMINA).current() < SpatialCore.max(p, ResourceKind.STAMINA) * 0.5) return;
            boolean any = false;
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                var g = core.genome(i);
                if (g == null || !Martial.is(g) || core.cooldown(i) <= 0) continue;
                core.setCooldown(i, (int) Math.floor(core.cooldown(i) * (1 - THOUSAND_PALMS)));
                any = true;
            }
            if (any) core.markStateDirty();
        });
        return f;
    }

    static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (Martial.is(ctx.genome()) && has(p, "nerve_strike")) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, NERVE_TICKS, 1));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.reaches(p, Path.IRON_HANDS) || event.getAmount() <= 0) return;
        AscendService.reset(p, "iron_streak");
        float amount = event.getAmount();
        if (amount >= p.getMaxHealth() * UNBREAKING_AT && has(p, "unbreaking")) amount *= (float) UNBREAKING;
        if (has(p, "iron_skin")) {
            float a = amount;
            amount = SpatialCore.get(p).map(core -> {
                var pool = core.pool(ResourceKind.STAMINA);
                double soak = Math.min(a * IRON_SKIN, pool.current() / SKIN_COST);
                if (soak <= 0) return a;
                pool.set(pool.current() - soak * SKIN_COST, SpatialCore.max(p, ResourceKind.STAMINA));
                core.markResourcesDirty();
                p.level().playSound(null, p.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.25f, 1.6f);
                return (float) (a - soak);
            }).orElse(a);
        }
        event.setAmount(amount);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        AscendKit.Hit h = AscendKit.credit(dead, CREDIT);
        ServerPlayer k = AscendKit.who(dead, h);
        if (k != null && h.art() && AscendKit.elite(dead) && AscendKit.walks(k, Path.IRON_HANDS)) AscendService.advance(k, "iron_elite", 1);
        if (!AscendKit.head(dead)) return;
        long now = dead.level().getGameTime();
        for (ServerPlayer p : AscendKit.walkersNear(dead, Path.IRON_HANDS)) {
            Live l = LIVE.of(p);
            if (now - l.lastOtherCast > AscendKit.FIGHT_TICKS && now - l.lastArtHit <= AscendKit.FIGHT_TICKS) AscendService.advance(p, "iron_head", 1);
        }
    }
}
