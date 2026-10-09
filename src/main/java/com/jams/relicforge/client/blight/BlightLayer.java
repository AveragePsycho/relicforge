package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.blight.Strain;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * The Blight's look on any creature with a model (step 1: the lattice). The creature's own model is drawn again over
 * itself with its rotted skin (cells, chitin, drained colour), then once more emissive with the seam mask in its
 * Hive's colour, swelling on the Hive's shared beat so a whole Hive pulses in unison. Same geometry, the way a
 * spider's eyes are drawn, so it fits any model the renderer poses.
 */
public class BlightLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    /** Ticks per beat of a Hive's heart. */
    static final int BEAT = 40;

    public BlightLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount,
                       float partial, float ageInTicks, float netHeadYaw, float headPitch) {
        ClientBlight.Look look = ClientBlight.get(e.getId());
        if (look == null || e.isInvisible() || com.jams.relicforge.entity.MimicFacsimile.hiding(e)) return;
        ResourceLocation skin = getTextureLocation(e);
        if (skin == null) return;
        BlightTextures.Pair tex = BlightTextures.get(skin, look.stage());
        if (tex == null) return;
        M model = getParentModel();
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(tex.rot())), light, overlay, 1, 1, 1, 1);

        double glow;
        if (look.stage() == Strain.INFECTED) {
            // Still turning: the light gutters on and off, out of step with any Hive.
            double t = ageInTicks * 0.9 + (look.seed() & 63);
            glow = 0.25 + 0.5 * Math.max(0, Math.sin(t) * Math.sin(t * 0.37));
        } else {
            glow = 0.5 + 0.5 * Rot.beat(e.level().getGameTime(), partial, look.hive(), BEAT);
        }
        float r = (float) (((look.colour() >> 16) & 255) / 255.0 * glow);
        float g = (float) (((look.colour() >> 8) & 255) / 255.0 * glow);
        float b = (float) ((look.colour() & 255) / 255.0 * glow);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(tex.seams())), 0xF000F0, OverlayTexture.NO_OVERLAY, r, g, b, 1);
    }
}
