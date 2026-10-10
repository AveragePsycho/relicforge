package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.blight.hegemon.HegemonPose.Posed;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.entity.BlightHegemon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws a Hegemon from its pose (part 3, step 2): every part where {@link BlightHegemon#pose} puts it, the same pose
 * its hitboxes come from. Black chitin (spars as ribbed bars, plates as hex slabs, nodes, cages, crowns of spines)
 * with its Hive's light in a second pass: seams banding its spars and looms, rims round its plates, its cores
 * beating, its filaments of light beaded with chitin.
 *
 * <p>LOD (as rf184): within 24 blocks of its reach everything, to 64 its buds' small copies plain, past that its
 * cores, spars and plates only; and a budget of boxes per tier ({@link #BUDGET}) that cuts its deepest parts first
 * (never its trunk: depth 0 and 1).
 */
public class HegemonRenderer extends EntityRenderer<BlightHegemon> {
    private static final float CHITIN_R = 0x2A / 255f, CHITIN_G = 0x1F / 255f, CHITIN_B = 0x38 / 255f;
    private static final int FULL = 0xF000F0;
    /** Boxes it may draw per frame: near, mid, far. */
    static final int[] BUDGET = {2000, 800, 200};
    static final int NEAR = 0, MID = 1, FAR = 2;

    public HegemonRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(BlightHegemon e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public boolean shouldRender(BlightHegemon e, Frustum frustum, double x, double y, double z) {
        return e.genome() != null && frustum.isVisible(e.getBoundingBoxForCulling());
    }

    /** What's drawing now: the boxes drawn so far against the tier's budget. */
    static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int tier, light, overlay;
        final float time, beat;
        final float[] c;
        int boxes;

        Draw(PoseStack pose, VertexConsumer vc, int tier, int light, int overlay, float time, float[] c) {
            this.pose = pose;
            this.vc = vc;
            this.tier = tier;
            this.light = light;
            this.overlay = overlay;
            this.time = time;
            this.c = c;
            // Everything of it beats as one, on the Hive's slow count.
            this.beat = 0.6f + 0.4f * (float) BlightClock.beat(time - (float) Math.floor(time)); // with its blocks (rf212)
        }

        boolean over(HegemonPart p) {
            return boxes >= BUDGET[tier] && p.depth() > 1;
        }

        void chitin(Vector3f a, Vector3f b, float width) {
            BlightDraw.thread(pose, vc, a, b, width, CHITIN_R, CHITIN_G, CHITIN_B, light, overlay);
            boxes++;
        }

        void lit(Vector3f a, Vector3f b, float width, float bright) {
            BlightDraw.thread(pose, vc, a, b, width, c[0] * bright, c[1] * bright, c[2] * bright, FULL, OverlayTexture.NO_OVERLAY);
            boxes++;
        }
    }

    @Override
    public void render(BlightHegemon e, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        HegemonGenome g = e.genome();
        if (g == null) return;
        float time = (float) (e.level().getGameTime() + pt);
        List<Posed> posed = e.pose(time);
        boolean[] alive = e.alive();
        double dist = Math.sqrt(entityRenderDispatcher.distanceToSqr(e)) - e.span() * 0.5;
        int tier = dist < 24 ? NEAR : dist < 64 ? MID : FAR;
        int c = e.aspect().colour;
        float[] colour = {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        if (e.deathTime > 0) {
            // Coming apart: it sinks and shrinks to nothing about its middle.
            float f = Math.min(1, (e.deathTime + pt) / 20f);
            pose.scale(1 - f * 0.9f, 1 - f * 0.9f, 1 - f * 0.9f);
        }
        if (e.act() == BlightHegemon.BLUEPRINT) {
            // Its next form, shown as a lit wireframe where it will stand, flickering.
            Draw ghost = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
            float flicker = 0.55f + 0.45f * Mth.sin(time * 0.9f);
            for (Posed p : posed) if (!ghost.over(p.part())) ghost(ghost, p, flicker);
            pose.popPose();
            super.render(e, yaw, pt, pose, buffers, light);
            return;
        }
        // One buffer at a time: asking for the next one may close the last.
        Draw chitin = new Draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
        for (Posed p : posed) if (alive.length > p.index() && alive[p.index()] && !chitin.over(p.part())) chitin(chitin, p);
        Draw lit = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
        lit.boxes = chitin.boxes;
        for (Posed p : posed) if (alive.length > p.index() && alive[p.index()] && !lit.over(p.part())) lit(lit, p);
        flare(lit, e, posed, alive, time);
        pose.popPose();
        super.render(e, yaw, pt, pose, buffers, light);
    }

    /**
     * A Hegemon at desk size (rf230, the Model trophy): at rest, fitted into a box {@code size} blocks across with its
     * lowest point at the pose's origin, every part whole, its light pulsing on the beat.
     */
    public static void model(HegemonGenome g, PoseStack pose, MultiBufferSource buffers, int light, float time, float size) {
        List<Posed> posed = com.jams.relicforge.core.blight.hegemon.HegemonPose.at(g, com.jams.relicforge.core.blight.hegemon.HegemonPose.Act.REST, 0, time);
        if (posed.isEmpty()) return;
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9, minZ = 1e9, maxZ = -1e9;
        for (Posed p : posed) {
            for (V3 v : new V3[]{p.at(), p.end()}) {
                minX = Math.min(minX, v.x()); maxX = Math.max(maxX, v.x());
                minY = Math.min(minY, v.y()); maxY = Math.max(maxY, v.y());
                minZ = Math.min(minZ, v.z()); maxZ = Math.max(maxZ, v.z());
            }
        }
        double span = Math.max(1e-3, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)));
        float k = (float) (size / span);
        int c = g.aspect().colour;
        float[] colour = {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
        pose.pushPose();
        pose.scale(k, k, k);
        pose.translate(-(minX + maxX) / 2, -minY, -(minZ + maxZ) / 2);
        Draw chitin = new Draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE)), MID, light, OverlayTexture.NO_OVERLAY, time, colour);
        for (Posed p : posed) if (!chitin.over(p.part())) chitin(chitin, p);
        Draw lit = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), MID, light, OverlayTexture.NO_OVERLAY, time, colour);
        lit.boxes = chitin.boxes;
        for (Posed p : posed) if (!lit.over(p.part())) lit(lit, p);
        pose.popPose();
    }

    /**
     * A move's tell on its body: the vein from the part's core out to the part lights up and thickens over the tell,
     * and the part's end gathers light.
     */
    private static void flare(Draw d, BlightHegemon e, List<Posed> posed, boolean[] alive, float time) {
        int focus = e.focus();
        if (focus < 0 || focus >= posed.size() || focus >= alive.length || !alive[focus]) return;
        int tell = Hegemon.tell(e.strain());
        float t = time - e.focusTick();
        if (t < 0 || t > tell + 2) return;
        float f = Math.min(1, t / tell);
        float width = 0.12f + 0.3f * f, bright = 1.2f + 0.8f * f * (0.7f + 0.3f * Mth.sin(time * 1.3f));
        HegemonGenome g = e.genome();
        int at = focus;
        while (at >= 0) {
            int up = g.parts().get(at).parent();
            Posed p = posed.get(at);
            if (up >= 0) d.lit(v(posed.get(up).at()), v(p.at()), width, bright);
            if (g.parts().get(at).kind() == Kind.CORE && at != focus) break;
            at = up;
        }
        Posed p = posed.get(focus);
        d.lit(v(p.at()), v(p.end()), width, bright);
        d.pose.pushPose();
        Vector3f end = v(p.end());
        d.pose.translate(end.x, end.y, end.z);
        float s = 0.3f + 1.1f * f;
        d.pose.scale(s, s, s);
        BlightDraw.cube(d.pose, d.vc, Mth.lerp(0.5f, d.c[0], 1), Mth.lerp(0.5f, d.c[1], 1), Mth.lerp(0.5f, d.c[2], 1), 1, FULL, OverlayTexture.NO_OVERLAY);
        d.pose.popPose();
    }

    /** A part of its next form in a Rewrite's blueprint: its outline in light. */
    static void ghost(Draw d, Posed p, float flicker) {
        HegemonPart part = p.part();
        if (d.tier != NEAR && part.has(HegemonPart.BUDDED)) return;
        Vector3f at = v(p.at()), end = v(p.end()), axis = v(p.axis());
        float r = (float) part.radius(), w = 0.07f;
        float[] c = d.c;
        switch (part.kind()) {
            case SPAR, LOOM, FILAMENT -> {
                Vector3f side = new Vector3f(axis).cross(0, 1, 0);
                if (side.lengthSquared() < 1e-4f) side.set(1, 0, 0);
                side.normalize().mul(r * 0.7f);
                d.lit(new Vector3f(at).add(side), new Vector3f(end).add(side), w, flicker);
                d.lit(new Vector3f(at).sub(side), new Vector3f(end).sub(side), w, flicker);
            }
            default -> {
                float rr = part.kind() == Kind.CAGE || part.kind() == Kind.CROWN ? (float) part.size() : r;
                d.pose.pushPose();
                BlightDraw.orient(d.pose, at, axis);
                BlightDraw.ring(d.pose, d.vc, 0, rr * (part.kind() == Kind.CORE ? 1.35f : 1.02f), 0, w, c[0] * flicker, c[1] * flicker, c[2] * flicker, FULL, OverlayTexture.NO_OVERLAY);
                if (part.kind() == Kind.CORE) {
                    BlightDraw.ring(d.pose, d.vc, r, r * 1.35f, 0, w, c[0] * flicker, c[1] * flicker, c[2] * flicker, FULL, OverlayTexture.NO_OVERLAY);
                    BlightDraw.ring(d.pose, d.vc, -r, r * 1.35f, 0, w, c[0] * flicker, c[1] * flicker, c[2] * flicker, FULL, OverlayTexture.NO_OVERLAY);
                    d.boxes += 12;
                }
                d.boxes += 6;
                d.pose.popPose();
            }
        }
    }

    private static Vector3f v(V3 v) {
        return new Vector3f((float) v.x(), (float) v.y(), (float) v.z());
    }

    /** Whether to draw a part's fine detail (beads, rims, spines) at this tier. */
    private static boolean detail(Draw d, HegemonPart p) {
        if (d.tier == FAR) return false;
        return d.tier == NEAR || !p.has(HegemonPart.BUDDED);
    }

    // --- chitin ----------------------------------------------------------------------------------------------

    static void chitin(Draw d, Posed p) {
        HegemonPart part = p.part();
        if (d.tier == FAR && part.has(HegemonPart.BUDDED)) return;
        Vector3f at = v(p.at()), end = v(p.end()), axis = v(p.axis());
        float r = (float) part.radius();
        PoseStack pose = d.pose;
        switch (part.kind()) {
            case SPAR, LOOM -> d.chitin(at, end, r * 1.4f);
            case FILAMENT -> {
                if (part.has(HegemonPart.LEG) || part.has(HegemonPart.FOOT)) {
                    d.chitin(at, end, r * 1.3f);
                } else if (detail(d, part)) {
                    // Chitin beads strung on its light.
                    float len = at.distance(end);
                    int n = Math.max(1, (int) (len / 2.2f));
                    for (int i = 1; i <= n; i++) {
                        Vector3f m = new Vector3f(at).lerp(end, i / (n + 1f));
                        Vector3f half = new Vector3f(end).sub(at).normalize().mul(0.25f * r);
                        d.chitin(new Vector3f(m).sub(half), new Vector3f(m).add(half), r * 0.9f);
                    }
                }
            }
            case NODE -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.scale(r * 1.6f, r * 1.6f, r * 1.6f);
                BlightDraw.cube(pose, d.vc, CHITIN_R, CHITIN_G, CHITIN_B, 1, d.light, d.overlay);
                d.boxes++;
                pose.popPose();
            }
            case PLATE -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                BlightDraw.prism(pose, d.vc, r, 0.3f + r * 0.06f, CHITIN_R, CHITIN_G, CHITIN_B, 1, d.light, d.overlay);
                d.boxes += 3;
                pose.popPose();
            }
            case CORE -> {
                // A hex frame of chitin round its light: a ring over and under it, six ribs between.
                if (d.tier == FAR) return;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.mulPose(Axis.YP.rotation(d.time * 0.01f));
                float h = r * 1.05f, hr = r * 1.35f, w = Math.max(0.12f, r * 0.14f);
                for (int s = -1; s <= 1; s += 2) {
                    BlightDraw.ring(pose, d.vc, s * h, hr, 0, w, CHITIN_R, CHITIN_G, CHITIN_B, d.light, d.overlay);
                    d.boxes += 6;
                }
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = (float) Math.cos(a) * hr, z = (float) Math.sin(a) * hr;
                    d.chitin(new Vector3f(x, -h, z), new Vector3f(x * 1.12f, 0, z * 1.12f), w);
                    d.chitin(new Vector3f(x * 1.12f, 0, z * 1.12f), new Vector3f(x, h, z), w);
                }
                pose.popPose();
            }
            case CAGE -> {
                if (!detail(d, part)) return;
                float cr = (float) part.size();
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = (float) Math.cos(a) * cr, z = (float) Math.sin(a) * cr;
                    d.chitin(new Vector3f(x * 0.7f, -cr * 0.85f, z * 0.7f), new Vector3f(x, 0, z), Math.max(0.15f, cr * 0.06f));
                    d.chitin(new Vector3f(x, 0, z), new Vector3f(x * 0.7f, cr * 0.85f, z * 0.7f), Math.max(0.15f, cr * 0.06f));
                }
                pose.popPose();
            }
            case CROWN -> {
                if (!detail(d, part)) return;
                float len = (float) part.size() * 1.6f;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float l = i % 2 == 0 ? len : len * 0.6f;
                    float cx = (float) Math.cos(a), cz = (float) Math.sin(a);
                    d.chitin(new Vector3f(cx * 0.3f, 0, cz * 0.3f), new Vector3f(cx * l * 0.8f, l * 0.7f, cz * l * 0.8f), Math.max(0.1f, len * 0.08f));
                }
                pose.popPose();
            }
            case BUD -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                BlightDraw.ring(pose, d.vc, 0, r * 1.2f, d.time * 0.04f, Math.max(0.1f, r * 0.15f), CHITIN_R, CHITIN_G, CHITIN_B, d.light, d.overlay);
                d.boxes += 6;
                pose.popPose();
            }
        }
    }

    // --- light -----------------------------------------------------------------------------------------------

    static void lit(Draw d, Posed p) {
        HegemonPart part = p.part();
        if (d.tier == FAR && part.has(HegemonPart.BUDDED)) return;
        Vector3f at = v(p.at()), end = v(p.end()), axis = v(p.axis());
        float r = (float) part.radius();
        PoseStack pose = d.pose;
        switch (part.kind()) {
            case SPAR, LOOM -> {
                // Seams: lit bands round it, a little proud of the chitin, every couple of blocks.
                float len = at.distance(end);
                float gap = part.kind() == Kind.LOOM ? 3f : 2.2f;
                int n = Math.max(1, (int) (len / gap));
                if (d.tier == FAR) n = Math.min(n, 2);
                Vector3f dir = new Vector3f(end).sub(at).normalize();
                for (int i = 1; i <= n; i++) {
                    Vector3f m = new Vector3f(at).lerp(end, i / (n + 1f));
                    Vector3f half = new Vector3f(dir).mul(0.09f);
                    d.lit(new Vector3f(m).sub(half), new Vector3f(m).add(half), r * 1.4f + 0.12f, d.beat);
                }
            }
            case FILAMENT -> {
                if (part.has(HegemonPart.LEG) || part.has(HegemonPart.FOOT)) {
                    Vector3f m = new Vector3f(at).lerp(end, 0.5f), dir = new Vector3f(end).sub(at).normalize().mul(0.1f);
                    d.lit(new Vector3f(m).sub(dir), new Vector3f(m).add(dir), r * 1.3f + 0.12f, d.beat);
                    // The joint (knee or foot): a lit knot.
                    d.lit(new Vector3f(at).sub(dir), new Vector3f(at).add(dir), r * 1.6f, 1);
                } else {
                    d.lit(at, end, Math.max(0.1f, r * 0.35f), d.beat);
                }
            }
            case NODE -> {
                if (!detail(d, part)) return;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                BlightDraw.ring(pose, d.vc, 0, r * 1.25f, -d.time * 0.03f, 0.08f, d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                d.boxes += 6;
                pose.popPose();
            }
            case PLATE -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                float t = 0.3f + r * 0.06f;
                // Its rim, and (self-similar) a ring at half its size on each face.
                BlightDraw.ring(pose, d.vc, 0, r * 1.02f, (float) (Math.PI / 6), Math.max(0.08f, t * 0.5f), d.c[0] * d.beat, d.c[1] * d.beat, d.c[2] * d.beat, FULL, OverlayTexture.NO_OVERLAY);
                d.boxes += 6;
                if (detail(d, part)) {
                    for (int s = -1; s <= 1; s += 2) {
                        BlightDraw.ring(pose, d.vc, s * (t * 0.5f + 0.02f), r * 0.5f, (float) (Math.PI / 6), 0.07f, d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                        d.boxes += 6;
                    }
                }
                pose.popPose();
            }
            case CORE -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.mulPose(Axis.YP.rotation(d.time * 0.03f));
                pose.mulPose(Axis.XP.rotation(0.6f));
                float s = r * 1.3f * d.beat;
                pose.scale(s, s, s);
                BlightDraw.cube(pose, d.vc, Mth.lerp(0.35f, d.c[0], 1), Mth.lerp(0.35f, d.c[1], 1), Mth.lerp(0.35f, d.c[2], 1), 1, FULL, OverlayTexture.NO_OVERLAY);
                d.boxes++;
                pose.popPose();
                if (detail(d, part)) {
                    pose.pushPose();
                    BlightDraw.orient(pose, at, axis);
                    BlightDraw.ring(pose, d.vc, 0, r * 1.6f, d.time * 0.05f, Math.max(0.08f, r * 0.06f), d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                    d.boxes += 6;
                    pose.popPose();
                }
            }
            case CAGE -> {
                if (!detail(d, part)) return;
                float cr = (float) part.size();
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                BlightDraw.ring(pose, d.vc, 0, cr * 1.01f, 0, Math.max(0.1f, cr * 0.05f), d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                BlightDraw.ring(pose, d.vc, cr * 0.85f, cr * 0.7f, 0, 0.08f, d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                BlightDraw.ring(pose, d.vc, -cr * 0.85f, cr * 0.7f, 0, 0.08f, d.c[0], d.c[1], d.c[2], FULL, OverlayTexture.NO_OVERLAY);
                d.boxes += 18;
                pose.popPose();
            }
            case CROWN -> {
                if (!detail(d, part)) return;
                float len = (float) part.size() * 1.6f;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                // A lit tip on each long spine.
                for (int i = 0; i < 8; i += 2) {
                    double a = i * Math.PI / 4;
                    float cx = (float) Math.cos(a), cz = (float) Math.sin(a);
                    Vector3f tip = new Vector3f(cx * len * 0.8f, len * 0.7f, cz * len * 0.8f);
                    d.lit(new Vector3f(tip).mul(0.9f), new Vector3f(tip).mul(1.05f), Math.max(0.14f, len * 0.1f), 1);
                }
                pose.popPose();
            }
            case BUD -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.mulPose(Axis.YP.rotation(-d.time * 0.05f));
                float s = r * 0.9f * d.beat;
                pose.scale(s, s, s);
                BlightDraw.cube(pose, d.vc, d.c[0], d.c[1], d.c[2], 1, FULL, OverlayTexture.NO_OVERLAY);
                d.boxes++;
                pose.popPose();
            }
        }
    }
}
