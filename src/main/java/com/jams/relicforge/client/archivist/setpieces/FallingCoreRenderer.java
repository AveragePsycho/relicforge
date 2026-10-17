package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.archivist.setpieces.FallingCore;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A lump of taken ground falling back (the Falling Sky): three blocks a side, stone at the bottom, earth over it, grass
 * on top with a sapling's worth of leaves, turning slowly as it comes down; its shape picked by its seed.
 */
public class FallingCoreRenderer extends EntityRenderer<FallingCore> {
    public FallingCoreRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 1.5f;
    }

    @Override
    public void render(FallingCore e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        int seed = e.seed();
        pose.pushPose();
        pose.translate(0, 1.5, 0);
        if (e.holder() < 0) {
            pose.mulPose(Axis.YP.rotationDegrees(t * 1.5f + (seed & 255)));
            pose.mulPose(Axis.XP.rotationDegrees(t * 0.7f));
        }
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    int h = (seed ^ (x * 73 + y * 151 + z * 37)) * 0x2C1B3C6D;
                    // corners knocked off, unevenly
                    if (Math.abs(x) + Math.abs(y) + Math.abs(z) == 3 && (h & 3) != 0) continue;
                    BlockState s = y < 0 ? ((h & 7) == 0 ? Blocks.COAL_ORE.defaultBlockState() : Blocks.STONE.defaultBlockState())
                            : y == 0 ? Blocks.DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
                    PartRenderer.block(pose, buffers, s, x, y, z, 1, 1, 1, 0, light);
                }
            }
        }
        if ((seed & 1) == 0) PartRenderer.block(pose, buffers, Blocks.OAK_LEAVES.defaultBlockState(), 0, 2, 0, 1.2f, 1.2f, 1.2f, 0, light);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FallingCore e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
