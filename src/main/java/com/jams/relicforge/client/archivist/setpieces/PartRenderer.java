package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.archivist.setpieces.ArchivistPart;
import com.jams.relicforge.blight.HiveWorks;
import com.jams.relicforge.core.blight.works.Part;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Archivist's near parts, built from the Blight's own blocks so they read as the same stuff as its Works: black
 * plating with lit comb seams, beating on the Blight's time. A wrist is a fist of plating with comb knuckles; a seam
 * a pulsing knot of lit comb (dull while it can't be hurt); a pinned limb a column of plating hanging out of the sky;
 * a climber a lattice pod; a sealed eye a gold-rimmed socket plated over a burning core; the Heart a comb mass round a
 * light that beats.
 */
public class PartRenderer extends EntityRenderer<ArchivistPart> {
    public PartRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public void render(ArchivistPart e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        float beat = (float) Math.pow(Math.max(0, Mth.cos((t % 40) / 40f * Mth.TWO_PI)), 8); // a thump each beat
        BlockState plate = HiveWorks.block(Part.PLATE, 0), comb = HiveWorks.block(Part.COMB, 0), chitin = HiveWorks.block(Part.CHITIN, 0);
        int hurt = e.hurtTime > 0 ? 1 : 0;
        switch (e.kind()) {
            case ArchivistPart.WRIST -> {
                block(pose, buffers, plate, 0, 3.5f, 0, 9, 7, 9, t * 0.2f, light);
                for (int i = 0; i < 4; i++) {
                    float a = i * 90 + 45;
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotationDegrees(a));
                    block(pose, buffers, comb, 0, 1.5f, 4.6f, 2.4f, 3 + beat, 2.4f, 0, LightTexture.FULL_BRIGHT);
                    pose.popPose();
                }
                // the arm going up from it toward the tear is real blocks; a stub joins the two
                block(pose, buffers, chitin, 0, 9, 0, 5, 5, 5, 0, light);
                if (e.held()) block(pose, buffers, Blocks.WHITE_STAINED_GLASS.defaultBlockState(), 0, 3.5f, 0, 10, 2, 10, -t, LightTexture.FULL_BRIGHT);
            }
            case ArchivistPart.SEAM -> {
                float s = 2.2f + (e.vulnerable() ? 0.4f * beat : 0) + hurt * 0.2f;
                block(pose, buffers, e.vulnerable() ? comb : chitin, 0, 1.2f, 0, s, s, s, t * 2, e.vulnerable() ? LightTexture.FULL_BRIGHT : light);
                if (e.vulnerable()) block(pose, buffers, Blocks.OCHRE_FROGLIGHT.defaultBlockState(), 0, 1.2f, 0, s * 0.5f, s * 0.5f, s * 0.5f, -t * 3, LightTexture.FULL_BRIGHT);
            }
            case ArchivistPart.LIMB -> {
                float sway = Mth.sin(t * 0.03f + e.index()) * 3;
                for (int i = 0; i < 12; i++) {
                    float w = 9 - i * 0.3f;
                    pose.pushPose();
                    pose.translate(sway * i / 12f, 0, 0);
                    block(pose, buffers, i % 3 == 1 ? comb : plate, 0, 7 + i * 12, 0, w, 12, w, i * 13, i % 3 == 1 ? LightTexture.FULL_BRIGHT : light);
                    pose.popPose();
                }
                // its claw, closed on nothing
                for (int i = 0; i < 3; i++) {
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotationDegrees(i * 120));
                    pose.mulPose(Axis.XP.rotationDegrees(25 + 6 * beat));
                    block(pose, buffers, chitin, 0, -2, 3, 2, 9, 2, 0, light);
                    pose.popPose();
                }
            }
            case ArchivistPart.CLIMBER -> {
                block(pose, buffers, comb, 0, 1.3f, 0, 2.6f, 2.6f + beat * 0.3f, 2.6f, t * 3, LightTexture.FULL_BRIGHT);
                block(pose, buffers, plate, 0, 1.3f, 0, 3.2f, 1, 3.2f, 0, light);
            }
            case ArchivistPart.EYE -> {
                block(pose, buffers, Blocks.GOLD_BLOCK.defaultBlockState(), 0, 0.4f, 0, 5.5f, 0.8f, 5.5f, 0, light);
                block(pose, buffers, Blocks.SHROOMLIGHT.defaultBlockState(), 0, 1.8f, 0, 3, 2, 3, 0, LightTexture.FULL_BRIGHT);
                float crack = 1 - e.getHealth() / e.getMaxHealth();
                block(pose, buffers, plate, 0, 2.6f + crack * 0.8f, 0, 4.2f - crack * 1.5f, 1.2f, 4.2f - crack * 1.5f, t * 0.5f, light);
            }
            case ArchivistPart.SOCKET -> {
                // one of the eyes on its face, hanging under it in reach while it leans: a burning core looking down
                // out of a gold-rimmed socket, plated over until struck open
                float open = e.vulnerable() ? 1 : 0.3f;
                block(pose, buffers, Blocks.GOLD_BLOCK.defaultBlockState(), 0, 8.2f, 0, 12.5f, 1.6f, 12.5f, 0, light);
                block(pose, buffers, plate, 0, 6.6f, 0, 11, 2.4f, 11, t * 0.3f, light);
                block(pose, buffers, Blocks.SHROOMLIGHT.defaultBlockState(), 0, 4f, 0, 7 * open + 2, 4.5f, 7 * open + 2, 0, LightTexture.FULL_BRIGHT);
                block(pose, buffers, Blocks.OCHRE_FROGLIGHT.defaultBlockState(), 0, 1.6f + beat * 0.4f, 0, 3.5f * open + 1, 2, 3.5f * open + 1, -t, LightTexture.FULL_BRIGHT);
            }
            case ArchivistPart.HEART -> {
                float s = 1 + 0.06f * beat;
                block(pose, buffers, Blocks.OCHRE_FROGLIGHT.defaultBlockState(), 0, 8, 0, 9 * s, 9 * s, 9 * s, t * 0.7f, LightTexture.FULL_BRIGHT);
                for (int i = 0; i < 8; i++) {
                    pose.pushPose();
                    pose.translate(0, 8, 0);
                    pose.mulPose(Axis.YP.rotationDegrees(i * 45 + t * 0.4f));
                    pose.mulPose(Axis.ZP.rotationDegrees((i % 2 == 0 ? 35 : -35)));
                    block(pose, buffers, i % 2 == 0 ? comb : plate, 0, 0, 6.5f * s, 6, 10, 3, 0, i % 2 == 0 ? LightTexture.FULL_BRIGHT : light);
                    pose.popPose();
                }
            }
            default -> block(pose, buffers, chitin, 0, 1, 0, 2, 2, 2, 0, light);
        }
        super.render(e, yaw, partial, pose, buffers, light);
    }

    /** A block stretched to {@code sx, sy, sz}, centred at (x, y, z), turned {@code spin} degrees about its upright. */
    static void block(PoseStack pose, MultiBufferSource buffers, BlockState s, float x, float y, float z, float sx, float sy, float sz, float spin, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (spin != 0) pose.mulPose(Axis.YP.rotationDegrees(spin));
        pose.scale(sx, sy, sz);
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public boolean shouldRender(ArchivistPart e, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(e.getBoundingBoxForCulling());
    }

    @Override
    public ResourceLocation getTextureLocation(ArchivistPart e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
