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
    static final int BEAT = Rot.BEAT;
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
            BlightMangler.apply(active, ageInTicks, new org.joml.Matrix4f(pose.last().pose()), partial);
            if (active.hidden && skin != null) {
                model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), light, overlay, 1, 1, 1, 1);
            }
        }

        float[] glow = glow(look, e, partial, ageInTicks);
        BlightTextures.Pair tex = skin == null ? null : BlightTextures.get(skin, ClientBlight.skinStage(e.getId(), look.stage()));
        if (tex != null) {
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(tex.rot())), light, overlay, 1, 1, 1, 1);
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(tex.seams())), 0xF000F0, OverlayTexture.NO_OVERLAY, glow[0], glow[1], glow[2], 1);
        }
        if (active != null) growths(active, pose, buffers, light, overlay, skin, tex, glow, ageInTicks, detail(e));
        if (model instanceof com.jams.relicforge.client.facsimile.FacsimileModel fm) facsimile(fm, e, pose, buffers, light, overlay, glow, ageInTicks);
    }

    /**
     * The chitin stilts (Mangle.Stilt): each bent by the Facsimile's limb solver (core.facsimile.LimbIK) from its hip on
     * the body to its foot where the rig planted it; bars of chitin, lit knots at the joints and a lit point at the foot.
     */
    private static void stilts(BlightMangler.Active a, PoseStack pose, MultiBufferSource buffers, int light, int overlay, float[] glow) {
        java.util.List<Mangle.Stilt> stilts = a.plan.stilts;
        double[][][] chains = new double[stilts.size()][][];
        for (int k = 0; k < stilts.size(); k++) {
            Mangle.Stilt st = stilts.get(k);
            Vector3f h = a.stiltHips[k], f = a.stiltFeet[k];
            double[] hip = {h.x, h.y, h.z}, foot = {f.x, f.y, f.z}, out = st.out();
            double[] lengths = st.lengths();
            double total = st.length();
            // A rest chain bowed out toward its knees, so the solve folds the right way and never flickers.
            double[][] rest = new double[lengths.length + 1][];
            rest[0] = hip;
            double run = 0;
            for (int j = 0; j < lengths.length; j++) {
                run += lengths[j];
                double t = run / total, bow = Math.sin(Math.PI * t) * total * 0.3;
                rest[j + 1] = new double[]{hip[0] + (foot[0] - hip[0]) * t + out[0] * bow, hip[1] + (foot[1] - hip[1]) * t + out[1] * bow,
                        hip[2] + (foot[2] - hip[2]) * t + out[2] * bow};
            }
            chains[k] = com.jams.relicforge.core.facsimile.LimbIK.solve(rest, foot, out);
        }
        pose.pushPose();
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (double[][] c : chains) {
            for (int j = 0; j + 1 < c.length; j++) {
                float w = 2.0f - 0.4f * j;
                BlightDraw.thread(pose, chitin, v(c[j]), v(c[j + 1]), Math.max(0.9f, w), CHITIN_R, CHITIN_G, CHITIN_B, light, overlay);
            }
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (double[][] c : chains) {
            for (int j = 1; j < c.length; j++) {
                pose.pushPose();
                Vector3f p = v(c[j]);
                pose.translate(p.x, p.y, p.z);
                float s = j == c.length - 1 ? 0.7f : 1.1f;
                pose.scale(s, s, s);
                BlightDraw.cube(pose, lit, glow[0], glow[1], glow[2], 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static Vector3f v(double[] p) {
        return new Vector3f((float) p[0], (float) p[1], (float) p[2]);
    }

    /**
     * A hollowed part: its own cubes shrunk to a husk round their centre (skin, rot, seams), a cage of chitin bars along
     * the edges of the cube it was, and a lit core in the middle.
     */
    private static void hollow(ModelAnatomy ma, Mangle.Hollow h, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                               ResourceLocation skin, BlightTextures.Pair tex, float[] glow) {
        ModelPart part = ma.parts.get(h.part());
        double[] b = ma.anatomy.mainBox(h.part());
        if (b == null) return;
        float cx = (float) (b[0] + b[3]) / 2, cy = (float) (b[1] + b[4]) / 2, cz = (float) (b[2] + b[5]) / 2;
        float w = (float) (b[3] - b[0]), hh = (float) (b[4] - b[1]), d = (float) (b[5] - b[2]);
        pose.pushPose();
        BlightDraw.frame(pose, ma, h.part());
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        // The husk.
        if (skin != null) {
            java.util.List<ModelPart.Cube> cubes;
            try {
                cubes = ModelAnatomy.cubes(part);
            } catch (IllegalAccessException ex) {
                cubes = java.util.List.of();
            }
            pose.pushPose();
            float k = (float) h.keep();
            pose.translate(cx, cy, cz);
            pose.scale(k * 16, k * 16, k * 16);
            pose.translate(-cx / 16, -cy / 16, -cz / 16);
            RenderType[] passes = tex == null ? new RenderType[]{RenderType.entityCutoutNoCull(skin)}
                    : new RenderType[]{RenderType.entityCutoutNoCull(skin), RenderType.entityCutoutNoCull(tex.rot()), RenderType.eyes(tex.seams())};
            for (int i = 0; i < passes.length; i++) {
                boolean seams = i == 2;
                VertexConsumer vc = buffers.getBuffer(passes[i]);
                for (ModelPart.Cube c : cubes) {
                    c.compile(pose.last(), vc, seams ? 0xF000F0 : light, overlay, seams ? glow[0] : 1, seams ? glow[1] : 1, seams ? glow[2] : 1, 1);
                }
            }
            pose.popPose();
        }
        // The cage: twelve edges, and a girdle round the middle of the longest way.
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        float x0 = (float) b[0], y0 = (float) b[1], z0 = (float) b[2], x1 = (float) b[3], y1 = (float) b[4], z1 = (float) b[5];
        float[][] corners = new float[8][];
        for (int i = 0; i < 8; i++) corners[i] = new float[]{(i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1};
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                int j = i | bit;
                if (j == i) continue;
                bar(pose, chitin, corners[i], corners[j], light, overlay);
            }
        }
        int axis = w >= hh && w >= d ? 0 : hh >= d ? 1 : 2;
        for (int g = 1; g <= 2; g++) {
            float t = g / 3f;
            float[][] ring = new float[4][];
            for (int q = 0; q < 4; q++) {
                float[] p = new float[3];
                p[axis] = (float) (b[axis] + (b[axis + 3] - b[axis]) * t);
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                p[u] = (float) ((q == 0 || q == 3) ? b[u] : b[u + 3]);
                p[v] = (float) (q < 2 ? b[v] : b[v + 3]);
                ring[q] = p;
            }
            for (int q = 0; q < 4; q++) bar(pose, chitin, ring[q], ring[(q + 1) % 4], light, overlay);
        }
        // The core it was hollowed round.
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        float core = Math.min(w, Math.min(hh, d)) * 0.3f;
        pose.pushPose();
        pose.translate(cx, cy, cz);
        pose.scale(core, core, core);
        BlightDraw.cube(pose, lit, glow[0], glow[1], glow[2], 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.popPose();
    }

    private static void bar(PoseStack pose, VertexConsumer vc, float[] a, float[] b, int light, int overlay) {
        BlightDraw.thread(pose, vc, new Vector3f(a[0], a[1], a[2]), new Vector3f(b[0], b[1], b[2]), 0.9f,
                CHITIN_R, CHITIN_G, CHITIN_B, light, overlay);
    }

    /** Applies the frame of a piece's part (an index of the creature's anatomy) to the pose. */
    private interface Frames {
        void apply(PoseStack pose, int index);
    }

    /** A blighted Facsimile's plates, spines, comb, threads (client.blight.BlightFacsimile), in its body space. */
    private static void facsimile(com.jams.relicforge.client.facsimile.FacsimileModel fm, LivingEntity e, PoseStack pose,
                                  MultiBufferSource buffers, int light, int overlay, float[] glow, float time) {
        BlightFacsimile.Cached c = BlightFacsimile.current(e.getId());
        com.jams.relicforge.core.facsimile.Mat4[] frames = fm.frames();
        if (c == null || frames == null || fm.body() != c.body || frames.length != c.body.bones().size()) return;
        pose.pushPose();
        fm.bodySpace(pose);
        Frames at = (ps, i) -> ps.mulPoseMatrix(BlightDraw.matrix(i <= 0 ? BlightFacsimile.ROOT : frames[i - 1]));
        List<Mangle.Piece> all = new java.util.ArrayList<>(c.plan.growths.pieces);
        all.addAll(c.plan.plates);
        pieces(all, at, pose, buffers, light, overlay, glow);
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (double[] t : c.threads) {
            BlightDraw.thread(pose, lit, new Vector3f((float) t[0], (float) t[1], (float) t[2]), new Vector3f((float) t[3], (float) t[4], (float) t[5]),
                    0.35f, glow[0], glow[1], glow[2], 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
        // Threads to the Hive: the plan has them in the anatomy's model space (Y down); in body space, up is +Y.
        tethers(c.plan.growths, pose, lit, glow, time, (x, y, z) -> new Vector3f(-x, 24 - y, z));
        pose.popPose();
    }

    private interface Point {
        Vector3f at(float x, float y, float z);
    }

    /** Chitin pieces, then lit ones (each with its own buffer, asked for right before drawing with it). */
    private static void pieces(List<Mangle.Piece> pieces, Frames frames, PoseStack pose, MultiBufferSource buffers, int light, int overlay, float[] glow) {
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (Mangle.Piece p : pieces) {
            if (p.lit()) continue;
            pose.pushPose();
            frames.apply(pose, p.frame());
            pose.mulPoseMatrix(BlightDraw.matrix(p.at()));
            pose.scale((float) p.sx(), (float) p.sy(), (float) p.sz());
            BlightDraw.cube(pose, chitin, CHITIN_R, CHITIN_G, CHITIN_B, 1, light, overlay);
            pose.popPose();
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (Mangle.Piece p : pieces) {
            if (!p.lit()) continue;
            pose.pushPose();
            frames.apply(pose, p.frame());
            pose.mulPoseMatrix(BlightDraw.matrix(p.at()));
            pose.scale((float) p.sx(), (float) p.sy(), (float) p.sz());
            BlightDraw.cube(pose, lit, glow[0], glow[1], glow[2], 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    /** Threads up to the Hive, fading as they rise (the light is additive, so dimmer reads as fainter). */
    private static void tethers(Mangle plan, PoseStack pose, VertexConsumer lit, float[] glow, float time, Point to) {
        for (Mangle.Tether t : plan.tethers) {
            int segments = 6;
            float sway = (float) Math.sin(time * 0.05 + t.x() * 0.7) * 1.5f;
            Vector3f prev = to.at((float) t.x(), (float) t.y(), (float) t.z());
            for (int k = 1; k <= segments; k++) {
                float f = k / (float) segments;
                Vector3f next = to.at((float) (t.x() + t.lean() * t.length() * f + sway * f * f), (float) (t.y() - t.length() * f), (float) t.z());
                float fade = 0.8f * (1 - f + 1f / segments);
                BlightDraw.thread(pose, lit, prev, next, 0.28f, glow[0] * fade, glow[1] * fade, glow[2] * fade, 0xF000F0, OverlayTexture.NO_OVERLAY);
                prev = next;
            }
        }
    }

    /** The hive light's colour now, scaled by its beat. */
    private static float[] glow(ClientBlight.Look look, LivingEntity e, float partial, float ageInTicks) {
        double k;
        if (look.stage() == Strain.INFECTED) {
            // Still turning: the light gutters on and off, out of step with any Hive.
            double t = ageInTicks * 0.9 + (look.seed() & 63);
            k = 0.25 + 0.5 * Math.max(0, Math.sin(t) * Math.sin(t * 0.37));
        } else {
            k = 0.5 + 0.5 * BlightClock.beat(partial); // every Hive on the one beat, with its blocks (rf212)
            // Alerted: a flash runs through it, then it glares, steady and full, for the beat it stands frozen.
            double f = ClientBlight.alerted(e.getId(), e.level().getGameTime() + partial);
            if (f >= 0) k = f < 0.15 ? 1.0 + (1 - f / 0.15) * 0.6 : 1.0;
            // Its Hive's hush (rf217): the light stops on the beat, low and still, then flares as it turns to you.
            double hush = ClientHush.hushed(look.hive(), e.level().getGameTime() + partial);
            if (hush >= 0) k = hush > 0.92 ? 1.6 : 0.3;
        }
        // Past full (the alert's flash) the light runs toward white rather than overflowing.
        double w = Math.max(0, k - 1), l = Math.min(1, k);
        return new float[]{flash(((look.colour() >> 16) & 255) / 255.0 * l, w), flash(((look.colour() >> 8) & 255) / 255.0 * l, w),
                flash((look.colour() & 255) / 255.0 * l, w)};
    }

    private static float flash(double c, double w) {
        return (float) (c + (1 - c) * w);
    }

    /** Creatures drawn with every growth per frame; past these, the rest are drawn plainer (rf212). */
    static final int FULL_PER_FRAME = 16;
    /** Within this (blocks) every growth; to {@link #MID} the small ones go; past it only its body's shape. */
    static final double NEAR = 24, MID = 56;
    private static int fullThisFrame;

    /** How much of a creature's growths to draw: 0 all, 1 no small ones (buds, rings, threads), 2 only its shape. */
    private static int detail(LivingEntity e) {
        var cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double d2 = e.distanceToSqr(cam);
        int detail = d2 < NEAR * NEAR ? 0 : d2 < MID * MID ? 1 : 2;
        if (detail == 0 && fullThisFrame++ >= FULL_PER_FRAME) detail = 1;
        return detail;
    }

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = RelicForge.MODID, value = net.minecraftforge.api.distmarker.Dist.CLIENT)
    public static final class Frames_ {
        private Frames_() {}

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onFrame(net.minecraftforge.client.event.RenderLevelStageEvent event) {
            if (event.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) fullThisFrame = 0;
        }
    }

    private void growths(BlightMangler.Active a, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                         ResourceLocation skin, BlightTextures.Pair tex, float[] glow, float time, int detail) {
        ModelAnatomy ma = a.model;
        Mangle plan = a.plan;
        Frames frames = (ps, i) -> {
            BlightDraw.frame(ps, ma, i);
            ps.scale(1 / 16f, 1 / 16f, 1 / 16f);
        };
        if (detail < 2) pieces(plan.pieces, frames, pose, buffers, light, overlay, glow);

        // Buds: small copies of its own head (skin, rot and seams).
        if (skin != null && detail == 0) {
            for (Mangle.Bud b : plan.buds) {
                ModelPart part = ma.parts.get(b.part());
                pose.pushPose();
                frames.apply(pose, b.frame());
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

        // Hollowed: the bulk a husk in its cage round a core; copies of the head turning over it.
        for (Mangle.Hollow h : plan.hollows) hollow(ma, h, pose, buffers, light, overlay, skin, tex, glow);
        if (skin != null && detail == 0) {
            for (Mangle.Ring r : plan.rings) {
                ModelPart part = ma.parts.get(r.part());
                RenderType[] passes = tex == null ? new RenderType[]{RenderType.entityCutoutNoCull(skin)}
                        : new RenderType[]{RenderType.entityCutoutNoCull(skin), RenderType.entityCutoutNoCull(tex.rot()), RenderType.eyes(tex.seams())};
                float[][] colours = {{1, 1, 1}, {1, 1, 1}, glow};
                int[] lights = {light, light, 0xF000F0};
                for (int k = 0; k < r.count(); k++) {
                    pose.pushPose();
                    frames.apply(pose, r.frame());
                    pose.mulPoseMatrix(BlightDraw.matrix(r.at()));
                    pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (time * r.speed() + 360.0 * k / r.count())));
                    pose.translate(0, 0, r.radius());
                    // The face's +Y is up off the body; a model's up is -Y: turn the copy over.
                    pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180));
                    float sc = (float) r.scale();
                    pose.scale(sc * 16, sc * 16, sc * 16);
                    pose.translate(-r.centre()[0] / 16, -r.centre()[1] / 16, -r.centre()[2] / 16);
                    BlightDraw.partAtOrigin(part, pose, buffers, passes, colours, lights, overlay);
                    pose.popPose();
                }
            }
        }

        if (a.stiltFeet != null) stilts(a, pose, buffers, light, overlay, glow);
        if (detail > 0) return;

        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (float[] g : a.gaps) {
            pose.pushPose();
            frames.apply(pose, (int) g[0]);
            BlightDraw.thread(pose, lit, new Vector3f(g[1], g[2], g[3]), new Vector3f(g[4], g[5], g[6]), 0.35f,
                    glow[0], glow[1], glow[2], 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.pushPose();
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        tethers(plan, pose, lit, glow, time, Vector3f::new);
        pose.popPose();
    }
}
