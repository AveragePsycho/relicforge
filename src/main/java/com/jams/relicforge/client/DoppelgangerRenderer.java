package com.jams.relicforge.client;

import com.jams.relicforge.client.facsimile.FacsimileFaceLayer;
import com.jams.relicforge.entity.Doppelganger;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Draws a Doppelganger as its owner (rf126): their skin on the player model (slim arms if theirs are), with the
 * armour and held items it was given. Before its owner is known it borrows Steve. Truesight doesn't see decoys (rf225).
 */
public class DoppelgangerRenderer extends HumanoidMobRenderer<Doppelganger, PlayerModel<Doppelganger>> {
    private final PlayerModel<Doppelganger> wide, slim;

    public DoppelgangerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = model;
        slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
    }

    @Override
    public void render(Doppelganger d, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        // rf225: a decoy is an illusion, and Truesight sees nothing standing there.
        if (d.decoy() && com.jams.relicforge.client.form.ClientTruesight.sees(d)) return;
        model = slim(d) ? slim : wide;
        super.render(d, yaw, partialTick, pose, buffers, light);
    }

    private static boolean slim(Doppelganger d) {
        UUID id = d.ownerId().orElse(null);
        if (id == null) return false;
        var conn = Minecraft.getInstance().getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
        String kind = info != null ? info.getModelName() : DefaultPlayerSkin.getSkinModelName(id);
        return "slim".equals(kind);
    }

    @Override
    public ResourceLocation getTextureLocation(Doppelganger d) {
        return d.ownerId().map(FacsimileFaceLayer::skinOf).orElse(DefaultPlayerSkin.getDefaultSkin());
    }
}
