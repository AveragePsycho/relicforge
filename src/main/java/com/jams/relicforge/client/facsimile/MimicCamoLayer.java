package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.client.form.ClientTruesight;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * A mimic out of its disguise wears the block it's pressed against, like a chameleon: its skin faces drawn again in
 * that block's texture (FacsimileModel#renderCamo), as opaque as its camouflage is. Keeping still it all but
 * vanishes into the wall; moving, the pattern shimmers over it in a ripple down its body, so it's never invisible
 * while it comes for you. Truesight (rf100) sees straight through it.
 */
public class MimicCamoLayer extends RenderLayer<Facsimile, FacsimileModel> {

    public MimicCamoLayer(RenderLayerParent<Facsimile, FacsimileModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Facsimile entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible() || !(entity instanceof MimicFacsimile m) || m.shownDisguise()) return; // rf557
        float camo = m.camo(partialTick);
        if (camo <= 0.01f || ClientTruesight.sees(m)) return;
        BlockState state = m.camoBlock().orElse(null);
        if (state == null) return;
        Minecraft mc = Minecraft.getInstance();
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModel(state).getParticleIcon(ModelData.EMPTY);
        // Leaves take the colour of where it stands, as the leaves about it do. (Only leaves: a grass block's
        // sprite here is its dirt, which mustn't turn green.)
        int rgb = state.is(BlockTags.LEAVES) ? mc.getBlockColors().getColor(state, m.level(), m.blockPosition(), 0) : -1;
        if (rgb == -1) rgb = 0xFFFFFF;
        // Moving, it shimmers: a ripple of more and less camouflage running down its bones.
        float shimmer = Math.max(0, 1 - (camo - MimicFacsimile.CAMO_MOVING) / (MimicFacsimile.CAMO_STILL - MimicFacsimile.CAMO_MOVING));
        float c = camo;
        getParentModel().renderCamo(pose, buffers.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS)), light,
                LivingEntityRenderer.getOverlayCoords(entity, 0), sprite, rgb,
                i -> c * (1 - shimmer * 0.45 * (0.5 + 0.5 * Mth.sin(ageInTicks * 0.45f - i * 0.8f))));
    }
}
