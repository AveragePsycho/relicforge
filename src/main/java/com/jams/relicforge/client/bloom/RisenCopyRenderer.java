package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.infected.RisenGrowths;
import com.jams.relicforge.entity.RisenCopy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * A risen copy (outbreak thread A): the player model in its player's own skin (theirs while their client knows them,
 * else the default skin their id gives), their armour look, the biome's mould and clouded eyes over it, and its strain's
 * Rooted growths on its parts ({@link RisenGrowths}). Arms reach out like any Bloomed's.
 */
public class RisenCopyRenderer extends HumanoidMobRenderer<RisenCopy, RisenCopyRenderer.Model> {
    private final Model wide, slim;

    public RisenCopyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new Model(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = model;
        slim = new Model(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
        addLayer(new Mould(this));
        addLayer(new Growths(this));
    }

    @Override
    public void render(RisenCopy e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        model = e.slim() ? slim : wide;
        super.render(e, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(RisenCopy e) {
        UUID id = e.owner().orElse(e.getUUID());
        var conn = Minecraft.getInstance().getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
        return info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(id);
    }

    /** The player model with a Bloomed's reaching arms and a lolling head. */
    public static class Model extends PlayerModel<RisenCopy> {
        public Model(net.minecraft.client.model.geom.ModelPart root, boolean slim) {
            super(root, slim);
        }

        @Override
        public void setupAnim(RisenCopy e, float limbSwing, float amount, float age, float headYaw, float headPitch) {
            super.setupAnim(e, limbSwing, amount, age, headYaw, headPitch);
            AnimationUtils.animateZombieArms(leftArm, rightArm, e.isAggressive(), attackTime, age);
            head.zRot = (float) Math.sin(age * 0.05 + e.getId()) * 0.12f + 0.15f;
            hat.copyFrom(head);
            leftSleeve.copyFrom(leftArm);
            rightSleeve.copyFrom(rightArm);
        }
    }

    /** The biome's mould and the clouded eyes, over the skin. */
    static final class Mould extends RenderLayer<RisenCopy, Model> {
        Mould(RenderLayerParent<RisenCopy, Model> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RisenCopy e, float limbSwing, float amount,
                           float partial, float age, float headYaw, float headPitch) {
            ResourceLocation tex = RelicForge.id("textures/entity/risen_mould_" + e.kind().biomeId() + ".png");
            Model m = getParentModel();
            boolean hat = m.hat.visible, jacket = m.jacket.visible, ls = m.leftSleeve.visible, rs = m.rightSleeve.visible,
                    lp = m.leftPants.visible, rp = m.rightPants.visible;
            m.hat.visible = m.jacket.visible = m.leftSleeve.visible = m.rightSleeve.visible = m.leftPants.visible = m.rightPants.visible = false;
            m.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(tex)), light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            m.hat.visible = hat; m.jacket.visible = jacket; m.leftSleeve.visible = ls; m.rightSleeve.visible = rs;
            m.leftPants.visible = lp; m.rightPants.visible = rp;
        }
    }

    /** Its strain's Rooted growths, each on the model part it grows from. */
    static final class Growths extends RenderLayer<RisenCopy, Model> {
        Growths(RenderLayerParent<RisenCopy, Model> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RisenCopy e, float limbSwing, float amount,
                           float partial, float age, float headYaw, float headPitch) {
            if (!RelicContent.bodies().complete()) return;
            Model m = getParentModel();
            var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(com.jams.relicforge.client.facsimile.FacsimileRenderer.TEXTURE));
            for (RisenGrowths.Piece p : RisenGrowths.of(RelicContent.bodies(), e.kind())) {
                var part = switch (p.host()) {
                    case RisenGrowths.HEAD -> m.head;
                    case RisenGrowths.LEFT_ARM -> m.leftArm;
                    case RisenGrowths.RIGHT_ARM -> m.rightArm;
                    default -> m.body;
                };
                pose.pushPose();
                part.translateAndRotate(pose);
                AtlasCubes.draw(pose, vc, p.m(), p.cube(), light);
                pose.popPose();
            }
        }
    }
}
