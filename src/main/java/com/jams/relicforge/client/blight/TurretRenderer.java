package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightTurretBlockEntity;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.WorldFx;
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
 * the last moments (the line goes white) before the beam. rf276: dashes of light run down the sight line to a hex mark
 * closing on its target; the shot is a glowing beam with a white-hot core, a burst and a ring where it lands.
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
            float[] col = held ? new float[]{Mth.lerp(0.6f, r, 1), Mth.lerp(0.6f, g, 1), Mth.lerp(0.6f, b, 1)} : new float[]{r, g, b};
            // The sight line: faint and steady, with dashes of light running down it to the mark, faster as it charges.
            float bright = held ? 1 : 0.25f + 0.45f * k;
            BlightDraw.thread(pose, lit, from, to, held ? 0.03f : 0.01f + 0.012f * k, col[0] * bright * 0.6f, col[1] * bright * 0.6f,
                    col[2] * bright * 0.6f, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
            Vector3f d = new Vector3f(to).sub(from);
            float len = d.length();
            if (len > 0.5f) {
                Vector3f u = new Vector3f(d).div(len);
                float flow = (float) ((now * (0.25 + 0.6 * k)) % 1.6);
                for (float s = flow; s < len - 0.4f; s += 1.6f) {
                    Vector3f a = new Vector3f(u).mul(s).add(from), e = new Vector3f(u).mul(Math.min(len, s + 0.55f)).add(from);
                    BlightDraw.thread(pose, lit, a, e, held ? 0.05f : 0.025f + 0.02f * k, col[0] * bright, col[1] * bright, col[2] * bright,
                            TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
                }
                // The mark: a hex round where it aims, closing in as it charges, turning white and still when held.
                float hr = held ? 0.42f : 1.5f - 1.0f * k;
                float spin = held ? 0 : (float) (now * 0.15);
                hex(pose, lit, to, u, hr, spin, held ? 0.05f : 0.03f, col, bright);
                if (held) hex(pose, lit, to, u, 0.75f, (float) Math.PI / 6, 0.025f, col, 0.7f);
            }
        }
        double since = now - t.firedAt;
        if (t.beam != null && since >= 0 && since < Defence.TURRET_FLASH + 4 && FIRED.getOrDefault(t, Long.MIN_VALUE) != t.firedAt) {
            // The shot, once: a beam of light with a bright core, a burst where it lands and a ring thrown out there.
            FIRED.put(t, t.firedAt);
            Vec3 start = Vec3.atLowerCornerOf(t.getBlockPos()).add(from.x, from.y, from.z);
            int core = 0xFF000000 | ((int) (Mth.lerp(0.65f, r, 1) * 255) << 16) | ((int) (Mth.lerp(0.65f, g, 1) * 255) << 8) | (int) (Mth.lerp(0.65f, b, 1) * 255);
            WorldFx.beam(start, t.beam, 0.38f, core & 0xFFFFFF, c & 0xFFFFFF, Defence.TURRET_FLASH + 4, false);
            WorldFx.flash(start, 0.9f, c & 0xFFFFFF, 8);
            WorldFx.flash(t.beam, 1.8f, core & 0xFFFFFF, 10);
            WorldFx.shockwave(t.beam.subtract(0, 0.4, 0), 2.6f, c & 0xFFFFFF, 14);
            var level = t.getLevel();
            for (int i = 0; i < 14; i++) {
                level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, t.beam.x, t.beam.y, t.beam.z,
                        (Math.random() - 0.5) * 0.6, Math.random() * 0.4, (Math.random() - 0.5) * 0.6);
            }
        }
        if (t.beam != null && since >= 0 && since < 4) {
            // A white-hot core for the first moments, under the beam's glow.
            float k = (float) (1 - since / 4);
            Vec3 rel = t.beam.subtract(Vec3.atLowerCornerOf(t.getBlockPos()));
            Vector3f to = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
            BlightDraw.thread(pose, lit, from, to, 0.05f + 0.07f * k, k, k, k, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        }
    }

    /** Which shot each turret last threw its light for (so a beam is thrown once, not every frame). */
    private static final Map<BlightTurretBlockEntity, Long> FIRED = new WeakHashMap<>();

    /** A hexagon of thin bars round {@code at}, square to {@code axis}. */
    private static void hex(PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc, Vector3f at, Vector3f axis, float radius, float spin,
                            float width, float[] c, float bright) {
        Vector3f ref = Math.abs(axis.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f u = new Vector3f(axis).cross(ref).normalize(), v = new Vector3f(axis).cross(u).normalize();
        Vector3f prev = null;
        for (int i = 0; i <= 6; i++) {
            float a = spin + i * (float) Math.PI / 3;
            Vector3f p = new Vector3f(u).mul(Mth.cos(a) * radius).add(new Vector3f(v).mul(Mth.sin(a) * radius)).add(at);
            if (prev != null) BlightDraw.thread(pose, vc, prev, p, width, c[0] * bright, c[1] * bright, c[2] * bright, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
            prev = p;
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
