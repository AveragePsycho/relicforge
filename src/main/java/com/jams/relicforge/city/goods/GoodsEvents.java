package com.jams.relicforge.city.goods;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Thread D: painkillers' Dulled keeps Slowness, Weakness and Mining Fatigue from taking. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GoodsEvents {
    private GoodsEvents() {}

    @SubscribeEvent
    public static void onApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity().level().isClientSide() || !event.getEntity().hasEffect(ModEffects.DULLED.get())) return;
        MobEffect e = event.getEffectInstance().getEffect();
        if (e == MobEffects.MOVEMENT_SLOWDOWN || e == MobEffects.WEAKNESS || e == MobEffects.DIG_SLOWDOWN) event.setResult(Event.Result.DENY);
    }
}
