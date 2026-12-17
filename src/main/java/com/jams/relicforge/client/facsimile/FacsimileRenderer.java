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
        addLayer(new MimicCamoLayer(this));
        addLayer(new FixtureLayer(this));
        addLayer(new CompanionLayer(this)); // polish P10: puppets and spirits wear their own look
    }

    @Override
    public void render(Facsimile entity, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        // The horde benchmark (W0) times Bloomed bodies as horde.render.bodies and counts them.
        if (!(entity instanceof com.jams.relicforge.entity.BloomedFacsimile)) {
            renderBody(entity, yaw, partialTicks, pose, buffers, light);
            return;
        }
        com.jams.relicforge.core.perf.PerfProbe probe = com.jams.relicforge.core.perf.PerfProbe.CLIENT;
        probe.begin(com.jams.relicforge.core.perf.BenchSections.RENDER_BODIES);
        try {
            renderBody(entity, yaw, partialTicks, pose, buffers, light);
        } finally {
            probe.end(com.jams.relicforge.core.perf.BenchSections.RENDER_BODIES);
            if (probe.enabled() && !com.jams.relicforge.client.ShaderPacks.inShadowPass()) // a body drawn, not its shadow pass
                probe.add(com.jams.relicforge.core.perf.BenchSections.COUNT_BODIES, 1);
        }
    }

    private void renderBody(Facsimile entity, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        BodyStats s = entity.stats();
        shadowRadius = s == null ? 0.5f : (float) Math.max(0.3, s.width() * 0.45);
        // 2026-11-03: far off in the dark, a friend's shape (ImposterRender).
        if (ImposterRender.draw(entity, yaw, partialTicks, pose, buffers, light)) return;
        if (entity instanceof com.jams.relicforge.entity.MimicFacsimile m && m.shownDisguise()) {
            // A mimic's disguise: just the blocks (no shadow), or the body unfolding out of them.
            float reveal = m.revealProgress(partialTicks);
            // Truesight (rf100) sees the thing in the disguise.
            if (com.jams.relicforge.client.form.ClientTruesight.sees(m)) reveal = Math.max(reveal, 1f);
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
        double[][] turn = entity.surfaceTurn(partialTicks);
        if (turn == null) super.setupRotations(entity, pose, ageInTicks, yaw, partialTicks);
        else {
            // On a wall or a ceiling the vanilla turns are done here instead, so the death tip-over and a
            // Dinnerbone flip happen in the body's own frame, after it's turned onto what it's on (super does
            // them before, which tipped a dying climber over sideways off the wall).
            if (isShaking(entity)) yaw += (float) (Math.cos(entity.tickCount * 3.25) * Math.PI * 0.4);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - yaw));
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
            if (entity.deathTime > 0) {
                float f = Math.min(1, net.minecraft.util.Mth.sqrt((entity.deathTime + partialTicks - 1) / 20f * 1.6f));
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(f * getFlipDegrees(entity)));
            } else if (isEntityUpsideDown(entity)) {
                pose.translate(0, entity.getBbHeight() + 0.1f, 0);
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180));
            }
            return;
        }
        float pitch = entity.leanPitch(partialTicks), bank = entity.bank(partialTicks);
        if (Math.abs(pitch) < 0.01f && Math.abs(bank) < 0.01f) return;
        float mid = entity.getBbHeight() * 0.5f;
        pose.translate(0, mid, 0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-bank));
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-pitch));
        pose.translate(0, -mid, 0);
    }

    /** A bell lights up once it has seen you (Abyss step 3): its whole body glowing from within, brightening and dimming. */
    @Override
    protected int getBlockLightLevel(Facsimile entity, net.minecraft.core.BlockPos pos) {
        int base = super.getBlockLightLevel(entity, pos);
        float lit = entity.bellLight(1f);
        return lit <= 0 ? base : Math.max(base, Math.round(lit * 15));
    }

    @Override
    public ResourceLocation getTextureLocation(Facsimile entity) {
        return TEXTURE;
    }
}
