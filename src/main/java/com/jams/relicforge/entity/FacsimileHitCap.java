package com.jams.relicforge.entity;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.HitCap;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Applies {@link HitCap} to every blow a Facsimile (a Mutant, a Department Head) or its spit lands on a player (rf557). */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FacsimileHitCap {
    private FacsimileHitCap() {}

    /** Last, after armour and every other cut, so the cap is on what would really come off. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player p) || p.level().isClientSide()) return;
        if (!(event.getSource().getEntity() instanceof Facsimile) && !(event.getSource().getDirectEntity() instanceof Facsimile)) return;
        float capped = HitCap.capped(event.getAmount(), p.getHealth(), p.getMaxHealth());
        if (capped < event.getAmount()) event.setAmount(capped);
    }
}
