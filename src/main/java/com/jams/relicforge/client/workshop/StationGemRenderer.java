package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.StationTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;

/**
 * The gems hovering over an upgraded workshop station (diamonds at Tempered, netherite at Resonant):
 * each bobs and slowly turns, full-bright. The gem models and their spots come from
 * tools/gen_station_tiers.py; the shadows under them are part of the block model.
 */
public class StationGemRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    public static final ResourceLocation TEMPERED = new ResourceLocation(RelicForge.MODID, "block/workshop_gem_tempered");
    public static final ResourceLocation RESONANT = new ResourceLocation(RelicForge.MODID, "block/workshop_gem_resonant");

    public StationGemRenderer(BlockEntityRendererProvider.Context context) {}

    /** The gem models aren't used by any blockstate, so they have to be asked for. */
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(TEMPERED);
        event.register(RESONANT);
    }

    @Override
    public void render(T be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!state.hasProperty(StationTier.PROPERTY) || be.getLevel() == null) return;
        StationTier tier = state.getValue(StationTier.PROPERTY);
        if (tier == StationTier.CRUDE) return;
        float[][] spots = StationGemSpots.of(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
        if (spots.length == 0) return;
        var model = Minecraft.getInstance().getModelManager().getModel(tier == StationTier.TEMPERED ? TEMPERED : RESONANT);
        var renderer = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        var buffer = buffers.getBuffer(RenderType.cutout());
        // Spots are for the block facing north; turn them the way the blockstate turns the block.
        float facing = state.hasProperty(HorizontalDirectionalBlock.FACING)
                ? state.getValue(HorizontalDirectionalBlock.FACING).toYRot() + 180 : 0;
        float t = (be.getLevel().getGameTime() % 24000L) + partialTick;
        long seed = be.getBlockPos().asLong();
        for (int i = 0; i < spots.length; i++) {
            float phase = i * 2.1f + (seed % 7);
            float bob = (float) Math.sin(t * 0.08 + phase) * 0.04f;
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-facing));
            pose.translate(-0.5, 0, -0.5);
            pose.translate(spots[i][0] / 16f, spots[i][1] / 16f + bob, spots[i][2] / 16f);
            pose.mulPose(Axis.YP.rotationDegrees((t * 1.5f + i * 120) % 360));
            pose.translate(-0.5, -0.5, -0.5);
            renderer.renderModel(pose.last(), buffer, state, model, 1f, 1f, 1f, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout());
            pose.popPose();
        }
    }

    @Override
    public int getViewDistance() {
        return 48;
    }
}
