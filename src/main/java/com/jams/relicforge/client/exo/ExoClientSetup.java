package com.jams.relicforge.client.exo;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.exo.ExoModuleItem;
import com.jams.relicforge.exo.ExoRegistry;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** The Exosuit's client registrations: the suit on every player model, and each module item's own model. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ExoClientSetup {
    private ExoClientSetup() {}

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer r) r.addLayer(new ExoLayer(r));
        }
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(ExoRegistry.MODULE.get(), RelicForge.id("module"),
                (stack, level, holder, seed) -> ExoModuleItem.modelIndex(stack) / 16f));
    }
}
