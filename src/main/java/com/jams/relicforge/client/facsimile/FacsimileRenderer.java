package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.entity.Facsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Renders every Facsimile from its own assembled body (see FacsimileModel). */
public class FacsimileRenderer extends MobRenderer<Facsimile, FacsimileModel> {
    public static final ResourceLocation TEXTURE = RelicForge.id("textures/entity/facsimile.png");

    public FacsimileRenderer(EntityRendererProvider.Context context) {
        super(context, new FacsimileModel(), 0.5f);
        addLayer(new FacsimileFaceLayer(this));
    }

    @Override
    public void render(Facsimile entity, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        BodyStats s = entity.stats();
        shadowRadius = s == null ? 0.5f : (float) Math.max(0.3, s.width() * 0.45);
        super.render(entity, yaw, partialTicks, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Facsimile entity) {
        return TEXTURE;
    }
}
