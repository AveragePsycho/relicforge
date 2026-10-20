package com.jams.relicforge.client.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.cells.InkPool;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws a Quill's pool of ink ({@link InkPool}) from {@link CellModels#inkPool}, as {@link CellRenderer} draws the
 * cells: the ink lit by the world, its sheen at full brightness, its ripples see-through. It runs out, lies, and dries
 * back ({@link InkPool#spread}).
 */
public class InkPoolRenderer extends EntityRenderer<InkPool> {
    /** Rendering is on one thread: every pool's mesh is built into this one in turn. */
    private static final CellMesh MESH = new CellMesh();

    InkPoolRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(InkPool e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(InkPool e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float spread = e.spread(partial);
        if (spread <= 0) return;
        CellMesh m = MESH;
        m.clear();
        CellModels.inkPool(m, e.tickCount + partial, spread, e.getId());
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        Matrix4f mat = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        CellRenderer.emit(solid, m, CellMesh.TISSUE, mat, nm, light, OverlayTexture.NO_OVERLAY);
        CellRenderer.emit(solid, m, CellMesh.GLOW, mat, nm, CellRenderer.FULL, OverlayTexture.NO_OVERLAY);
        if (m.vertices(CellMesh.MEMBRANE) > 0)
            CellRenderer.emit(buffers.getBuffer(RelicRenderTypes.GLASSY), m, CellMesh.MEMBRANE, mat, nm, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
