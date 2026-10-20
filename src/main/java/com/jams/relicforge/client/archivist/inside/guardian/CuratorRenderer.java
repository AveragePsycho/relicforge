package com.jams.relicforge.client.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.guardian.Curator;
import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;
import com.jams.relicforge.client.archivist.inside.heart.HeartRenderers;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The Curator drawn from {@link GuardianModels} (the same meshes as the offline sheets, tools/inside_preview/guardians.sh),
 * posed from its synced move ({@link CuratorMoves}): its rail up the ladder and its lamp's look smoothed from the
 * server's, its reach eased, and the toss, reshelve and drawer inputs from how far into its move it is. The model is set
 * back {@link CuratorMoves#MODEL_Z} so its cabinet stands over its feet (where its hitbox is). Falling, its drawer springs
 * and it tips back against its shelves.
 */
public class CuratorRenderer extends EntityRenderer<Curator> {
    private static final CellMesh MESH = new CellMesh();

    public CuratorRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 1.6f;
    }

    @Override
    public ResourceLocation getTextureLocation(Curator e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(Curator e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        CellMesh m = MESH;
        m.clear();
        float t = e.tickCount + partial;
        int move = e.move();
        float age = e.sinceMove(partial);
        float toss = move == CuratorMoves.TOSS ? CuratorMoves.tossPose(age, Math.max(1, e.volley())) : 0;
        float reshelve = move == CuratorMoves.RESHELVE ? CuratorMoves.reshelvePose(age) : 0;
        float drawer = move == CuratorMoves.DRAWER ? CuratorMoves.drawerPose(age) : 0;
        float rail = Mth.clamp(e.rail(partial), 0, 1), look = Mth.clamp(e.look(partial), -1, 1), reach = e.reach(partial);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        if (e.deathTime > 0) {
            float k = Math.min(1f, (e.deathTime + partial) / 20f);
            drawer = Math.max(drawer, Math.min(1f, k * 3));
            // tipping back against its shelves, round the ladder's top
            pose.translate(0, CuratorMoves.RAIL_Y, CuratorMoves.HOOK_Z + CuratorMoves.MODEL_Z);
            pose.mulPose(Axis.XP.rotation(-0.25f * k * k));
            pose.translate(0, -CuratorMoves.RAIL_Y, -(CuratorMoves.HOOK_Z + CuratorMoves.MODEL_Z));
        }
        pose.translate(0, 0, CuratorMoves.MODEL_Z);
        GuardianModels.curator(m, t, rail, reach, reshelve, drawer, toss, look, 7);
        HeartRenderers.draw(m, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
