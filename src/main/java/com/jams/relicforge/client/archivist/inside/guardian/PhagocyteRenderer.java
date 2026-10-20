package com.jams.relicforge.client.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.guardian.Phagocyte;
import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;
import com.jams.relicforge.client.archivist.inside.heart.HeartRenderers;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The Phagocyte drawn from {@link GuardianModels} (the same meshes as the offline sheets, tools/inside_preview/guardians.sh). */
public class PhagocyteRenderer extends EntityRenderer<Phagocyte> {
    private static final CellMesh MESH = new CellMesh();

    public PhagocyteRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 1.6f;
    }

    @Override
    public ResourceLocation getTextureLocation(Phagocyte e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(Phagocyte e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        CellMesh m = MESH;
        m.clear();
        float t = e.tickCount + partial;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        GuardianModels.phagocyte(m, t, 0, 0, 0, 0, 0, 7);
        HeartRenderers.draw(m, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
