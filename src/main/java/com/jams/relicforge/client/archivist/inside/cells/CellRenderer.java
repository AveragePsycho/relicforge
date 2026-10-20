package com.jams.relicforge.client.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.cells.Cell;
import com.jams.relicforge.archivist.inside.cells.CellContent;
import com.jams.relicforge.archivist.inside.cells.Censor;
import com.jams.relicforge.archivist.inside.cells.Echo;
import com.jams.relicforge.archivist.inside.cells.Engulfer;
import com.jams.relicforge.archivist.inside.cells.Lancer;
import com.jams.relicforge.archivist.inside.cells.Marker;
import com.jams.relicforge.archivist.inside.cells.Mender;
import com.jams.relicforge.archivist.inside.cells.Quill;
import com.jams.relicforge.archivist.inside.cells.Redactor;
import com.jams.relicforge.archivist.inside.cells.Scribe;
import com.jams.relicforge.archivist.inside.cells.Swarmer;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws ring one's cells (and ring two's Echoes and Censors, ring three's Redactors and Quills) from their meshes ({@link CellModels} into a {@link CellMesh}, the same code the offline roster
 * draws with): untextured boxes, the tissue lit by the world, see-through shells sorted with the world's translucent,
 * the inlaid lattice (the Blight's blue, or gold once cleansed) at full brightness. Walkers' feet step by the distance
 * the cell has walked ({@code Cell#strode}), so they stay planted. Hurt, they flash red like any creature;
 * dying, they topple (an Echo fades out instead: its model goes see-through). One mesh is reused for every cell, frame after frame.
 */
public class CellRenderer<T extends Cell> extends EntityRenderer<T> {
    static final int FULL = 0xF000F0;

    /** Builds a cell's mesh for this frame: the cell, its age in ticks (with the partial tick), the partial tick. */
    interface Shape<T> {
        void build(CellMesh out, T cell, float age, float partial);
    }

    /** Rendering is on one thread: every cell's mesh is built into this one in turn. */
    private static final CellMesh MESH = new CellMesh();

    private final Shape<T> shape;
    /** Whether it topples dying (an Echo's model fades itself out instead). */
    private final boolean topples;
    /** How far its model is drawn below its feet (a Quill's flies at y 1.5 in its own frame, over a small box). */
    private float lift;

    CellRenderer(EntityRendererProvider.Context ctx, Shape<T> shape, float shadow) {
        this(ctx, shape, shadow, true);
    }

    CellRenderer(EntityRendererProvider.Context ctx, Shape<T> shape, float shadow, boolean topples) {
        super(ctx);
        this.shape = shape;
        this.topples = topples;
        shadowRadius = shadow;
    }

    /** Draws its model {@code y} lower than it's built. */
    CellRenderer<T> lifted(float y) {
        lift = y;
        return this;
    }

    @Override
    public ResourceLocation getTextureLocation(T e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(T e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        // hidden (ring three's quill thicket): not drawn at all
        if (e.isInvisible()) return;
        CellMesh m = MESH;
        m.clear();
        shape.build(m, e, e.tickCount + partial, partial);
        pose.pushPose();
        if (lift != 0) pose.translate(0, -lift, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        if (e.deathTime > 0 && topples) {
            float f = Mth.sqrt(Math.min(1f, (e.deathTime + partial - 1f) / 20f * 1.6f));
            pose.mulPose(Axis.ZP.rotationDegrees(f * 90f));
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        Matrix4f mat = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        // solid first (tissue lit, lattice full bright), then the see-through membranes
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        emit(solid, m, CellMesh.TISSUE, mat, nm, light, overlay);
        emit(solid, m, CellMesh.GLOW, mat, nm, FULL, overlay);
        if (m.vertices(CellMesh.MEMBRANE) > 0)
            emit(buffers.getBuffer(RelicRenderTypes.GLASSY), m, CellMesh.MEMBRANE, mat, nm, light, overlay);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    /**
     * One layer's vertices. The lattice faces straight up for the shader: the entity shader shades by normal even at full
     * light, and both of its lights reach an upward face fully, so the glow stays unshaded (as the roster draws it).
     */
    static void emit(VertexConsumer vc, CellMesh m, int layer, Matrix4f mat, Matrix3f nm, int light, int overlay) {
        float[] d = m.data(layer);
        int n = m.vertices(layer) * CellMesh.STRIDE;
        boolean glow = layer == CellMesh.GLOW;
        for (int o = 0; o < n; o += CellMesh.STRIDE) {
            vc.vertex(mat, d[o], d[o + 1], d[o + 2]).color(d[o + 6], d[o + 7], d[o + 8], d[o + 9]).uv(0.5f, 0.5f)
                    .overlayCoords(overlay).uv2(light);
            if (glow) vc.normal(nm, 0, 1, 0).endVertex();
            else vc.normal(nm, d[o + 3], d[o + 4], d[o + 5]).endVertex();
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(CellContent.ENGULFER.get(), c -> new CellRenderer<Engulfer>(c,
                    (m, e, t, p) -> CellModels.engulfer(m, e.gold(), t, e.pose(p), e.getId()), 2.2f));
            event.registerEntityRenderer(CellContent.SWARMER.get(), c -> new CellRenderer<Swarmer>(c,
                    (m, e, t, p) -> CellModels.swarmer(m, e.gold(), t, e.strode(p), e.getId()), 0.5f));
            event.registerEntityRenderer(CellContent.MARKER.get(), c -> new CellRenderer<Marker>(c,
                    (m, e, t, p) -> CellModels.marker(m, e.gold(), t, e.getId()), 0.3f));
            event.registerEntityRenderer(CellContent.LANCER.get(), c -> new CellRenderer<Lancer>(c,
                    (m, e, t, p) -> CellModels.lancer(m, e.gold(), t, e.strode(p), e.pose(p), e.getAttackAnim(p), e.getId()), 0.6f));
            event.registerEntityRenderer(CellContent.MENDER.get(), c -> new CellRenderer<Mender>(c,
                    (m, e, t, p) -> CellModels.mender(m, e.gold(), t, e.pose(p), e.getId()), 0.6f));
            event.registerEntityRenderer(CellContent.SCRIBE.get(), c -> new CellRenderer<Scribe>(c,
                    (m, e, t, p) -> CellModels.scribe(m, e.gold(), t, e.pose(p), e.getId()), 1.0f));
            event.registerEntityRenderer(CellContent.ECHO.get(), c -> new CellRenderer<Echo>(c,
                    (m, e, t, p) -> CellModels.echo(m, t, e.strode(p), Math.min(1f, e.walkAnimation.speed(p) * 1.6f), e.getAttackAnim(p),
                            e.blade(), e.deathTime > 0 ? Math.max(0f, 1f - (e.deathTime + p) / 20f) : 1f, e.getId()), 0.4f, false));
            event.registerEntityRenderer(CellContent.CENSOR.get(), c -> new CellRenderer<Censor>(c,
                    (m, e, t, p) -> CellModels.censor(m, e.gold(), t, e.isAlive() ? (float) Censor.RADIUS : 0f, e.getId()), 0f));
            event.registerEntityRenderer(CellContent.REDACTOR.get(), c -> new CellRenderer<Redactor>(c,
                    (m, e, t, p) -> CellModels.redactor(m, e.gold(), t, e.glide(p), e.pose(p), e.getId()), 1.2f));
            event.registerEntityRenderer(CellContent.QUILL.get(), c -> new CellRenderer<Quill>(c,
                    (m, e, t, p) -> CellModels.quill(m, e.gold(), t, e.pose(p), e.getId()), 0.4f).lifted(1.1f));
            event.registerEntityRenderer(CellContent.INK_POOL.get(), InkPoolRenderer::new);
        }
    }
}
