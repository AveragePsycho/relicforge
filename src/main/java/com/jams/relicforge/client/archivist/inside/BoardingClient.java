package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.BoardingSeat;
import com.jams.relicforge.archivist.inside.InsideContent;
import com.jams.relicforge.client.archivist.fight.LiftedGround;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Boarding, seen from the ground that is taken (I1A): the unseen seat a boarder rides is drawn as nothing, and on the
 * client it goes where the lifted core's mesh is drawn ({@link LiftedGround#carry}), carried by the arm and turning and
 * tipping with it, so the rider is carried exactly with the ground they stood on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BoardingClient {
    private BoardingClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        BoardingSeat.follow = LiftedGround::carry;
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(InsideContent.SEAT.get(), NoopRenderer::new);
    }
}
