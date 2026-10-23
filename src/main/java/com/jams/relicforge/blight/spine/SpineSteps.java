package com.jams.relicforge.blight.spine;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The spine's steps that come from items and places rather than fights (the rest are taken where they happen: Holds,
 * Ledger, Couriers, Reprisal): a Hegemon Kernel picked up or made is KERNEL (theirs alone, it's an item in hand); going
 * through a Breach is BREACH, for them and the Crew-mates who came with them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpineSteps {
    private SpineSteps() {}

    @SubscribeEvent
    public static void onPickup(PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) kernel(p, event.getStack());
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) kernel(p, event.getCrafting());
    }

    private static void kernel(ServerPlayer p, ItemStack stack) {
        if (stack.is(ModItems.HEGEMON_KERNEL.get()) && !Spine.has(p, Step.KERNEL)) Spine.reach(List.of(p), Step.KERNEL);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !event.getTo().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return;
        Spine.reach(Spine.present(p, p.position()), Step.BREACH);
    }
}
