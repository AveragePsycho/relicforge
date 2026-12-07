package com.jams.relicforge.compat.create.client;

import com.jams.relicforge.compat.create.CreateKineticsAccess;
import com.jams.relicforge.compat.create.GovernorShaftBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a Governor Shaft's turning part: Create's own shaft model, turned the way Create turns every shaft (so it meshes
 * with the shafts beside it). The flange is the block's static model. A plain block entity renderer, so it draws with or
 * without Flywheel's instancing (which only takes over block entities it has a visual for).
 */
public class GovernorShaftRenderer implements BlockEntityRenderer<GovernorShaftBlockEntity> {
    public GovernorShaftRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GovernorShaftBlockEntity be, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction.Axis axis = be.getBlockState().getValue(DirectionalKineticBlock.FACING).getAxis();
        BlockState shaft = CreateKineticsAccess.shaft(axis);
        if (shaft == null) return;
        float angle = KineticBlockEntityRenderer.getAngleForBe(be, be.getBlockPos(), axis);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose((axis == Direction.Axis.X ? Axis.XP : axis == Direction.Axis.Y ? Axis.YP : Axis.ZP).rotation(angle));
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(shaft, pose, buffers, light, overlay);
        pose.popPose();
    }
}
