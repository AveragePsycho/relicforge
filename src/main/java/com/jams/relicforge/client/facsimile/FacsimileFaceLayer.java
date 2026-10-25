package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.entity.Facsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * A borrowed head wears a player's face: its head and hat cubes drawn again with that player's
 * skin (the player in the world, or failing that their skin from the player list, or failing that
 * the default skin for their id).
 */
public class FacsimileFaceLayer extends RenderLayer<Facsimile, FacsimileModel> {

    public FacsimileFaceLayer(RenderLayerParent<Facsimile, FacsimileModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Facsimile entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible()) return; // rf557: like the body, the borrowed face hides too
        UUID id = entity.borrowedFace().orElse(null);
        if (id == null) return;
        ResourceLocation skin = skinOf(id);
        getParentModel().renderBorrowed(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light,
                LivingEntityRenderer.getOverlayCoords(entity, 0));
    }

    public static ResourceLocation skinOf(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            Player p = mc.level.getPlayerByUUID(id);
            if (p instanceof AbstractClientPlayer acp) return acp.getSkinTextureLocation();
        }
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            if (info != null) return info.getSkinLocation();
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }
}
