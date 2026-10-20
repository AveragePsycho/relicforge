package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.Bands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The Curator's gaze silencing pours (G6A): on ring two, a free-handed use (a pour, a splash) by someone its lamp is on
 * is stopped before Pouring hears of it ({@link Curator#silenced}). Its wells refuse them too (Stacks asks the same).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CuratorSilence {
    private CuratorSilence() {}

    /** Whether {@code p} would be pouring with this hand on ring two (a free hand, as Pouring reads one) and is silenced. */
    static boolean hushed(ServerPlayer p, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || p.isSpectator() || !Inside.in(p.level()) || Bands.ring(p.getZ()) != 2) return false;
        ItemStack held = p.getMainHandItem();
        if (!held.isEmpty() && held.getItem() instanceof BlockItem) return false;
        return Curator.silenced(p);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !hushed(p, event.getHand())) return;
        Curator.hush(p);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown() || !hushed(p, event.getHand())) return;
        Curator.hush(p);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
    }
}
