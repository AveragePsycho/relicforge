package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Held in the Fallen's hand: sneaking won't let you off its seat ({@link GrabSeat}); each fresh sneak is a press toward
 * breaking free instead ({@link TheHeart#mashed}). The server sees one dismount try per sneak press (the rider's sneak is
 * cleared after each try), so this counts presses, not ticks held.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HeartEvents {
    private HeartEvents() {}

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isDismounting() || !(event.getEntityBeingMounted() instanceof GrabSeat seat)) return;
        if (!(event.getEntityMounting() instanceof ServerPlayer p)) return;
        if (seat.releasing || !seat.isAlive() || seat.isRemoved() || !p.isAlive() || p.isRemoved()) return;
        if (!p.isShiftKeyDown() || p.isCreative() || p.isSpectator()) return;
        event.setCanceled(true);
        TheHeart h = seat.holder();
        if (h != null) h.mashed(p, 1);
    }
}
