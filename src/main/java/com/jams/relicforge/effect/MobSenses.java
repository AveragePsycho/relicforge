package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.MobSenseRules;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * P7b: Blindness, Darkness and Mining Fatigue on creatures that aren't players (core.compose.MobSenseRules). A blinded or
 * darkened mob tracks only what is close, loses the rest and can't follow as far; one with Mining Fatigue hits more
 * weakly. Players and bosses are left as vanilla has them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MobSenses {
    private MobSenses() {}

    private static final UUID FOLLOW = UUID.fromString("6f3f1d8e-5a1b-4c0e-9b8e-2b7a4b0f7a17");

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || mob.tickCount % MobSenseRules.CHECK_TICKS != 0) return;
        boolean blind = mob.hasEffect(MobEffects.BLINDNESS), dark = mob.hasEffect(MobEffects.DARKNESS);
        AttributeInstance follow = mob.getAttribute(Attributes.FOLLOW_RANGE);
        boolean had = follow != null && follow.getModifier(FOLLOW) != null;
        if (!blind && !dark) {
            if (had) follow.removeModifier(FOLLOW);
            return;
        }
        if (EffectPrimitives.boss(mob)) return;
        if (follow != null) {
            double keep = MobSenseRules.follow(blind, dark);
            AttributeModifier m = follow.getModifier(FOLLOW);
            if (m == null || Math.abs(m.getAmount() - (keep - 1)) > 1e-6) {
                if (m != null) follow.removeModifier(FOLLOW);
                follow.addTransientModifier(new AttributeModifier(FOLLOW, "relicforge:unseeing", keep - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        LivingEntity target = Allegiance.target(mob);
        double reach = MobSenseRules.reach(blind, dark);
        if (target != null && mob.distanceToSqr(target) > reach * reach) Allegiance.forget(mob);
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof Mob mob) || event.getSource().getDirectEntity() != mob) return;
        var fatigue = mob.getEffect(MobEffects.DIG_SLOWDOWN);
        if (fatigue == null || EffectPrimitives.boss(mob)) return;
        event.setAmount((float) (event.getAmount() * MobSenseRules.fatigueBlow(fatigue.getAmplifier())));
    }
}
