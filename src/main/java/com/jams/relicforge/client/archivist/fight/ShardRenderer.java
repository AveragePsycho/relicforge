package com.jams.relicforge.client.archivist.fight;

import com.jams.relicforge.archivist.fight.FallingShard;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A falling piece of the dome: a flat, burning-bright shard of screen (dark glass, its face still lit) or a tumbling
 * lump of the concrete band, turning as it falls.
 */
public class ShardRenderer extends EntityRenderer<FallingShard> {
    public ShardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public void render(FallingShard e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial, size = e.size();
        boolean screen = e.kind() == FallingShard.SCREEN;
        BlockState face = screen ? Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState() : ModBlocks.PREMISES_WALL.get().defaultBlockState();
        pose.pushPose();
        pose.translate(0, size * 0.5, 0);
        pose.mulPose(Axis.YP.rotationDegrees(e.getYRot() + t * 4));
        pose.mulPose(Axis.XP.rotationDegrees(t * (screen ? 7 : 3)));
        if (screen) pose.scale(size * 1.6f, size * 0.15f, size);
        else pose.scale(size, size * 0.8f, size * 0.9f);
        pose.translate(-0.5, -0.5, -0.5);
        net.minecraft.client.Minecraft.getInstance().getBlockRenderer().renderSingleBlock(face, pose, buffers,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (screen) {
            // the black back of the panel
            pose.translate(0, -0.6, 0);
            net.minecraft.client.Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Blocks.BLACK_CONCRETE.defaultBlockState(),
                    pose, buffers, light, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FallingShard e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
