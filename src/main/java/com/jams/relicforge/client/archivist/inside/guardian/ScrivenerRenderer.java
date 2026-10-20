package com.jams.relicforge.client.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.guardian.Scrivener;
import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;
import com.jams.relicforge.client.archivist.inside.heart.HeartRenderers;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.guardian.ScrivenerMoves;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The Scrivener drawn from {@link GuardianModels} (the same meshes as the offline sheets, tools/inside_preview/guardians.sh):
 * the hand from its anchor, turned as the entity is, its pose driven by its synced move; its inkwell where it stands
 * (beside the guarded inkwell), filling with Font as it's poured into; and the lines it has written on the floor, a wall
 * of ink standing up out of every other one.
 */
public class ScrivenerRenderer extends EntityRenderer<Scrivener> {
    private static final CellMesh MESH = new CellMesh();

    public ScrivenerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 1.6f;
    }

    @Override
    public ResourceLocation getTextureLocation(Scrivener e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(Scrivener e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        CellMesh m = MESH;
        float t = e.tickCount + partial;
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        double ex = Mth.lerp(partial, e.xo, e.getX()), ey = Mth.lerp(partial, e.yo, e.getY()), ez = Mth.lerp(partial, e.zo, e.getZ());
        float choke = e.choke(partial);

        // the hand
        m.clear();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        GuardianModels.scrivener(m, t, e.write(partial), e.dip(partial), e.erase(partial), choke, 7);
        HeartRenderers.draw(m, pose, buffers, light, overlay);
        pose.popPose();

        // its inkwell, beside the guarded one
        BlockPos desk = e.desk();
        if (desk != null) {
            m.clear();
            pose.pushPose();
            pose.translate(desk.getX() + 0.5 - ex, ScriptoriumPlan.STAND - ey, desk.getZ() + 0.5 - ez);
            pose.mulPose(Axis.YP.rotationDegrees(-e.deskYaw()));
            float well = Math.max(e.pouredShare() * 0.35f, Math.min(1, choke * 2));
            GuardianModels.inkwell(m, t, well, 7);
            HeartRenderers.draw(m, pose, buffers, light, 0);
            pose.popPose();
        }

        // the lines on the floor (relative to it, so the floats stay fine far round the ring)
        var lines = e.lines();
        if (!lines.isEmpty()) {
            m.clear();
            double now = e.level().getGameTime() + partial;
            for (double[] l : lines) {
                boolean live = l[7] > 0.5, wall = l[4] > 0.5;
                // the stroke being written shows only once the nib is down (not while it aims)
                if (live && e.move() != ScrivenerMoves.STROKE) continue;
                float drawn = live ? (float) ScrivenerMoves.drawn(e.sinceMove(partial)) : 1;
                float up = 0;
                if (!live) {
                    double left = l[6] - now;
                    if (wall) up = (float) Math.min(ScrivenerMoves.clamp01((now - l[5]) / 10), ScrivenerMoves.clamp01(left / 15));
                    else drawn = (float) ScrivenerMoves.clamp01(left / 20);
                }
                if (drawn <= 0) continue;
                int seed = (int) (Math.floor(l[0]) * 31 + Math.floor(l[1]) * 17);
                GuardianModels.inkLine(m, t, (float) (l[0] - ex), (float) (l[1] - ez), (float) (l[2] - ex), (float) (l[3] - ez), drawn, up, seed);
            }
            pose.pushPose();
            pose.translate(0, ScriptoriumPlan.STAND - ey, 0);
            HeartRenderers.draw(m, pose, buffers, light, 0);
            pose.popPose();
        }
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
