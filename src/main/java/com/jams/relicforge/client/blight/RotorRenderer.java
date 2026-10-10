package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightRotorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/** Draws a rotor's ring (model block/blight_rotor_ring) turning round its axle, its lit line in the Hive's colour. */
public class RotorRenderer implements BlockEntityRenderer<BlightRotorBlockEntity> {
    public static final ResourceLocation RING = new ResourceLocation(RelicForge.MODID, "block/blight_rotor_ring");
    /** Degrees a tick: a slow, heavy turn (a full turn in about 7 seconds). */
    private static final float SPEED = 2.5f;

    public RotorRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlightRotorBlockEntity rotor, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (rotor.getLevel() == null) return;
        BlockState state = rotor.getBlockState();
        var axis = state.hasProperty(RotatedPillarBlock.AXIS) ? state.getValue(RotatedPillarBlock.AXIS) : net.minecraft.core.Direction.Axis.Y;
        // The Works' clock: held through a hush when its Hive notices someone, faster after (rf217).
        double time = ClientHush.clock(rotor.getBlockPos(), rotor.getLevel().getGameTime() + partial);
        float angle = (float) ((time % 14400) * SPEED) * BlightRotorBlockEntity.sense(rotor.getBlockPos(), axis);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        switch (axis) {
            case X -> pose.mulPose(Axis.ZP.rotationDegrees(90));
            case Z -> pose.mulPose(Axis.XP.rotationDegrees(90));
            default -> {}
        }
        pose.mulPose(Axis.YP.rotationDegrees(angle));
        pose.translate(-0.5, -0.5, -0.5);
        int c = BlightBlocks.colour(state);
        var model = Minecraft.getInstance().getModelManager().getModel(RING);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), state,
                model, ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, light, overlay, ModelData.EMPTY, RenderType.cutout());
        pose.popPose();
    }
}
