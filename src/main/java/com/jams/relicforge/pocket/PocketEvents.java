package com.jams.relicforge.pocket;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PocketToastPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Attaches the Pocket, carries it through death, and stows pickups into it. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PocketEvents {
    private PocketEvents() {}

    private static final ResourceLocation ID = RelicForge.id("pocket");

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(Pocket.class);
        }
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Player) {
            PocketProvider provider = new PocketProvider();
            event.addCapability(ID, provider);
            event.addListener(provider::invalidate);
        }
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        original.reviveCaps();
        Pocket old = Pocket.get(original).orElse(null);
        Pocket fresh = Pocket.get(event.getEntity()).orElse(null);
        if (old != null && fresh != null) fresh.copyFrom(old);
        else RelicForge.LOGGER.error("Sub-space Pocket of {} could not be carried over ({} -> {})",
                original.getName().getString(), old != null, fresh != null);
        original.invalidateCaps();
    }

    /**
     * Auto-stow: a pickup whose drawer stows goes straight into the Pocket (P6 B). Lowest priority, so the Annex has
     * already marked its haul, which the Pocket then refuses.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPickup(EntityItemPickupEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        ItemEntity entity = event.getItem();
        ItemStack stack = entity.getItem();
        if (entity.hasPickUpDelay() || !Pocketable.accepts(stack)) return;
        Pocket pocket = Pocket.get(p).orElse(null);
        if (pocket == null || !pocket.stows(Drawer.of(stack))) return;
        ItemStack shown = stack.copyWithCount(1);
        int in = pocket.stow(stack);
        if (in <= 0) return;
        p.take(entity, in);
        if (pocket.piles().total() >= 1000) com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/pocket_full");
        if (stack.isEmpty()) {
            entity.discard();
            event.setCanceled(true);
        } else {
            entity.setItem(stack);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new PocketToastPacket(shown, in));
    }
}
