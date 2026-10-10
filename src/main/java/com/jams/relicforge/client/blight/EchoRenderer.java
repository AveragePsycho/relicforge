package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.BlightEcho;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** An echo of a villager (rf221): a villager's body, its skin Salvaged, lit by the Blight's layer in its Hive's colour. */
public class EchoRenderer extends MobRenderer<BlightEcho, VillagerModel<BlightEcho>> {
    private static final ResourceLocation SKIN = new ResourceLocation("minecraft", "textures/entity/villager/villager.png");

    public EchoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new VillagerModel<>(ctx.bakeLayer(ModelLayers.VILLAGER)), 0.3f);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightEcho e) {
        return SKIN;
    }

    @Override
    public void render(BlightEcho e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (ClientBlight.get(e.getId()) == null) {
            ClientBlight.lend(e.getId(), new ClientBlight.Look(Strain.BLIGHTED, 10, e.getId(), Long.MIN_VALUE, e.colour()));
            ClientBlight.skin(e.getId(), Strain.SALVAGED);
        }
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
