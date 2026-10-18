package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.archivist.setpieces.FontMote;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;

/** A mote of the Font: a small white light turning in the air. */
public class MoteRenderer extends EntityRenderer<FontMote> {
    public MoteRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public void render(FontMote e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        float s = 0.45f + 0.06f * Mth.sin(t * 0.3f);
        PartRenderer.block(pose, buffers, Blocks.SEA_LANTERN.defaultBlockState(), 0, 0.4f, 0, s, s, s, t * 6, LightTexture.FULL_BRIGHT);
        PartRenderer.block(pose, buffers, Blocks.WHITE_STAINED_GLASS.defaultBlockState(), 0, 0.4f, 0, s * 1.6f, s * 1.6f, s * 1.6f, -t * 4, LightTexture.FULL_BRIGHT);
        super.render(e, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FontMote e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
