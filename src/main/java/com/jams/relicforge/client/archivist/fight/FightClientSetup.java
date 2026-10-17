package com.jams.relicforge.client.archivist.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.fight.FightRegistry;
import com.jams.relicforge.archivist.godbox.GodboxItem;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Act 1's and the Godbox's client registrations: the falling shard's renderer, the used Godbox's look. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FightClientSetup {
    private FightClientSetup() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FightRegistry.SHARD.get(), ShardRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(FightRegistry.GODBOX.get(), RelicForge.id("used"),
                (stack, level, holder, seed) -> GodboxItem.used(stack) ? 1 : 0));
    }
}
