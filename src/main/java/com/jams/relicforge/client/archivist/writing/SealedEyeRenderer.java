package com.jams.relicforge.client.archivist.writing;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.writing.SealedEyeBlock;
import com.jams.relicforge.archivist.writing.SealedEyeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The Sealed Eye's iris, behind its lattice bars: it turns to the nearest player within {@link #SIGHT} blocks in front
 * of it (easing across, never snapping), and drifts back to the middle when nobody is there.
 */
public class SealedEyeRenderer implements BlockEntityRenderer<SealedEyeBlockEntity> {
    static final ResourceLocation IRIS = new ResourceLocation(RelicForge.MODID, "textures/block/archivist/iris.png");
    private static final double SIGHT = 16;
    /** The iris's half-size and how far it may travel from the middle, in model pixels; its depth between white and bars. */
    private static final float HALF = 2.6f, TRAVEL = 2.1f, DEPTH = 14.3f;

    public SealedEyeRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SealedEyeBlockEntity eye, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = eye.getLevel();
        if (level == null) return;
        Direction facing = eye.getBlockState().hasProperty(SealedEyeBlock.FACING) ? eye.getBlockState().getValue(SealedEyeBlock.FACING) : Direction.NORTH;
        // The eye sits against the wall, behind the block's middle.
        Vec3 centre = Vec3.atCenterOf(eye.getBlockPos()).add(-facing.getStepX() * 0.38, 0, -facing.getStepZ() * 0.38);
        // Where it should look: the nearest player in front of it.
        Player nearest = null;
        double best = SIGHT * SIGHT;
        for (Player p : level.players()) {
            Vec3 d = p.getEyePosition(partial).subtract(centre);
            if (d.x * facing.getStepX() + d.z * facing.getStepZ() <= 0.1) continue;
            double dist = d.lengthSqr();
            if (dist < best) {
                best = dist;
                nearest = p;
            }
        }
        float tx = 0, ty = 0;
        if (nearest != null) {
            Vec3 d = nearest.getEyePosition(partial).subtract(centre);
            double ahead = d.x * facing.getStepX() + d.z * facing.getStepZ();
            // Its right, as it looks out: the facing turned clockwise.
            Direction right = facing.getClockWise();
            double across = d.x * right.getStepX() + d.z * right.getStepZ();
            tx = (float) Mth.clamp(across / Math.max(0.5, ahead), -1, 1);
            ty = (float) Mth.clamp(d.y / Math.max(0.5, Math.sqrt(ahead * ahead + across * across)), -1, 1);
        }
        long now = net.minecraft.Util.getMillis();
        float dt = eye.lastFrame == 0 ? 1 : Math.min(1, (now - eye.lastFrame) / 400f);
        eye.lastFrame = now;
        eye.lookX += (tx - eye.lookX) * dt;
        eye.lookY += (ty - eye.lookY) * dt;

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));   // the model is drawn facing north
        pose.translate(-0.5, -0.5, -0.5);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        // In the model's own frame (facing north, -z) the eye's right is +x.
        float cx = 8 + eye.lookX * TRAVEL, cy = 8 + eye.lookY * TRAVEL;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(IRIS));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        // Seen from the front +x is on the viewer's left, so u runs the other way.
        vertex(vc, m, n, cx + HALF, cy - HALF, 0, 1, light, overlay);
        vertex(vc, m, n, cx - HALF, cy - HALF, 1, 1, light, overlay);
        vertex(vc, m, n, cx - HALF, cy + HALF, 1, 0, light, overlay);
        vertex(vc, m, n, cx + HALF, cy + HALF, 0, 0, light, overlay);
        pose.popPose();
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float u, float v, int light, int overlay) {
        vc.vertex(m, x, y, DEPTH).color(1f, 1f, 1f, 1f).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, 0, 0, -1).endVertex();
    }
}
