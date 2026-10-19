package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.ManifestSpirit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws a Manifest spirit: an armoured figure (textures/entity/manifest_spirit.png, tools/gen_manifest_spirit.py) in
 * its element's colour, lit from within and see-through, with a faint larger shell round it. It floats with its legs
 * trailing; at rest its arms hang ready, on guard they cross before it, and in a rush its fists blur in a barrage
 * (two fainter pairs of arms a beat behind the real ones). An evolved spirit's shell burns pale and bright.
 */
public class ManifestSpiritRenderer extends EntityRenderer<ManifestSpirit> {
    private static final ResourceLocation SKIN = RelicForge.id("textures/entity/manifest_spirit.png");
    private final PlayerModel<ManifestSpirit> model;

    public ManifestSpiritRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        model = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false);
        model.hat.visible = false;
        model.jacket.visible = false;
        model.leftSleeve.visible = false;
        model.rightSleeve.visible = false;
        model.leftPants.visible = false;
        model.rightPants.visible = false;
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(ManifestSpirit s) {
        return SKIN;
    }

    @Override
    public void render(ManifestSpirit s, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = s.tickCount + partial;
        float body = Mth.rotLerp(partial, s.yBodyRotO, s.yBodyRot);
        float head = Mth.rotLerp(partial, s.yHeadRotO, s.yHeadRot) - body;
        float pitch = Mth.lerp(partial, s.xRotO, s.getXRot());
        int c = s.tint();
        float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
        // Keep it bright whatever the element: a dark colour is lifted towards white.
        float lift = Math.max(0, 0.55f - Math.max(r, Math.max(g, b)));
        r += lift;
        g += lift;
        b += lift;
        byte mode = s.mode();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - body));
        pose.translate(0, 0.06 * Math.sin(age * 0.11), 0);
        if (mode == ManifestSpirit.RUSH) pose.mulPose(Axis.XP.rotationDegrees(12)); // leaning into it
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501, 0);

        pose(s, mode, age, head, pitch, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(SKIN));
        model.renderToBuffer(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r, g, b, 0.82f);

        // The barrage: fainter fists a beat behind.
        if (mode == ManifestSpirit.RUSH) {
            setAllVisible(false);
            model.leftArm.visible = true;
            model.rightArm.visible = true;
            for (int k = 1; k <= 2; k++) {
                pose(s, mode, age, head, pitch, k * 0.85f);
                model.renderToBuffer(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, r, g, b, 0.38f / k);
            }
            setAllVisible(true);
        }

        // The shell: the same figure a little larger, faint; an evolved spirit's burns pale.
        pose.pushPose();
        pose.translate(0, 0.75, 0);
        float swell = 1.07f + 0.02f * Mth.sin(age * 0.2f);
        pose.scale(swell, swell, swell);
        pose.translate(0, -0.75, 0);
        pose(s, mode, age, head, pitch, 0);
        boolean evolved = s.evolved();
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(SKIN)), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, evolved ? 1 : r, evolved ? 0.92f : g, evolved ? 1 : b, evolved ? 0.3f : 0.16f);
        pose.popPose();

        pose.popPose();
        super.render(s, yaw, partial, pose, buffers, light);
    }

    private void setAllVisible(boolean v) {
        model.head.visible = v;
        model.body.visible = v;
        model.leftArm.visible = v;
        model.rightArm.visible = v;
        model.leftLeg.visible = v;
        model.rightLeg.visible = v;
    }

    /** Its pose for this frame; {@code lag} puts the barrage's arms a beat behind. */
    private void pose(ManifestSpirit s, byte mode, float age, float head, float pitch, float lag) {
        model.attackTime = 0;
        model.crouching = false;
        model.riding = false;
        model.young = false;
        model.setupAnim(s, 0, 0, age, head, pitch);
        // Floating: legs trail, a little apart.
        model.rightLeg.xRot = 0.22f + 0.05f * Mth.sin(age * 0.11f);
        model.leftLeg.xRot = 0.32f + 0.05f * Mth.sin(age * 0.11f + 1);
        model.rightLeg.zRot = 0.06f;
        model.leftLeg.zRot = -0.06f;
        model.rightLeg.yRot = 0;
        model.leftLeg.yRot = 0;
        switch (mode) {
            case ManifestSpirit.RUSH -> {
                float t = (age - lag) * 2.4f;
                model.rightArm.xRot = -1.55f + 0.45f * Mth.sin(t);
                model.leftArm.xRot = -1.55f + 0.45f * Mth.sin(t + Mth.PI);
                model.rightArm.yRot = -0.15f + 0.2f * Mth.cos(t * 0.7f + lag);
                model.leftArm.yRot = 0.15f + 0.2f * Mth.cos(t * 0.7f + 2 + lag);
                model.rightArm.zRot = 0;
                model.leftArm.zRot = 0;
            }
            case ManifestSpirit.GUARD -> {
                model.rightArm.xRot = -1.35f;
                model.leftArm.xRot = -1.35f;
                model.rightArm.yRot = -0.75f;
                model.leftArm.yRot = 0.75f;
                model.rightArm.zRot = 0.2f;
                model.leftArm.zRot = -0.2f;
            }
            default -> {
                // At rest: arms low and a little out, fists ready; sent, raised to fight.
                boolean sent = mode == ManifestSpirit.SENT;
                float breathe = 0.05f * Mth.sin(age * 0.09f);
                model.rightArm.xRot = (sent ? -0.9f : -0.25f) + breathe;
                model.leftArm.xRot = (sent ? -0.7f : -0.2f) - breathe;
                model.rightArm.yRot = sent ? -0.3f : 0;
                model.leftArm.yRot = sent ? 0.3f : 0;
                model.rightArm.zRot = 0.18f;
                model.leftArm.zRot = -0.18f;
            }
        }
    }
}
