package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.entity.BloomShot;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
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
 * What the Bloomed throw and shoot, drawn as blocks: a wet lump for a glob, a veined sac, a cap-headed pod, a puffball,
 * and a stiff bone-pale quill along its flight. Overgrown and ashen colours. Nothing glows.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BloomShotRenderer extends EntityRenderer<BloomShot> {
    BloomShotRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.1f;
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.BLOOM_SHOT.get(), BloomShotRenderer::new);
    }

    @Override
    public ResourceLocation getTextureLocation(BloomShot e) {
        return RelicRenderTypes.WHITE;
    }

    /** Colours by kind (rgb), overgrown then ashen. */
    private static final int[][] BODY = {
            {0x6E6A34, 0x56504A},   // glob
            {0xB59A78, 0xA8A098},   // sac
            {0x8A4A2E, 0x3A3532},   // pod (cap)
            {0xE8E0C8, 0xD8D2CA},   // quill
            {0xE8E0C8, 0xD8D2CA},   // pin
            {0xD6CFA8, 0xC4BEB6}};  // puffball

    @Override
    public void render(BloomShot e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + partial;
        Vec3 v = e.getDeltaMovement();
        int k = e.kind().ordinal();
        int rgb = BODY[k][e.ashen() ? 1 : 0];
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        pose.pushPose();
        pose.translate(0, 0.12, 0);
        float flat = (float) Math.sqrt(v.x * v.x + v.z * v.z);
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(v.x, v.z)));
        pose.mulPose(Axis.XP.rotation((float) -Math.atan2(v.y, flat)));
        switch (e.kind()) {
            case QUILL, PIN -> {
                float len = e.kind() == BloomShot.Kind.PIN ? 0.5f : 0.32f;
                cube(pose, vc, 0, 0, 0, 0.025f, 0.025f, len, r, g, b, light);
                // Its dark root end.
                cube(pose, vc, 0, 0, -len + 0.03f, 0.035f, 0.035f, 0.04f, r * 0.45f, g * 0.4f, b * 0.35f, light);
            }
            case POD -> {
                pose.mulPose(Axis.ZP.rotation(t * 0.3f));
                cube(pose, vc, 0, 0.04f, 0, 0.12f, 0.06f, 0.12f, r, g, b, light);
                cube(pose, vc, 0, -0.06f, 0, 0.05f, 0.08f, 0.05f, 0.85f, 0.82f, 0.7f, light);
            }
            default -> {
                pose.mulPose(Axis.ZP.rotation(t * 0.25f));
                float wob = Mth.sin(t * 0.8f) * 0.02f;
                float s = e.kind() == BloomShot.Kind.GLOB ? 0.11f : 0.15f;
                cube(pose, vc, 0, 0, 0, s + wob, s - wob, s, r, g, b, light);
                cube(pose, vc, s * 0.6f, s * 0.4f, 0.02f, s * 0.5f, s * 0.5f, s * 0.5f, r * 0.85f, g * 0.85f, b * 0.85f, light);
                if (e.kind() == BloomShot.Kind.SAC) cube(pose, vc, -s * 0.5f, -s * 0.3f, 0, s * 0.45f, s * 0.45f, s * 0.45f, r * 0.7f, g * 0.6f, b * 0.6f, light);
            }
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void cube(PoseStack pose, VertexConsumer vc, float x, float y, float z, float hx, float hy, float hz,
                             float r, float g, float b, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float x0 = x - hx, x1 = x + hx, y0 = y - hy, y1 = y + hy, z0 = z - hz, z1 = z + hz;
        face(vc, m, n, r, g, b, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        face(vc, m, n, r * 0.6f, g * 0.6f, b * 0.6f, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        face(vc, m, n, r * 0.85f, g * 0.85f, b * 0.85f, light, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        face(vc, m, n, r * 0.85f, g * 0.85f, b * 0.85f, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        face(vc, m, n, r * 0.75f, g * 0.75f, b * 0.75f, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        face(vc, m, n, r * 0.75f, g * 0.75f, b * 0.75f, light, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, float r, float g, float b, int light,
                             float nx, float ny, float nz, float... p) {
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 1f).uv(i == 1 || i == 2 ? 1 : 0, i >= 2 ? 1 : 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }
}
