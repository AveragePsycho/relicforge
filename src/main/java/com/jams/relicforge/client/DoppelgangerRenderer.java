package com.jams.relicforge.client;

import com.jams.relicforge.client.facsimile.FacsimileFaceLayer;
import com.jams.relicforge.entity.Doppelganger;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Draws a Doppelganger as its owner (rf126): their skin on the player model (slim arms if theirs are), with the
 * armour and held items it was given. Before its owner is known it borrows Steve. Truesight doesn't see decoys (rf225).
 * A blade spirit (release.ReleaseService) is drawn see-through in its element's light.
 */
public class DoppelgangerRenderer extends HumanoidMobRenderer<Doppelganger, PlayerModel<Doppelganger>> {
    private final PlayerModel<Doppelganger> wide, slim;

    public DoppelgangerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new Tinted(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = model;
        slim = new Tinted(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
    }

    @Override
    public void render(Doppelganger d, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        // rf225: a decoy is an illusion, and Truesight sees nothing standing there.
        if (d.decoy() && com.jams.relicforge.client.form.ClientTruesight.sees(d)) return;
        model = slim(d) ? slim : wide;
        int rgb = d.spirit();
        if (rgb != 0) {
            // Its light breathes a little, and it's never quite solid.
            float breath = 0.55f + 0.1f * (float) Math.sin((d.tickCount + partialTick) * 0.15f);
            ((Tinted) model).tint((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, breath);
        } else ((Tinted) model).tint(1, 1, 1, 1);
        super.render(d, yaw, partialTick, pose, buffers, light);
        ((Tinted) model).tint(1, 1, 1, 1);
    }

    @Override
    protected RenderType getRenderType(Doppelganger d, boolean bodyVisible, boolean translucent, boolean glowing) {
        if (d.spirit() != 0 && bodyVisible) return RenderType.entityTranslucent(getTextureLocation(d));
        return super.getRenderType(d, bodyVisible, translucent, glowing);
    }

    /** The player model with a tint the renderer sets per double (a spirit's light: mostly its colour, a little skin). */
    private static final class Tinted extends PlayerModel<Doppelganger> {
        private float r = 1, g = 1, b = 1, a = 1;

        Tinted(net.minecraft.client.model.geom.ModelPart root, boolean slim) {
            super(root, slim);
        }

        void tint(float r, float g, float b, float a) {
            // Washed toward the light, so the skin still shows through faintly.
            this.r = 0.25f + 0.75f * r;
            this.g = 0.25f + 0.75f * g;
            this.b = 0.25f + 0.75f * b;
            this.a = a;
        }

        @Override
        public void renderToBuffer(PoseStack pose, VertexConsumer vc, int light, int overlay, float red, float green, float blue, float alpha) {
            super.renderToBuffer(pose, vc, light, overlay, red * r, green * g, blue * b, alpha * a);
        }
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
