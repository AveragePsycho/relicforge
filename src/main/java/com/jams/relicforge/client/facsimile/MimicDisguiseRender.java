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
            blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
    }
}
