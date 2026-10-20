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

/**
 * The Phagocyte drawn from {@link GuardianModels} (the same meshes as the offline sheets, tools/inside_preview/guardians.sh),
 * posed from its synced move: its rings turning by the ground it rolls over (and spinning up as it winds up a roll), its
 * lean while rolling, its rear, drop and squash as it slams, its iris shield sliding open, its pods reaching and dragging
 * whoever it swallows in. Dying, it sags and shrinks into the floor.
 */
public class PhagocyteRenderer extends EntityRenderer<Phagocyte> {
    private static final CellMesh MESH = new CellMesh();

    public PhagocyteRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 2.6f;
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
        float iris = e.iris(partial);
        if (e.deathTime > 0) {
            float k = Math.min(1f, (e.deathTime + partial) / 20f);
            pose.scale(1 + 0.15f * k, Math.max(0.05f, 1 - 0.85f * k), 1 + 0.15f * k);
            iris = 1;
        }
        GuardianModels.phagocyte(m, t, e.roll(partial), e.charge(partial), e.slam(partial), iris, e.swallow(partial), 7);
        HeartRenderers.draw(m, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
