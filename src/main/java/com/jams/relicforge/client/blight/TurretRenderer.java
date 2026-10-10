package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightTurretBlockEntity;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Defence;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * A lens turret's head (rf214; {@link Defence#turretHead}): idle it turns slowly, looking; locked on it follows its
 * target, a thin aiming line from its lens brightening and its petals opening over the charge, then holds still for
 * the last moments (the line goes white) before the beam, a bright bar that fades.
 */
public class TurretRenderer implements BlockEntityRenderer<BlightTurretBlockEntity> {
    /** Where each turret's head is turned now (yaw, pitch), eased toward where it wants to look. */
    private static final Map<BlightTurretBlockEntity, float[]> AIM = new WeakHashMap<>();

    public TurretRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlightTurretBlockEntity t, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (t.getLevel() == null) return;
        int c = BlightBlocks.colour(t.getBlockState());
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        double now = t.getLevel().getGameTime() + partial;
        Vec3 eye = t.eye();
        Entity target = t.target >= 0 ? t.getLevel().getEntity(t.target) : null;
        Vec3 aim = null;
        if (t.held != null) aim = t.held;
        else if (target != null) aim = target.getPosition(partial).add(0, target.getBbHeight() * 0.55, 0);
        else if (t.beam != null && now - t.firedAt < 20) aim = t.beam;
        float[] cur = AIM.computeIfAbsent(t, k -> new float[]{(float) (t.getBlockPos().hashCode() % 360) * Mth.DEG_TO_RAD, 0});
        float yaw, pitch;
        if (aim != null) {
            Vec3 d = aim.subtract(eye);
            yaw = (float) Math.atan2(d.x, d.z);
            pitch = (float) Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z));
        } else {
            yaw = (float) (now * 0.012 + t.getBlockPos().hashCode() * 0.37);
            pitch = (float) (-0.15 + 0.12 * Math.sin(now * 0.03 + t.getBlockPos().getX()));
        }
        float ease = aim != null ? 0.35f : 0.08f;
        cur[0] += Mth.wrapDegrees((yaw - cur[0]) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * ease;
        cur[1] += (pitch - cur[1]) * ease;
        double charge = target != null || t.held != null ? Mth.clamp((now - t.lockedAt) / Defence.TURRET_CHARGE, 0, 1) : 0;
        pose.pushPose();
        pose.translate(0.5, eye.y - t.getBlockPos().getY(), 0.5);
        pose.mulPose(Axis.YP.rotation(cur[0]));
        TenderRenderer.boxes(pose, buffers, Defence.turretHead(cur[1], charge), c, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        // The aiming line, then the beam.
        Vector3f from = new Vector3f(0.5f, (float) (eye.y - t.getBlockPos().getY()), 0.5f);
        Vector3f fwd = new Vector3f((float) (Math.sin(cur[0]) * Math.cos(cur[1])), (float) Math.sin(cur[1]), (float) (Math.cos(cur[0]) * Math.cos(cur[1])));
        from.add(new Vector3f(fwd).mul(0.35f));
        var lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        if (aim != null && (target != null || t.held != null)) {
            Vec3 rel = aim.subtract(Vec3.atLowerCornerOf(t.getBlockPos()));
            Vector3f to = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
            float k = (float) charge;
            boolean held = t.held != null;
            float w = held ? 0.045f : 0.012f + 0.025f * k;
            float bright = held ? 1 : 0.35f + 0.5f * k;
            BlightDraw.thread(pose, lit, from, to, w, Mth.lerp(held ? 0.6f : 0.1f, r, 1) * bright, Mth.lerp(held ? 0.6f : 0.1f, g, 1) * bright,
                    Mth.lerp(held ? 0.6f : 0.1f, b, 1) * bright, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        }
        double since = now - t.firedAt;
        if (t.beam != null && since >= 0 && since < Defence.TURRET_FLASH) {
            float k = (float) (1 - since / Defence.TURRET_FLASH);
            Vec3 rel = t.beam.subtract(Vec3.atLowerCornerOf(t.getBlockPos()));
            Vector3f to = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
            BlightDraw.thread(pose, lit, from, to, 0.08f + 0.18f * k, Mth.lerp(0.5f, r, 1) * k, Mth.lerp(0.5f, g, 1) * k, Mth.lerp(0.5f, b, 1) * k,
                    TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        }
    }

    @Override
    public boolean shouldRenderOffScreen(BlightTurretBlockEntity t) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
