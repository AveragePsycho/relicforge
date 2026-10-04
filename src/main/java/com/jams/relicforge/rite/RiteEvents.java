package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Rite moments that come from outside a cast (rf63): a fatal blow that a rite may take instead
 * (before anything else hears of the death, as a totem would), and forgetting a creature's rests
 * once it has really died.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RiteEvents {
    private RiteEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void dying(LivingDeathEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide() || event.isCanceled()) return;
        if (RiteRuntime.onFatal(who)) {
            event.setCanceled(true);
            if (who.getHealth() <= 0) who.setHealth(1);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide() || who instanceof Player) return;
        RiteRuntime.forget(who.getUUID());
        DominionService.release(who);
    }
}
