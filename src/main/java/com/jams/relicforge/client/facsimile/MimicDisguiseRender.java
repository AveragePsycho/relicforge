package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.entity.MimicFacsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * Draws a Mimic Facsimile's disguise with the real block models, each lit as a block in its place
 * would be. A breathing one swells and settles half a pixel while you aren't looking straight at
 * it. Unfolding, the blocks crack apart, tumbling out and shrinking away as the body grows out of
 * them (FacsimileRenderer).
 */
final class MimicDisguiseRender {
    private MimicDisguiseRender() {}

    /** The share of the unfolding over which the blocks break away. */
    static final float CRACK = 0.6f;

    static void draw(MimicFacsimile m, float reveal, float partial, PoseStack pose, MultiBufferSource buffers) {
        Disguise d = m.disguise();
        if (d == null || reveal >= CRACK) return;
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        BlockPos base = BlockPos.containing(m.getX(), m.getY() + 0.01, m.getZ());
        Minecraft mc = Minecraft.getInstance();
        boolean breathe = d.flaw() == Disguise.Flaw.BREATHES && reveal <= 0 && mc.player != null && !m.watchedBy(mc.player);
        float age = m.tickCount + partial;
        float swell = breathe ? 1 + 0.03f * (0.5f + 0.5f * Mth.sin(age * 0.07f)) : 1;
        float t = reveal / CRACK;
        for (Disguise.Shown b : d.blocks()) {
            if (b.state().equals(Disguise.POCKET)) {
                if (t <= 0) pocket(m, base.offset(b.x(), b.y(), b.z()), b, age, pose, buffers);
                continue;
            }
            BlockState state = MimicFacsimile.state(b.state()).orElse(null);
            if (state == null) continue;
            int light = LevelRenderer.getLightColor(m.level(), base.offset(b.x(), b.y(), b.z()));
            pose.pushPose();
            // The entity stands at the middle of its block's floor: out to the block's corner, then to this block.
            pose.translate(b.x() - 0.5, b.y(), b.z() - 0.5);
            pose.translate(0.5, 0.5, 0.5);
            if (swell != 1) pose.scale(swell, swell, swell);
            if (t > 0) {
                long h = Seeds.mix(Seeds.combine(m.getId(), (b.x() * 31L + b.y()) * 31L + b.z()));
                float ax = ((h & 255) / 255f - 0.5f), az = (((h >>> 8) & 255) / 255f - 0.5f);
                float ease = t * t;
                pose.translate(ax * ease * 1.2f, ease * 0.25f, az * ease * 1.2f);
                pose.mulPose(Axis.XP.rotationDegrees(ax * 80 * ease));
                pose.mulPose(Axis.ZP.rotationDegrees(az * 80 * ease));
                float s = 1 - ease;
                pose.scale(s, s, s);
            }
            pose.translate(-0.5, -0.5, -0.5);
            BlockPos at = base.offset(b.x(), b.y(), b.z());
            int rgb = state.is(net.minecraft.tags.BlockTags.LEAVES) ? mc.getBlockColors().getColor(state, m.level(), at, 0) : -1;
            if (rgb != -1) tinted(blocks, state, rgb, pose, buffers, light);
            else blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
    }

    /**
     * rf557 (audit P11 H): leaves drawn the colour of where the mimic stands, as the leaves round it are (renderSingleBlock
     * has no level to ask, so every disguised young tree was the default green, a flaw nobody meant).
     */
    private static void tinted(BlockRenderDispatcher blocks, BlockState state, int rgb, PoseStack pose, MultiBufferSource buffers, int light) {
        net.minecraft.client.resources.model.BakedModel model = blocks.getBlockModel(state);
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, bl = (rgb & 255) / 255f;
        for (net.minecraft.client.renderer.RenderType rt : model.getRenderTypes(state, net.minecraft.util.RandomSource.create(42), ModelData.EMPTY)) {
            blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(net.minecraftforge.client.RenderTypeHelper.getEntityRenderType(rt, false)),
                    state, model, r, g, bl, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, rt);
        }
    }

    /**
     * An air pocket's "air" (Abyss step 3): the water's surface across the bottom of the cell, seen from below and above,
     * wavering as a real one does, so it looks like a pocket of air under the hull. It is water all the same.
     */
    private static void pocket(MimicFacsimile m, BlockPos at, Disguise.Shown b, float age, PoseStack pose, MultiBufferSource buffers) {
        net.minecraft.client.renderer.texture.TextureAtlasSprite sp = Minecraft.getInstance().getModelManager()
                .getAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                .getSprite(new net.minecraft.resources.ResourceLocation("minecraft", "block/water_still"));
        int colour = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(m.level(), at);
        float r = ((colour >> 16) & 255) / 255f, g = ((colour >> 8) & 255) / 255f, bl = (colour & 255) / 255f;
        int light = LevelRenderer.getLightColor(m.level(), at);
        com.mojang.blaze3d.vertex.VertexConsumer vc = buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(
                net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS));
        pose.pushPose();
        float y = b.y() + 0.02f + 0.03f * Mth.sin(age * 0.15f);
        pose.translate(b.x() - 0.5, y, b.z() - 0.5);
        org.joml.Matrix4f mat = pose.last().pose();
        org.joml.Matrix3f n = pose.last().normal();
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
        // Underneath (what you see swimming up to it), then the top side.
        float[][] down = {{0, 0}, {1, 0}, {1, 1}, {0, 1}}, up = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int side = 0; side < 2; side++) {
            float[][] q = side == 0 ? down : up;
            float ny = side == 0 ? -1 : 1;
            for (float[] c : q) {
                vc.vertex(mat, c[0], 0, c[1]).color(r, g, bl, 0.75f).uv(c[0] == 0 ? u0 : u1, c[1] == 0 ? v0 : v1)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, ny, 0).endVertex();
            }
        }
        pose.popPose();
    }
}
