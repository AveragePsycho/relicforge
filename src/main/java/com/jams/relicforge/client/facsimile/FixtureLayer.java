package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * A body's fixtures (a level's furniture grown into it: ceiling tiles down its back, a monitor for a head) drawn in
 * the real block textures, from the block atlas (FacsimileModel#renderFixtures). The body's own pass leaves those
 * faces out. Lit faces (a fluorescent lens, a screen) are drawn full-bright in the same pass. Nothing is drawn while
 * a mimic is still all disguise, or while the body is invisible.
 */
public class FixtureLayer extends RenderLayer<Facsimile, FacsimileModel> {

    public FixtureLayer(RenderLayerParent<Facsimile, FacsimileModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Facsimile entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible() || !getParentModel().hasFixtures()) return;
        if (entity instanceof MimicFacsimile m && m.shownDisguise()) return;
        getParentModel().renderFixtures(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS)), light,
                LivingEntityRenderer.getOverlayCoords(entity, 0));
    }
}
