package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.setpieces.SetPieceContent;
import com.jams.relicforge.client.ModKeys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Act 3's client registrations: the Ascend key and the renderers for the Archivist's near parts and the falling ground. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SetPieceClientSetup {
    private SetPieceClientSetup() {}

    /** Ascend (and come down again) while you hold a share of the Font, in the Archivist finale's Act 3. */
    public static final KeyMapping ASCEND = new KeyMapping("key.relicforge.ascend",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, ModKeys.CATEGORY);

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(ASCEND);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SetPieceContent.PART.get(), PartRenderer::new);
        event.registerEntityRenderer(SetPieceContent.CORE.get(), FallingCoreRenderer::new);
        event.registerEntityRenderer(SetPieceContent.MOTE.get(), MoteRenderer::new);
        event.registerEntityRenderer(SetPieceContent.SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }
}
