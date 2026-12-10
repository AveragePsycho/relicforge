package com.jams.relicforge.client.workshop;

import com.jams.relicforge.block.forge.CastingTableBlockEntity;
import com.jams.relicforge.block.forge.HeldItemsBlockEntity;
import com.jams.relicforge.block.forge.ShelfBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * rf750 (forging rework): what a forge part holds, drawn on it: a shelf's metal stood along its board, the mold lying on
 * the Casting Table, the sacrifice floating over the Soul Font.
 */
public class HeldItemsRenderer<T extends HeldItemsBlockEntity> implements BlockEntityRenderer<T> {
    public HeldItemsRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(T be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = be.getBlockState().hasProperty(HorizontalDirectionalBlock.FACING)
                ? be.getBlockState().getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        var renderer = Minecraft.getInstance().getItemRenderer();
        for (int i = 0; i < be.slots(); i++) {
            ItemStack s = be.get(i);
            if (s.isEmpty()) continue;
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
            if (be instanceof CastingTableBlockEntity && i == CastingTableBlockEntity.CAST) {
                // rf779: the casting lies in the mold once its metal has set (ClientCastFx draws the pour over it till then),
                // until it's knocked out (workshop.CastRelease).
                if (ClientCastFx.covers(be.getBlockPos())) {
                    pose.popPose();
                    continue;
                }
                pose.translate(0, (13 + 2.6) / 16.0, 0);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(0.5f, 0.5f, 0.5f);
            } else if (be instanceof com.jams.relicforge.block.forge.PartsRackBlockEntity) {
                // Assemblies step 3: parts hang from the rack's six pegs (two rows of three), in front of its board.
                pose.mulPose(Axis.YP.rotationDegrees(180));
                double[] px = {3, 8, 13};
                double[] py = {13.5, 6.5};
                pose.translate((px[i % 3] - 8) / 16.0, (py[i / 3] - 2.2) / 16.0, (9 - 8) / 16.0);
                pose.scale(0.32f, 0.32f, 0.32f);
            } else if (be instanceof ShelfBlockEntity) {
                pose.translate((i - 1) * 0.3, 0.6 + (i % 2) * 0.0, 0.05);
                pose.scale(0.35f, 0.35f, 0.35f);
            } else if (be instanceof CastingTableBlockEntity && (s.getItem() instanceof com.jams.relicforge.item.MoldItem
                    || s.getItem() instanceof com.jams.relicforge.item.MatrixItem)) {
                // rf768: a mold or matrix is its own block-sized model (tools/gen_cast_molds.py), set flat in the table's
                // rim at 13 px, drawn as modelled so its cut lines up with the pour ClientCastFx draws into it.
                pose.translate(0, 13 / 16.0 + 0.5, 0);
                renderer.renderStatic(s, ItemDisplayContext.NONE, light, overlay, pose, buffers, be.getLevel(), (int) be.getBlockPos().asLong() + i);
                pose.popPose();
                continue;
            } else if (be instanceof CastingTableBlockEntity) {
                pose.translate(0, 0.84, 0);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(0.6f, 0.6f, 0.6f);
            } else {
                float t = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + partialTick;
                // rf758: a second sacrifice circles the first, opposite it.
                double turn = Math.toRadians(t * 2 + i * 180);
                double off = be instanceof com.jams.relicforge.block.forge.SoulFontBlockEntity && !be.get(1 - Math.min(1, i)).isEmpty() ? 0.22 : 0;
                pose.translate(off * Math.cos(turn), 1.15 + 0.05 * Math.sin(t / 10.0 + i * 3), off * Math.sin(turn));
                pose.mulPose(Axis.YP.rotationDegrees(t * 2));
                pose.scale(0.45f, 0.45f, 0.45f);
            }
            renderer.renderStatic(s, ItemDisplayContext.FIXED, light, overlay, pose, buffers, be.getLevel(), (int) be.getBlockPos().asLong() + i);
            pose.popPose();
        }
    }
}
