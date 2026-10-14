package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ShaderPacks;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

/**
 * The shaders the indoor sky draws with (rf337). Without a shader pack they are vanilla's own. Under one, a shader
 * pack swaps vanilla's sky shaders for its own sky programs, which throw our colours away (Complementary paints its
 * procedural sky over every flat-coloured quad and fades textured ones to black at the horizon). Our own copies
 * ({@code relicforge:sky_color} and {@code sky_tex}) are left alone, so the dome's colours go straight into the pack's
 * colour buffer on pixels nothing else covers, which the pack keeps as sky and only tone-maps, blooms and clouds over.
 * Its colour buffer is in linear light, so ours are curved by {@code shaderSkyGamma} and scaled by
 * {@code shaderSkyBrightness} on the way in.
 */
public final class SkyShaders {
    private SkyShaders() {}

    private static ShaderInstance color, tex;

    /** For flat-coloured sky quads ({@code POSITION_COLOR}). */
    public static ShaderInstance color() {
        return pick(color, GameRenderer.getPositionColorShader());
    }

    /** For textured sky quads ({@code POSITION_TEX_COLOR}). */
    public static ShaderInstance tex() {
        return pick(tex, GameRenderer.getPositionTexColorShader());
    }

    private static ShaderInstance pick(ShaderInstance own, ShaderInstance vanilla) {
        if (own == null || !ShaderPacks.inUse() || !ClientConfig.skiesUnderShaders()) return vanilla;
        own.safeGetUniform("SkyGamma").set((float) ClientConfig.shaderSkyGamma());
        own.safeGetUniform("SkyGain").set((float) ClientConfig.shaderSkyBrightness());
        return own;
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), RelicForge.id("sky_color"), DefaultVertexFormat.POSITION_COLOR), s -> color = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), RelicForge.id("sky_tex"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> tex = s);
        }
    }
}
