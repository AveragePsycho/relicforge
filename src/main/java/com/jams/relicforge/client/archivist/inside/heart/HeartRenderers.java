package com.jams.relicforge.client.archivist.inside.heart;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.InsideChunkGenerator;
import com.jams.relicforge.archivist.inside.heart.HeartContent;
import com.jams.relicforge.archivist.inside.heart.HeartSlab;
import com.jams.relicforge.archivist.inside.heart.HeartTendril;
import com.jams.relicforge.archivist.inside.heart.TheHeart;
import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.HeartModels;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws the Heart's fight from {@link HeartModels} (the same meshes the offline previews draw, tools/inside_preview
 * HeartView): the Heart in each of its forms, posed from its synced move, and its tendrils as chains from their root to
 * their blade. Untextured boxes as {@code CellRenderer} draws the cells: the flesh and plate lit by the world, the Blight's
 * lattice at full brightness. The seat in the Fallen's hand is drawn as nothing.
 */
public final class HeartRenderers {
    private HeartRenderers() {}

    static final int FULL = 0xF000F0;
    /** Rendering is on one thread: every model's mesh is built into this one in turn. */
    private static final CellMesh MESH = new CellMesh();

    /** Draws the mesh's layers in the pose's current frame (solid lit, glow full bright, membranes see-through). */
    public static void draw(CellMesh m, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Matrix4f mat = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        emit(solid, m, CellMesh.TISSUE, mat, nm, light, overlay);
        emit(solid, m, CellMesh.GLOW, mat, nm, FULL, overlay);
        if (m.vertices(CellMesh.MEMBRANE) > 0) emit(buffers.getBuffer(RelicRenderTypes.GLASSY), m, CellMesh.MEMBRANE, mat, nm, light, overlay);
    }

    /** One layer's vertices; the glow faces straight up for the shader so it stays unshaded (as CellRenderer does it). */
    static void emit(VertexConsumer vc, CellMesh m, int layer, Matrix4f mat, Matrix3f nm, int light, int overlay) {
        float[] d = m.data(layer);
        int n = m.vertices(layer) * CellMesh.STRIDE;
        boolean glow = layer == CellMesh.GLOW;
        for (int o = 0; o < n; o += CellMesh.STRIDE) {
            vc.vertex(mat, d[o], d[o + 1], d[o + 2]).color(d[o + 6], d[o + 7], d[o + 8], d[o + 9]).uv(0.5f, 0.5f)
                    .overlayCoords(overlay).uv2(light);
            if (glow) vc.normal(nm, 0, 1, 0).endVertex();
            else vc.normal(nm, d[o + 3], d[o + 4], d[o + 5]).endVertex();
        }
    }

    // ---- the Heart --------------------------------------------------------------------------------------------

    /** The Heart in its form: caged and beating, the Fallen (walking, charging, grabbing, slamming, stunned), its last stand. */
    public static class Heart extends EntityRenderer<TheHeart> {
        Heart(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.6f;
        }

        @Override
        public ResourceLocation getTextureLocation(TheHeart e) {
            return RelicRenderTypes.WHITE;
        }

        @Override
        public void render(TheHeart e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            CellMesh m = MESH;
            m.clear();
            float t = e.tickCount + partial;
            int form = e.form();
            pose.pushPose();
            float body = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
            switch (form) {
                case TheHeart.CAGED -> {
                    float beat = HeartMoves.beat(t);
                    float fl = e.sinceFlinch(partial);
                    // its middle where its box's middle is (it's built hanging from its vessels, its middle HEART_MID up)
                    pose.translate(0, e.getBbHeight() * 0.5f - HeartModels.HEART_MID, 0);
                    pose.mulPose(Axis.YP.rotationDegrees(-body));
                    if (fl < 16) {
                        // a lance struck: it convulses
                        float k = 1 - fl / 16f;
                        beat = Math.max(beat, k);
                        pose.translate(0, HeartModels.HEART_MID, 0);
                        pose.mulPose(Axis.ZP.rotation(0.18f * k * Mth.sin(fl * 1.9f)));
                        pose.mulPose(Axis.XP.rotation(0.12f * k * Mth.sin(fl * 1.3f + 1)));
                        pose.translate(0, -HeartModels.HEART_MID, 0);
                    }
                    if (e.deathTime > 0) shrink(pose, e.deathTime + partial, HeartModels.HEART_MID);
                    HeartModels.heart(m, t, beat, 3);
                }
                case TheHeart.LAST -> {
                    pose.mulPose(Axis.YP.rotationDegrees(-body));
                    float burst = Math.min(1f, e.sinceForm(partial) / 40f);
                    if (e.move() == HeartMoves.BURST_UP) {
                        // it gathers itself: a tremble that builds to the burst
                        float k = Math.min(1f, e.sinceMove(partial) / HeartMoves.BURST_UP_T);
                        pose.translate(0.06f * k * Mth.sin(t * 2.3f), 0, 0.06f * k * Mth.cos(t * 2.9f));
                        burst *= 0.85f + 0.15f * (1 - k);
                    } else if (e.move() == HeartMoves.BURST) {
                        float k = Math.min(1f, e.sinceMove(partial) / 6f);
                        burst *= 0.85f + 0.15f * k;
                    }
                    if (e.deathTime > 0) shrink(pose, e.deathTime + partial, 3f);
                    HeartModels.lastStand(m, t, burst, 5);
                }
                default -> {
                    pose.mulPose(Axis.YP.rotationDegrees(-body));
                    slamPose(e, pose, partial);
                    if (e.deathTime > 0) {
                        float f = Mth.sqrt(Math.min(1f, (e.deathTime + partial - 1f) / 20f * 1.6f));
                        pose.mulPose(Axis.ZP.rotationDegrees(f * 90f));
                    }
                    HeartModels.fallen(m, t, e.walked(partial), e.charge(partial), e.grab(partial), e.eye(partial), e.shedPose(partial), 5);
                }
            }
            draw(m, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(e, 0));
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
        }

        /** Its slam: rearing back on the wind-up, then down onto its fists; stunned, it sags forward and sways. */
        private static void slamPose(TheHeart e, PoseStack pose, float partial) {
            float since = e.sinceMove(partial), lean = 0, lift = 0, roll = 0;
            switch (e.move()) {
                case HeartMoves.SLAM_UP -> {
                    float k = (float) HeartMoves.ease(since / HeartMoves.windup(HeartMoves.SLAM_UP_T, e.shed()));
                    lean = -0.22f * k;
                    lift = 0.35f * k;
                }
                case HeartMoves.SLAM -> {
                    if (since < 3) lean = Mth.lerp(since / 3f, -0.22f, 0.32f);
                    else lean = 0.32f * Math.max(0, 1 - (since - 3) / 12f);
                }
                case HeartMoves.STUN -> {
                    float k = Math.min(1f, since / 8f);
                    lean = 0.16f * k;
                    roll = 0.07f * k * Mth.sin(since * 0.15f);
                }
                default -> {}
            }
            if (lean == 0 && lift == 0 && roll == 0) return;
            pose.translate(0, lift, 0);
            pose.mulPose(Axis.XP.rotation(lean));
            pose.mulPose(Axis.ZP.rotation(roll));
        }

        /** Dying caged or in its last stand: it shrivels about its middle. */
        private static void shrink(PoseStack pose, float age, float mid) {
            float s = Math.max(0.05f, 1 - age / 20f);
            pose.translate(0, mid, 0);
            pose.scale(s, s, s);
            pose.translate(0, -mid, 0);
        }
    }

    // ---- a tendril --------------------------------------------------------------------------------------------

    /** A tendril, from its root at the cage's foot to its blade; the entity is only its hurtbox. */
    public static class Tendril extends EntityRenderer<HeartTendril> {
        Tendril(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0;
        }

        @Override
        public ResourceLocation getTextureLocation(HeartTendril e) {
            return RelicRenderTypes.WHITE;
        }

        @Override
        public void render(HeartTendril e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            CellMesh m = MESH;
            m.clear();
            float t = e.tickCount + partial;
            Vec3 at = new Vec3(Mth.lerp(partial, e.xOld, e.getX()), Mth.lerp(partial, e.yOld, e.getY()), Mth.lerp(partial, e.zOld, e.getZ()));
            Vec3 b = e.base().subtract(at), tp = e.tip(partial).subtract(at);
            float[] base = {(float) b.x, (float) b.y, (float) b.z}, tip = {(float) tp.x, (float) tp.y, (float) tp.z};
            float since = e.sincePhase(partial), slam, bloom = 0;
            switch (e.phase()) {
                case HeartMoves.T_SLAM -> slam = Math.min(1f, since / HeartMoves.SLAM_DOWN_T);
                case HeartMoves.T_BLOOM -> {
                    slam = 1;
                    bloom = Math.min(1f, since / 8f) * Mth.clamp((HeartMoves.BLOOM_T - since) / 8f, 0f, 1f);
                }
                case HeartMoves.T_RETRACT -> slam = Math.max(0f, 1 - since / 10f);
                case HeartMoves.T_SWEEP_UP -> slam = Math.min(0.7f, since / HeartMoves.SWEEP_UP_T * 0.7f);
                case HeartMoves.T_SWEEP -> slam = 0.7f;
                default -> slam = 0;
            }
            if (e.deathTime > 0) {
                slam = 1;
                bloom = Math.max(0f, 1 - (e.deathTime + partial) / 10f);
            }
            HeartModels.tendril(m, t, base, tip, slam, bloom, 11 + e.rib() * 7);
            draw(m, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(e, 0));
            super.render(e, yaw, partial, pose, buffers, light);
        }
    }

    // ---- a thrown slab -----------------------------------------------------------------------------------------

    /** A slab of iris plate in flight: three blocks of plate across, tumbling end over end along its arc. */
    public static class Slab extends EntityRenderer<HeartSlab> {
        Slab(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.2f;
        }

        @Override
        public ResourceLocation getTextureLocation(HeartSlab e) {
            return RelicRenderTypes.WHITE;
        }

        @Override
        public void render(HeartSlab e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            float t = e.tickCount + partial;
            Vec3 now = e.at(t), was = new Vec3(Mth.lerp(partial, e.xOld, e.getX()), Mth.lerp(partial, e.yOld, e.getY()), Mth.lerp(partial, e.zOld, e.getZ()));
            Vec3 d = e.to().subtract(e.from());
            BlockState plate = InsideChunkGenerator.state(InsidePlan.Fill.PLATE, 0), dark = InsideChunkGenerator.state(InsidePlan.Fill.PLATE_DARK, 0);
            var blocks = Minecraft.getInstance().getBlockRenderer();
            pose.pushPose();
            pose.translate(now.x - was.x, now.y - was.y, now.z - was.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
            pose.mulPose(Axis.XP.rotationDegrees(t * 14f));
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    pose.pushPose();
                    pose.translate(x - 0.5, -0.5, z - 0.5);
                    blocks.renderSingleBlock(plate, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                    pose.translate(0, -0.6, 0);
                    pose.scale(1, 0.6f, 1);
                    blocks.renderSingleBlock(dark, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                    pose.popPose();
                }
            }
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(HeartContent.HEART.get(), Heart::new);
            event.registerEntityRenderer(HeartContent.TENDRIL.get(), Tendril::new);
            event.registerEntityRenderer(HeartContent.GRAB_SEAT.get(), NoopRenderer::new);
            event.registerEntityRenderer(HeartContent.SLAB.get(), Slab::new);
        }
    }
}
