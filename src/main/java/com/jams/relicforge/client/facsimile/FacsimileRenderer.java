package com.jams.relicforge.client.facsimile;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.SurfaceFrame;
import com.jams.relicforge.entity.Facsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;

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
        if (entity instanceof com.jams.relicforge.entity.MimicFacsimile m && m.shownDisguise()) {
            // A mimic's disguise: just the blocks (no shadow), or the body unfolding out of them.
            float reveal = m.revealProgress(partialTicks);
            MimicDisguiseRender.draw(m, reveal, partialTicks, pose, buffers);
            if (reveal <= 0) {
                shadowRadius = 0;
                return;
            }
            float grow = 0.2f + 0.8f * (1 - (1 - reveal) * (1 - reveal));
            shadowRadius *= grow;
            pose.pushPose();
            pose.scale(grow, grow, grow);
            super.render(entity, yaw, partialTicks, pose, buffers, light);
            pose.popPose();
            return;
        }
        super.render(entity, yaw, partialTicks, pose, buffers, light);
    }

    /**
     * A climber is turned onto what it's on: nose up a wall or upside down under a ceiling, its soles on
     * it (Facsimile#surfaceTurn, the same turn its feet are placed with). A flier leans into its flight:
     * pitched forward (nose down to dive), rolled into its turns, about its middle.
     */
    @Override
    protected void setupRotations(Facsimile entity, PoseStack pose, float ageInTicks, float yaw, float partialTicks) {
        super.setupRotations(entity, pose, ageInTicks, yaw, partialTicks);
        double[][] turn = entity.surfaceTurn(partialTicks);
        if (turn != null) {
            // Here the pose is already turned by the body's yaw: take that back out of the whole turn.
            double[] r = turn[0], off = turn[1];
            double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
            double[] inv = {c, 0, -s, 0, 1, 0, s, 0, c};
            double[] tilt = new double[9];
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    tilt[i * 3 + j] = inv[i * 3] * r[j] + inv[i * 3 + 1] * r[3 + j] + inv[i * 3 + 2] * r[6 + j];
                }
            }
            pose.translate((float) (inv[0] * off[0] + inv[1] * off[1] + inv[2] * off[2]),
                    (float) (inv[3] * off[0] + inv[4] * off[1] + inv[5] * off[2]),
                    (float) (inv[6] * off[0] + inv[7] * off[1] + inv[8] * off[2]));
            double[] q = SurfaceFrame.quat(tilt);
            pose.mulPose(new Quaternionf((float) q[0], (float) q[1], (float) q[2], (float) q[3]));
            return;
        }
        // Squeezing through a gap: an upright body lies down along its way (on its front, at its torso's
        // depth off the ground); one that lies along the ground already presses itself flat.
        float squish = entity.squish(partialTicks);
        com.jams.relicforge.core.facsimile.Squeeze q = squish > 0.01f ? entity.squeeze() : null;
        if (q != null) {
            if (q.prone()) {
                float pivot = (float) q.height() * 0.5f;
                pose.translate(0, pivot, 0);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90 * squish));
                pose.translate(0, -pivot, 0);
            } else {
                BodyStats s = entity.stats();
                float flat = s == null ? 1 : (float) Math.max(0.5, Math.min(1, q.height() / s.height()));
                pose.scale(1, 1 + (flat - 1) * squish, 1);
            }
        }
        float pitch = entity.leanPitch(partialTicks), bank = entity.bank(partialTicks);
        if (Math.abs(pitch) < 0.01f && Math.abs(bank) < 0.01f) return;
        float mid = entity.getBbHeight() * 0.5f;
        pose.translate(0, mid, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-bank));
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-pitch));
        pose.translate(0, -mid, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(Facsimile entity) {
        return TEXTURE;
    }
}
