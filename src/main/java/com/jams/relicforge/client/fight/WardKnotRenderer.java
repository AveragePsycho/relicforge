package com.jams.relicforge.client.fight;

import com.jams.relicforge.fight.WardKnot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;

/**
 * rf511: a ward knot (fight.WardKnot): two cubes of its boss's stuff knotted through each other, turning against each
 * other, lit from inside; blocky, the glow and the thread to its boss are the cue's (client.vfx.FightVfx.knot).
 */
public class WardKnotRenderer extends EntityRenderer<WardKnot> {
    public WardKnotRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.3f;
    }

    @Override
    public void render(WardKnot e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        float hurt = e.hurtTime > 0 ? 1.15f : 1f;
        BlockState look = e.look();
        pose.pushPose();
        pose.translate(0, e.getBbHeight() * 0.5, 0);
        cube(pose, buffers, look, t * 3, t * 2, 0.62f * hurt);
        cube(pose, buffers, look, -t * 2.5f + 45, 45 - t * 1.5f, 0.5f * hurt);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void cube(PoseStack pose, MultiBufferSource buffers, BlockState look, float spin, float tilt, float size) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(spin));
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.ZP.rotationDegrees(35));
        pose.scale(size, size, size);
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(look, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(WardKnot e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
