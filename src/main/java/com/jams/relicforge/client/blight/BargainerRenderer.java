package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.Bargainer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.CrossedArmsItemLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/** The Bargainer (rf232): a villager under a long dark coat and hood, a lit hive-glass charm at his chest. */
public class BargainerRenderer extends MobRenderer<Bargainer, VillagerModel<Bargainer>> {
    private static final ResourceLocation BASE = new ResourceLocation("textures/entity/villager/villager.png");
    private static final ResourceLocation COAT = RelicForge.id("textures/entity/bargainer.png");

    public BargainerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new VillagerModel<>(ctx.bakeLayer(ModelLayers.WANDERING_TRADER)), 0.5f);
        addLayer(new RenderLayer<>(this) {
            @Override
            public void render(PoseStack pose, MultiBufferSource buffers, int light, Bargainer b, float limb, float limbAmount, float partial,
                               float age, float yaw, float pitch) {
                if (!b.isInvisible()) renderColoredCutoutModel(getParentModel(), COAT, pose, buffers, light, b, 1, 1, 1);
            }
        });
        addLayer(new CrossedArmsItemLayer<>(this, ctx.getItemInHandRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(Bargainer b) {
        return BASE;
    }

    @Override
    protected void scale(Bargainer b, PoseStack pose, float partial) {
        pose.scale(0.9375f, 0.9375f, 0.9375f);
    }
}
