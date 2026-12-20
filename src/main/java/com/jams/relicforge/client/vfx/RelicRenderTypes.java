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
     * Faint Bloom crowd bodies (fading, the old tier of a dissolve): vanilla's entityTranslucent, the same shader and
     * states (so shader packs treat it alike), but not sorted on upload. Sorting builds a Vector3f for every quad each
     * time the batch is drawn (Jams's bench 2026-12-19: bursts to 150 KB a frame turning inside the crowd); the crowd's
     * faint bodies are drawn nearest last-in already and a dither-free fade doesn't need exact order.
     */
    public static RenderType crowdFaint(ResourceLocation texture) {
        return create("relicforge_crowd_faint", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1 << 16, true, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(texture, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(true));
    }

    /**
     * A Hold window's view (E2, client.blight.HoldWindowRenderer): flat-coloured shapes laid on the pane, blended in
     * the order they're given (never sorted: they are painter's order), depth tested so whatever stands in front of the
     * pane hides it, never writing depth.
     */
    public static final RenderType HOLD_WINDOW = create("relicforge_hold_window",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1 << 17, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /**
     * Glassy meshes such as ice crystals, liquids and their puddles (rf76, rf78). Vanilla's entity
     * translucent type, so they take the world's light and shade, sort and depth test like any entity
     * (and stay right under shader packs). The facets' glint and rim are worked out on the CPU
     * ({@link com.jams.relicforge.core.visual.CrystalShape#shade}); vertices need the entity format.
     */
    public static final RenderType GLASSY = RenderType.entityTranslucent(WHITE);

    /**
     * What the senses show through walls (client.SenseRenderer): flat-coloured faces added onto the picture with no
     * depth test, so a creature's shape or a vein's glint shows through the stone in front of it. The renderer turns
     * the depth test off itself (this state only skips turning it on) and draws it after the whole level, where
     * shader packs have already finished their picture.
     */
    public static final RenderType SENSE_GLOW = create("relicforge_sense_glow",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1 << 16, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .createCompositeState(false));

    /** The soft halo of a sensed heartbeat, the same way through walls as {@link #SENSE_GLOW}. */
    public static final RenderType SENSE_HALO = create("relicforge_sense_halo",
            DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(GLOW, false, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .createCompositeState(false));

    /**
     * A see-through wash of colour drawn over the sky (rf126, SecondSkyFx): blended, not added, so it can darken;
     * no depth test or write, so the world drawn after it covers it.
     */
    public static final RenderType SKY_WASH = create("relicforge_sky_wash",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .createCompositeState(false));

    /**
     * A blended wall of colour in the world (rf276, the Annex's Collapse fog): it can darken what's behind it, depth
     * tested so it stands in the world, no depth write so its layers show through each other.
     */
    public static final RenderType FOG_WALL = create("relicforge_fog_wall",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 8192, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static RenderType additive(ResourceLocation texture) {
        return ADDITIVE.apply(texture);
    }

    private RelicRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                             boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
