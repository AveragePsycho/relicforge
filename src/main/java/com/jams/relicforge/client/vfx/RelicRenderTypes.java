package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * Additive, full-bright, textured quads for the solid VFX (beams, rings, domes, trails). No depth
 * write, so overlapping glows add up instead of cutting each other off; still depth tested, so
 * walls hide them. Extends RenderType only to reach its protected state shards.
 */
public final class RelicRenderTypes extends RenderType {
    public static final ResourceLocation GLOW = RelicForge.id("textures/vfx/glow.png");
    public static final ResourceLocation RING = RelicForge.id("textures/vfx/ring.png");
    public static final ResourceLocation BEAM = RelicForge.id("textures/vfx/beam.png");
    public static final ResourceLocation NOISE = RelicForge.id("textures/vfx/noise.png");

    private static final Function<ResourceLocation, RenderType> ADDITIVE = Util.memoize(texture ->
            create("relicforge_additive_" + texture.getPath().replace('/', '_'),
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 2048, false, false,
                    CompositeState.builder()
                            .setShaderState(POSITION_COLOR_TEX_LIGHTMAP_SHADER)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setTransparencyState(LIGHTNING_TRANSPARENCY)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .createCompositeState(false)));

    public static final ResourceLocation WHITE = RelicForge.id("textures/vfx/white.png");

    /**
     * Translucent, lit by the world's light (lightmap), sorted back to front and depth written: solid-looking
     * glassy meshes such as ice crystals (rf76). The facets' own shading is worked out on the CPU
     * ({@link com.jams.relicforge.core.visual.CrystalShape#shade}), so no custom shader is needed.
     */
    public static final RenderType GLASSY = create("relicforge_glassy",
            DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 8192, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_LIGHTMAP_SHADER)
                    .setTextureState(new TextureStateShard(WHITE, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .createCompositeState(false));

    /**
     * Thin lines drawn over everything (no depth test): the outlines ore sense and life sense show
     * through walls.
     */
    public static final RenderType SEE_THROUGH_LINES = create("relicforge_see_through_lines",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER)
                    .setLineState(new LineStateShard(java.util.OptionalDouble.of(2.0)))
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .createCompositeState(false));

    public static RenderType additive(ResourceLocation texture) {
        return ADDITIVE.apply(texture);
    }

    private RelicRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                             boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
