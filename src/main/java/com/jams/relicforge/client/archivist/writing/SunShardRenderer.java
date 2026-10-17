package com.jams.relicforge.client.archivist.writing;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.writing.SunShardBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The Shard of the Sun's sky: under a roof (the first block above it, up to {@link SunShardBlockEntity#REACH} up, with a
 * solid underside), a disc of day sky opens on that ceiling, turning very slowly, its stepped sun drifting round, and a
 * soft shaft of light falls from it to the shard. Under the open sky there is nothing to open, and the shard just shines.
 */
public class SunShardRenderer implements BlockEntityRenderer<SunShardBlockEntity> {
    static final ResourceLocation SKY = new ResourceLocation(RelicForge.MODID, "textures/block/archivist/sky_patch.png");
    static final ResourceLocation SHAFT = new ResourceLocation(RelicForge.MODID, "textures/block/archivist/sun_shaft.png");
    /** The patch's radius on the ceiling, in blocks. */
    private static final float RADIUS = 1.9f;

    public SunShardRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SunShardBlockEntity shard, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = shard.getLevel();
        if (level == null) return;
        BlockPos at = shard.getBlockPos();
        int height = -1;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= SunShardBlockEntity.REACH; dy++) {
            q.set(at.getX(), at.getY() + dy, at.getZ());
            if (level.getBlockState(q).isFaceSturdy(level, q, Direction.DOWN)) {
                height = dy;
                break;
            }
        }
        if (height < 0) return;
        float time = (level.getGameTime() % 72000L) + partial;
        float breathe = 0.88f + 0.08f * (float) Math.sin(time * 0.02f);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        // The sky: a disc on the ceiling's underside, turning a full circle in about ten minutes.
        pose.pushPose();
        pose.translate(0, height - 0.005, 0);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.03f));
        VertexConsumer sky = buffers.getBuffer(RenderType.entityTranslucentEmissive(SKY));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float r = RADIUS;
        vertex(sky, m, n, -r, 0, -r, 0, 0, breathe, 0, 1, 0);
        vertex(sky, m, n, r, 0, -r, 1, 0, breathe, 0, 1, 0);
        vertex(sky, m, n, r, 0, r, 1, 1, breathe, 0, 1, 0);
        vertex(sky, m, n, -r, 0, r, 0, 1, breathe, 0, 1, 0);
        pose.popPose();

        // The shaft: two crossed planes from the ceiling down to the shard's tip, brightest at the top.
        float top = height - 0.01f, bottom = 0.85f;
        if (top > bottom + 0.2f) {
            VertexConsumer shaft = buffers.getBuffer(RenderType.entityTranslucentEmissive(SHAFT));
            for (int i = 0; i < 2; i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(45 + 90 * i + time * 0.03f));
                m = pose.last().pose();
                n = pose.last().normal();
                float w = 0.55f, a = 0.55f * breathe;
                vertex(shaft, m, n, -w, top, 0, 0, 0, a, 0, 1, 0);
                vertex(shaft, m, n, w, top, 0, 1, 0, a, 0, 1, 0);
                vertex(shaft, m, n, w * 0.45f, bottom, 0, 1, 1, a, 0, 1, 0);
                vertex(shaft, m, n, -w * 0.45f, bottom, 0, 0, 1, a, 0, 1, 0);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** The emissive shader still shades by the normal; an upward one is lit fully by both world lights. */
    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v, float a,
                               float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(1f, 1f, 1f, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(n, nx, ny, nz).endVertex();
    }

    @Override
    public boolean shouldRenderOffScreen(SunShardBlockEntity shard) {
        return true;
    }
}
