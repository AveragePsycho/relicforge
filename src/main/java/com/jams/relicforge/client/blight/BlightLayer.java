package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.Mangle;
import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.blight.Strain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.util.List;

/**
 * The Blight's look on any creature with a model (project files blight/blight-visual-identity.md).
 * <ol>
 * <li>Mangling (step 2): if the creature's own parts move ({@link BlightMangler}), they're moved here and the model is
 * drawn with its own skin; this layer is the renderer's first, so every later layer follows the moved parts.</li>
 * <li>The lattice (step 1): the model again with its rotted skin, then emissive seams in the Hive's colour on the
 * Hive's beat (infected ones gutter out of step).</li>
 * <li>Growths (step 2): comb, crowns, cores, chitin plates and lit resin on the creature's parts; small copies of its
 * own head budding off it; threads across the gaps and rising toward the Hive.</li>
 * </ol>
 */
public class BlightLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    /** Ticks per beat of a Hive's heart. */
    static final int BEAT = 40;
    private static final float CHITIN_R = 0x2A / 255f, CHITIN_G = 0x1F / 255f, CHITIN_B = 0x38 / 255f;

    public BlightLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    /** Puts a Blight layer first in the renderer's layers (falls back to last if that can't be done). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void insertFirst(LivingEntityRenderer renderer) {
        BlightLayer layer = new BlightLayer(renderer);
        try {
            for (Field f : LivingEntityRenderer.class.getDeclaredFields()) {
                if (List.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    ((List) f.get(renderer)).add(0, layer);
                    return;
                }
            }
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight layer goes last for {}: {}", renderer.getClass().getName(), t.toString());
        }
        renderer.addLayer(layer);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount,
                       float partial, float ageInTicks, float netHeadYaw, float headPitch) {
        ClientBlight.Look look = ClientBlight.get(e.getId());
        if (look == null || e.isInvisible() || com.jams.relicforge.entity.MimicFacsimile.hiding(e)) return;
        BlightMangler.Active active = BlightMangler.current(e);
        M model = getParentModel();
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        ResourceLocation skin = getTextureLocation(e);

        if (active != null) {
            BlightMangler.apply(active, ageInTicks);
            if (active.hidden && skin != null) {
                model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light, overlay, 1, 1, 1, 1);
            }
        }

        float[] glow = glow(look, e, partial, ageInTicks);
        BlightTextures.Pair tex = skin == null ? null : BlightTextures.get(skin, look.stage());
        if (tex != null) {
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(tex.rot())), light, overlay, 1, 1, 1, 1);
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(tex.seams())), 0xF000F0, OverlayTexture.NO_OVERLAY, glow[0], glow[1], glow[2], 1);
        }
        if (active != null) growths(active, pose, buffers, light, overlay, skin, tex, glow, ageInTicks);
    }

    /** The hive light's colour now, scaled by its beat. */
    private static float[] glow(ClientBlight.Look look, LivingEntity e, float partial, float ageInTicks) {
        double k;
        if (look.stage() == Strain.INFECTED) {
            // Still turning: the light gutters on and off, out of step with any Hive.
            double t = ageInTicks * 0.9 + (look.seed() & 63);
            k = 0.25 + 0.5 * Math.max(0, Math.sin(t) * Math.sin(t * 0.37));
        } else {
            k = 0.5 + 0.5 * Rot.beat(e.level().getGameTime(), partial, look.hive(), BEAT);
        }
        return new float[]{(float) (((look.colour() >> 16) & 255) / 255.0 * k), (float) (((look.colour() >> 8) & 255) / 255.0 * k),
                (float) ((look.colour() & 255) / 255.0 * k)};
    }

    private void growths(BlightMangler.Active a, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                         ResourceLocation skin, BlightTextures.Pair tex, float[] glow, float time) {
        ModelAnatomy ma = a.model;
        Mangle plan = a.plan;
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (Mangle.Piece p : plan.pieces) {
            if (p.lit()) continue;
            pose.pushPose();
            BlightDraw.frame(pose, ma, p.frame());
            pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
            pose.mulPoseMatrix(BlightDraw.matrix(p.at()));
            pose.scale((float) p.sx(), (float) p.sy(), (float) p.sz());
            BlightDraw.cube(pose, chitin, CHITIN_R, CHITIN_G, CHITIN_B, 1, light, overlay);
            pose.popPose();
        }

        // Buds: small copies of its own head (skin, rot and seams).
        if (skin != null) {
            for (Mangle.Bud b : plan.buds) {
                ModelPart part = ma.parts.get(b.part());
                pose.pushPose();
                BlightDraw.frame(pose, ma, b.frame());
                pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
                pose.mulPoseMatrix(BlightDraw.matrix(b.at()));
                pose.scale((float) b.scale() * 16, (float) b.scale() * 16, (float) b.scale() * 16);
                RenderType[] passes = tex == null ? new RenderType[]{RenderType.entityCutoutNoCull(skin)}
                        : new RenderType[]{RenderType.entityCutoutNoCull(skin), RenderType.entityCutoutNoCull(tex.rot()), RenderType.eyes(tex.seams())};
                float[][] colours = {{1, 1, 1}, {1, 1, 1}, glow};
                int[] lights = {light, light, 0xF000F0};
                BlightDraw.partAtOrigin(part, pose, buffers, passes, colours, lights, overlay);
                pose.popPose();
            }
        }

        // Everything lit, last: resin, cores, spine tips, threads.
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (Mangle.Piece p : plan.pieces) {
            if (!p.lit()) continue;
            pose.pushPose();
            BlightDraw.frame(pose, ma, p.frame());
            pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
            pose.mulPoseMatrix(BlightDraw.matrix(p.at()));
            pose.scale((float) p.sx(), (float) p.sy(), (float) p.sz());
            BlightDraw.cube(pose, lit, glow[0], glow[1], glow[2], 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        for (float[] g : a.gaps) {
            pose.pushPose();
            BlightDraw.frame(pose, ma, (int) g[0]);
            pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
            BlightDraw.thread(pose, lit, new Vector3f(g[1], g[2], g[3]), new Vector3f(g[4], g[5], g[6]), 0.35f,
                    glow[0], glow[1], glow[2], 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        // Threads up to the Hive, fading as they rise (the light is additive, so dimmer reads as fainter).
        pose.pushPose();
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        for (Mangle.Tether t : plan.tethers) {
            int segments = 6;
            float sway = (float) Math.sin(time * 0.05 + t.x() * 0.7) * 1.5f;
            Vector3f prev = new Vector3f((float) t.x(), (float) t.y(), (float) t.z());
            for (int k = 1; k <= segments; k++) {
                float f = k / (float) segments;
                Vector3f next = new Vector3f((float) (t.x() + t.lean() * t.length() * f + sway * f * f), (float) (t.y() - t.length() * f), (float) t.z());
                float fade = 0.8f * (1 - f + 1f / segments);
                BlightDraw.thread(pose, lit, prev, next, 0.28f, glow[0] * fade, glow[1] * fade, glow[2] * fade, 0xF000F0, OverlayTexture.NO_OVERLAY);
                prev = next;
            }
        }
        pose.popPose();
    }
}
