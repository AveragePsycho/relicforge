package com.jams.relicforge.spatial;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastingService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/** Attaches, persists, carries over and ticks the Spatial Core. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpatialCoreEvents {
    private SpatialCoreEvents() {}

    private static final ResourceLocation ID = RelicForge.id("spatial_core");

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(SpatialCore.class);
        }
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Player) {
            SpatialCoreProvider provider = new SpatialCoreProvider();
            event.addCapability(ID, provider);
            event.addListener(provider::invalidate);
        }
    }

    /** Relics stay in the core through death, like the book's Delvers keeping their relics. */
    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        original.reviveCaps();
        SpatialCore old = SpatialCore.get(original).orElse(null);
        SpatialCore fresh = SpatialCore.get(event.getEntity()).orElse(null);
        if (old != null && fresh != null) fresh.copyFrom(old, event.isWasDeath());
        else RelicForge.LOGGER.error("Spatial Core of {} could not be carried over ({} -> {})",
                original.getName().getString(), old != null, fresh != null);
        original.invalidateCaps();
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        SpatialCore.get(event.getEntity()).ifPresent(SpatialCore::markAllDirty);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        SpatialCore.get(event.getEntity()).ifPresent(SpatialCore::markAllDirty);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SpatialCore.get(event.getEntity()).ifPresent(SpatialCore::markAllDirty);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER) return;
        if (event.player instanceof ServerPlayer player) {
            SpatialCore.get(player).ifPresent(core -> {
                com.jams.relicforge.artifact.ArtifactService.tick(player, core);
                com.jams.relicforge.stats.StatService.tick(player, core);
                com.jams.relicforge.role.BoonService.tick(player, core);
                com.jams.relicforge.role.ReactiveService.tick(player, core);
                CastingService.tick(player, core);
            });
        }
    }
}
