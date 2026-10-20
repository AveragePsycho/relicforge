package com.jams.relicforge.client.archivist.inside.guardian;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.guardian.GuardianContent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Registers the three guardians' renderers. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GuardianRenderers {
    private GuardianRenderers() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(GuardianContent.PHAGOCYTE.get(), PhagocyteRenderer::new);
        event.registerEntityRenderer(GuardianContent.CURATOR.get(), CuratorRenderer::new);
        event.registerEntityRenderer(GuardianContent.SCRIVENER.get(), ScrivenerRenderer::new);
    }
}
