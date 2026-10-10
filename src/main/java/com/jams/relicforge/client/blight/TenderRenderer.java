package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Tender;
import com.jams.relicforge.entity.BlightTender;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws a Tender (rf211) from its body ({@link Tender#body}): dark plates, its seams and core in its Hive's light.
 * Folding out of its wall it swings from lying flat in the wall's face to standing; a Seer clings to a ceiling upside
 * down. A Porter's load rides in its cradle.
 */
public class TenderRenderer extends EntityRenderer<BlightTender> {
    static final int FULL = 0xF000F0;

    public TenderRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.2f;
    }

    @Override
    public ResourceLocation getTextureLocation(BlightTender e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(BlightTender e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float unfold = e.unfold(partial);
        float tilt = (float) Tender.tilt(unfold);
        float time = e.level().getGameTime() + partial;
        double beat = BlightClock.phase(partial) - 0.18; // its seams flash on the swell, with the blocks (rf212)
        double walk = e.walkAnimation.position(partial) * 1.6;
        Direction face = e.face();
        boolean ceiling = e.clinging() && face == Direction.DOWN;
        pose.pushPose();
        if (ceiling) {
            // Hung from the ceiling, upside down, the whole time.
            pose.translate(0, e.getBbHeight(), 0);
            pose.mulPose(Axis.XP.rotationDegrees(180));
        } else if (tilt < 1) {
            // Lying in its wall's face, swinging out to stand.
            Vector3f n = new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ());
            float k = 1 - tilt;
            pose.translate(-n.x * 0.5f * k, (0.5f - n.y * 0.5f) * k, -n.z * 0.5f * k);
            Quaternionf lie = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), n);
            pose.mulPose(lie.slerp(new Quaternionf(), tilt));
        }
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        Tender.Pose p = new Tender.Pose(e.arms(), unfold, walk, beat, e.act());
        boxes(pose, buffers, Tender.body(e.kind(), p), e.colour(), light, LivingEntityRenderer.getOverlayCoords(e, 0));
        ItemStack carried = e.carried();
        if (!carried.isEmpty()) {
            pose.pushPose();
            pose.translate(0, 0.3 * tilt, 0);
            pose.scale(0.45f, 0.45f, 0.45f);
            Minecraft.getInstance().getItemRenderer().renderStatic(carried, ItemDisplayContext.GROUND, light,
                    LivingEntityRenderer.getOverlayCoords(e, 0), pose, buffers, e.level(), e.getId());
            pose.popPose();
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    /** The material colours: dark and mid chitin, pale plate, nacre. */
    static float[] tone(Tender.Mat m) {
        return switch (m) {
            case DARK -> new float[]{0x1E / 255f, 0x18 / 255f, 0x26 / 255f};
            case MID -> new float[]{0x36 / 255f, 0x2C / 255f, 0x44 / 255f};
            case LIGHT -> new float[]{0x58 / 255f, 0x4C / 255f, 0x66 / 255f};
            default -> new float[]{0xD2 / 255f, 0xC8 / 255f, 0xDC / 255f};
        };
    }

    /** Draws a body's boxes: solid ones lit by the world, its light full bright in its Hive's colour, membrane see-through. */
    static void boxes(PoseStack pose, MultiBufferSource buffers, List<Tender.Box> boxes, int colour, int light, int overlay) {
        float r = (colour >> 16 & 255) / 255f, g = (colour >> 8 & 255) / 255f, b = (colour & 255) / 255f;
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (Tender.Box x : boxes) {
            if (x.mat() == Tender.Mat.LIT || x.mat() == Tender.Mat.MEMBRANE) continue;
            float[] t = tone(x.mat());
            box(pose, solid, x, t[0], t[1], t[2], 1, light, overlay);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (Tender.Box x : boxes) {
            if (x.mat() == Tender.Mat.LIT) box(pose, lit, x, r, g, b, 1, FULL, overlay);
        }
        VertexConsumer skin = buffers.getBuffer(RenderType.entityTranslucent(RelicRenderTypes.WHITE));
        for (Tender.Box x : boxes) {
            if (x.mat() == Tender.Mat.MEMBRANE) box(pose, skin, x, Mth.lerp(0.4f, r, 1), Mth.lerp(0.4f, g, 1), Mth.lerp(0.4f, b, 1), 0.55f, FULL, overlay);
        }
    }

    private static void box(PoseStack pose, VertexConsumer vc, Tender.Box x, float r, float g, float b, float a, int light, int overlay) {
        pose.pushPose();
        double[] c = x.c(), ax = x.ax(), ay = x.ay(), az = x.az();
        Matrix4f m = new Matrix4f(
                (float) (ax[0] * 2 * x.hx()), (float) (ax[1] * 2 * x.hx()), (float) (ax[2] * 2 * x.hx()), 0,
                (float) (ay[0] * 2 * x.hy()), (float) (ay[1] * 2 * x.hy()), (float) (ay[2] * 2 * x.hy()), 0,
                (float) (az[0] * 2 * x.hz()), (float) (az[1] * 2 * x.hz()), (float) (az[2] * 2 * x.hz()), 0,
                (float) c[0], (float) c[1], (float) c[2], 1);
        pose.last().pose().mul(m);
        Matrix3f rot = new Matrix3f(
                (float) ax[0], (float) ax[1], (float) ax[2],
                (float) ay[0], (float) ay[1], (float) ay[2],
                (float) az[0], (float) az[1], (float) az[2]);
        pose.last().normal().mul(rot);
        BlightDraw.cube(pose, vc, r, g, b, a, light, overlay);
        pose.popPose();
    }
}
