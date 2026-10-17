package com.jams.relicforge.client.archivist.writing;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.writing.WritingRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The rewards' renderers: the Shard of the Sun's patch of sky and the Sealed Eye's turning iris. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WritingClient {
    private WritingClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WritingRegistry.SUN_SHARD_BE.get(), SunShardRenderer::new);
        event.registerBlockEntityRenderer(WritingRegistry.SEALED_EYE_BE.get(), SealedEyeRenderer::new);
    }
}
