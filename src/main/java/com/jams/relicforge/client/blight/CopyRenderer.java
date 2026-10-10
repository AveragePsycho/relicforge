package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.BlightCopy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/**
 * A printed copy of a player (rf219): a player's body (the default skin their id gives; a downloaded skin can't be
 * repainted) in their armour, its skin Salvaged and lit in its Hive's colour by the Blight's layer.
 */
public class CopyRenderer extends HumanoidMobRenderer<BlightCopy, PlayerModel<BlightCopy>> {
    public CopyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
    }

    @Override
    public ResourceLocation getTextureLocation(BlightCopy e) {
        return DefaultPlayerSkin.getDefaultSkin(e.who());
    }

    @Override
    public void render(BlightCopy e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (ClientBlight.get(e.getId()) == null) {
            ClientBlight.lend(e.getId(), new ClientBlight.Look(Strain.BLIGHTED, 10, e.getUUID().getLeastSignificantBits(), e.hive(), e.colour()));
            ClientBlight.skin(e.getId(), Strain.SALVAGED);
        }
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
