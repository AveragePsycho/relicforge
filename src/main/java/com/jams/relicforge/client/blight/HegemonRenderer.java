package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.Rot;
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
    /**
     * The Works' block set (rf262, as the Tenders and the Works blocks): three chitin tones, so every plate has a dark
     * edge and a lit edge, and pale nacre for the arcane inlay (glyphs, rivets, the ticks on its rotors).
     */
    static final float[] T_DARK = {0x1E / 255f, 0x18 / 255f, 0x26 / 255f}, T_MID = {0x36 / 255f, 0x2C / 255f, 0x44 / 255f},
            T_LIGHT = {0x58 / 255f, 0x4C / 255f, 0x66 / 255f}, T_NACRE = {0xD6 / 255f, 0xCC / 255f, 0xB2 / 255f};
    private static final int FULL = 0xF000F0;
    /** Boxes it may draw per frame: near, mid, far. */
    static final int[] BUDGET = {3200, 1100, 220};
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

    /** Beats a conduit pulse takes to run the length of a girder (rf266: it raced at one, and popped back). */
    static final int PULSE_BEATS = 3;

    /** What's drawing now: the boxes drawn so far against the tier's budget. */
    static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int tier, light, overlay;
        final float time, beat;
        final float[] c;
        /** The beat's count and where in it (0 to 1), on the shared clock: rotors step round once a beat. */
        final float step, phase;
        /** Where a conduit pulse is on its slow run (0 to 1 over {@link #PULSE_BEATS} beats). */
        final float slow;
        /** How many copies its arms come in: its crowns, rotor ticks and glyphs follow it. */
        int sym = 6;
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
            float partial = time - (float) Math.floor(time);
            this.beat = 0.6f + 0.4f * (float) BlightClock.beat(partial); // with its blocks (rf212)
            this.phase = (float) BlightClock.phase(partial);
            // A ratchet: still for most of the beat, then a quick ease on to the next notch with the swell.
            float e = Math.min(1, phase / 0.25f);
            this.step = (BlightClock.ticks() + partial - phase * Rot.BEAT) / Rot.BEAT
                    + e * e * (3 - 2 * e);
            this.slow = (float) (((BlightClock.ticks() % (PULSE_BEATS * Rot.BEAT)) + partial) / (PULSE_BEATS * Rot.BEAT));
        }

        void box(Vector3f a, Vector3f b, float width, float[] t) {
            BlightDraw.thread(pose, vc, a, b, width, t[0], t[1], t[2], light, overlay);
            boxes++;
        }

        void prism(float r, float thick, float[] t) {
            BlightDraw.prism(pose, vc, r, thick, t[0], t[1], t[2], 1, light, overlay);
            boxes += 3;
        }

        void litPrism(float r, float thick, float bright) {
            BlightDraw.prism(pose, vc, r, thick, Math.min(1, c[0] * bright), Math.min(1, c[1] * bright), Math.min(1, c[2] * bright), 1, FULL, OverlayTexture.NO_OVERLAY);
            boxes += 3;
        }

        void litRing(float y, float r, float spin, float width, float bright) {
            BlightDraw.ring(pose, vc, y, r, spin, width, c[0] * bright, c[1] * bright, c[2] * bright, FULL, OverlayTexture.NO_OVERLAY);
            boxes += 6;
        }

        void ring(float y, float r, float spin, float width, float[] t) {
            BlightDraw.ring(pose, vc, y, r, spin, width, t[0], t[1], t[2], light, overlay);
            boxes += 6;
        }

        /** A small cube of a tone at p (rivets, knots, ticks). */
        void knot(Vector3f p, float s, float[] t) {
            if (t == T_NACRE) s *= 0.6f; // rivets: a fleck of inlay, not a block (rf267)
            pose.pushPose();
            pose.translate(p.x, p.y, p.z);
            pose.scale(s, s, s);
            BlightDraw.cube(pose, vc, t[0], t[1], t[2], 1, light, overlay);
            pose.popPose();
            boxes++;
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
        List<Posed> posed = e.pose((float) (e.level().getGameTime() + pt));
        // Its own spins and flakes on a short count: a float of the whole game time loses the partial tick and jitters.
        float time = (float) (e.level().getGameTime() % 72000L + pt);
        boolean[] alive = e.alive();
        double dist = Math.sqrt(entityRenderDispatcher.distanceToSqr(e)) - e.span() * 0.5;
        int tier = tier(e, dist);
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
        chitin.sym = g.symmetry();
        // The budget is spent once, on its chitin, and its light goes on exactly the parts drawn: the light's own count
        // moves frame to frame (pulses, flakes), and spending it again cut the last parts in and out (rf274: the flicker
        // on a big Spire's lower filaments).
        // Which parts the budget covers is worked out once per tier and set of standing parts, then kept, so nothing
        // that moves frame to frame can tip a part in and out.
        Cut cut = CUTS.get(e);
        boolean fresh = cut == null || cut.tier != tier || cut.alive != alive || cut.drawn.length != posed.size();
        boolean[] drawn = fresh ? new boolean[posed.size()] : cut.drawn;
        for (int i = 0; i < posed.size(); i++) {
            Posed p = posed.get(i);
            if (fresh) drawn[i] = alive.length > p.index() && alive[p.index()] && !chitin.over(p.part());
            if (drawn[i]) chitin(chitin, p);
        }
        if (fresh) CUTS.put(e, new Cut(tier, alive, drawn));
        Draw lit = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
        lit.sym = g.symmetry();
        for (int i = 0; i < posed.size(); i++) if (drawn[i]) lit(lit, posed.get(i));
        flare(lit, e, posed, alive, (float) (e.level().getGameTime() + pt)); // its tells count from a game tick
        pose.popPose();
        super.render(e, yaw, pt, pose, buffers, light);
    }

    /** The parts a Hegemon's budget covers at a tier, for the standing parts it was worked out from. */
    private record Cut(int tier, boolean[] alive, boolean[] drawn) {}

    private static final java.util.Map<BlightHegemon, Cut> CUTS = new java.util.WeakHashMap<>();

    /** Each Hegemon's detail tier last frame, so a player standing at a boundary doesn't flip it frame to frame. */
    private static final java.util.Map<BlightHegemon, Integer> TIERS = new java.util.WeakHashMap<>();

    /** Its detail tier at {@code dist}: near under 24, mid under 64, far beyond, with 4 blocks' grace to change back. */
    static int tier(BlightHegemon e, double dist) {
        int want = dist < 24 ? NEAR : dist < 64 ? MID : FAR;
        Integer was = TIERS.get(e);
        if (was != null && was != want) {
            double edge = Math.min(want, was) == NEAR ? 24 : 64;
            if (Math.abs(dist - edge) < 4) want = was;
        }
        TIERS.put(e, want);
        return want;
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
        chitin.sym = g.symmetry();
        for (Posed p : posed) if (!chitin.over(p.part())) chitin(chitin, p);
        Draw lit = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), MID, light, OverlayTexture.NO_OVERLAY, time, colour);
        lit.boxes = chitin.boxes;
        lit.sym = g.symmetry();
        for (Posed p : posed) if (!lit.over(p.part())) lit(lit, p);
        pose.popPose();
    }

    /**
     * One bud's subtree of its body (rf263, a Recursion's bud out on its own): at rest, fitted into a box {@code size}
     * blocks across about the pose's origin, its light on the beat.
     */
    public static void bud(HegemonGenome g, int root, PoseStack pose, MultiBufferSource buffers, int light, float time, float size) {
        List<Posed> all = com.jams.relicforge.core.blight.hegemon.HegemonPose.at(g, com.jams.relicforge.core.blight.hegemon.HegemonPose.Act.REST, 0, time);
        List<Posed> posed = new java.util.ArrayList<>();
        boolean[] in = new boolean[g.parts().size()];
        for (int i = 0; i < g.parts().size(); i++) {
            int up = g.parts().get(i).parent();
            in[i] = i == root || (up >= 0 && in[up]);
        }
        for (Posed p : all) if (p.index() < in.length && in[p.index()]) posed.add(p);
        if (posed.isEmpty()) return;
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9, minZ = 1e9, maxZ = -1e9;
        for (Posed p : posed) {
            for (V3 v : new V3[]{p.at(), p.end()}) {
                minX = Math.min(minX, v.x()); maxX = Math.max(maxX, v.x());
                minY = Math.min(minY, v.y()); maxY = Math.max(maxY, v.y());
                minZ = Math.min(minZ, v.z()); maxZ = Math.max(maxZ, v.z());
            }
        }
        double span = Math.max(0.5, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)));
        float k = (float) (size / span);
        int c = g.aspect().colour;
        float[] colour = {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
        pose.pushPose();
        pose.translate(0, size * 0.3, 0);
        pose.scale(k, k, k);
        pose.translate(-(minX + maxX) / 2, -(minY + maxY) / 2, -(minZ + maxZ) / 2);
        Draw chitin = new Draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE)), NEAR, light, OverlayTexture.NO_OVERLAY, time, colour);
        chitin.sym = g.symmetry();
        for (Posed p : posed) chitin(chitin, p);
        Draw lit = new Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), NEAR, light, OverlayTexture.NO_OVERLAY, time, colour);
        lit.boxes = chitin.boxes;
        lit.sym = g.symmetry();
        for (Posed p : posed) lit(lit, p);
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

    static Vector3f v(V3 v) {
        return new Vector3f((float) v.x(), (float) v.y(), (float) v.z());
    }

    /** Whether to draw a part's fine detail (beads, rims, spines) at this tier. */
    private static boolean detail(Draw d, HegemonPart p) {
        if (d.tier == FAR) return false;
        return d.tier == NEAR || !p.has(HegemonPart.BUDDED);
    }

    // --- chitin ----------------------------------------------------------------------------------------------

    /** Two unit vectors square to {@code dir} and each other: the faces of a bar along it (u sideways, w its top). */
    static Vector3f[] frame(Vector3f dir) {
        Vector3f u = new Vector3f(dir).cross(0, 1, 0);
        if (u.lengthSquared() < 1e-4f) u.set(1, 0, 0);
        u.normalize();
        Vector3f w = new Vector3f(u).cross(dir).normalize();
        if (w.y < 0) w.negate();
        return new Vector3f[]{u, w};
    }

    /** A small seeded number per part (0 to 1), for which glyph it bears and how its bays fall. */
    static float hash(int index, int salt) {
        int h = index * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return (h & 0xFFFF) / 65535f;
    }

    /** How many bays a girder of this length is stepped into. */
    static int bays(float len, float bay) {
        return Math.max(2, Math.round(len / bay));
    }

    /**
     * A lattice girder from a to b (rf262, the protomolecule's built ribs): a dark heart, four ribbed longerons (lit
     * edge on top, dark below), a collar at every bay and, near, X-braces down its sides; its light shows through
     * the gaps. {@code r} is its half-width.
     */
    static void girder(Draw d, Vector3f a, Vector3f b, float r, float bay, boolean fine, int index) {
        float len = a.distance(b);
        if (len < 1e-3f) return;
        Vector3f dir = new Vector3f(b).sub(a).div(len);
        Vector3f[] f = frame(dir);
        Vector3f u = f[0], w = f[1];
        d.box(a, b, r * 0.95f, T_DARK);
        float o = r * 0.78f, lw = r * 0.3f;
        for (int i = 0; i < 4; i++) {
            float su = (i & 1) == 0 ? 1 : -1, sw = i < 2 ? 1 : -1;
            Vector3f off = new Vector3f(u).mul(su * o).add(new Vector3f(w).mul(sw * o));
            d.box(new Vector3f(a).add(off), new Vector3f(b).add(off), lw, sw > 0 ? T_LIGHT : T_MID);
        }
        int n = bays(len, bay);
        Vector3f half = new Vector3f(dir).mul(Math.min(0.22f, len / n * 0.12f));
        for (int k = 0; k <= n; k++) {
            Vector3f m = new Vector3f(a).lerp(b, k / (float) n);
            boolean end = k == 0 || k == n;
            d.box(new Vector3f(m).sub(half), new Vector3f(m).add(half), r * (end ? 2.05f : 1.85f), end ? T_DARK : T_MID);
            if (fine && end) {
                // Nacre rivets on the end collars' corners.
                for (int c = 0; c < 4; c++) {
                    float su = (c & 1) == 0 ? 1 : -1, sw = c < 2 ? 1 : -1;
                    d.knot(new Vector3f(m).add(new Vector3f(u).mul(su * r * 1.03f)).add(new Vector3f(w).mul(sw * r * 1.03f)), Math.max(0.08f, r * 0.14f), T_NACRE);
                }
            }
        }
        if (!fine) return;
        // X-braces down both sides, each bay crossed the other way from the last.
        for (int k = 0; k < n; k++) {
            Vector3f p0 = new Vector3f(a).lerp(b, k / (float) n), p1 = new Vector3f(a).lerp(b, (k + 1) / (float) n);
            for (int side = -1; side <= 1; side += 2) {
                Vector3f su = new Vector3f(u).mul(side * o);
                float s0 = (k % 2 == 0) ? o : -o;
                d.box(new Vector3f(p0).add(su).add(new Vector3f(w).mul(s0)), new Vector3f(p1).add(su).add(new Vector3f(w).mul(-s0)), lw * 0.7f, T_DARK);
            }
        }
    }

    /** A glyph in nacre on a face (the pose at its middle, y out of the face): its Hive's alphabet, mirrored in its symmetry. */
    static void glyph(Draw d, float size, int index, float y) {
        int arms = Math.max(3, Math.min(7, d.sym));
        float stem = 0.35f + 0.4f * hash(index, 3), cross = hash(index, 5), w = Math.max(0.06f, size * 0.09f);
        boolean ring = hash(index, 7) > 0.5f;
        for (int i = 0; i < arms; i++) {
            double ang = i * 2 * Math.PI / arms + hash(index, 9);
            float cx = (float) Math.cos(ang), cz = (float) Math.sin(ang);
            Vector3f in = new Vector3f(cx * size * 0.18f, y, cz * size * 0.18f), out = new Vector3f(cx * size * stem, y, cz * size * stem);
            d.box(in, out, w, T_NACRE);
            if (cross > 0.35f) {
                // A tick across each arm, near its end.
                Vector3f m = new Vector3f(in).lerp(out, 0.75f), t = new Vector3f(-cz, 0, cx).mul(size * 0.1f);
                d.box(new Vector3f(m).sub(t), new Vector3f(m).add(t), w, T_NACRE);
            }
        }
        if (ring) d.ring(y, size * 0.12f, 0, w, T_NACRE);
        else d.knot(new Vector3f(0, y, 0), size * 0.16f, T_NACRE);
    }

    static void chitin(Draw d, Posed p) {
        HegemonPart part = p.part();
        if (d.tier == FAR && part.has(HegemonPart.BUDDED)) return;
        Vector3f at = v(p.at()), end = v(p.end()), axis = v(p.axis());
        float r = (float) part.radius();
        PoseStack pose = d.pose;
        boolean fine = d.tier == NEAR && !part.has(HegemonPart.BUDDED);
        int idx = p.index();
        switch (part.kind()) {
            case SPAR -> {
                if (d.tier == FAR) d.chitin(at, end, r * 1.4f);
                else girder(d, at, end, r * 0.72f, 2.4f, fine, idx);
            }
            case LOOM -> {
                if (d.tier == FAR) {
                    d.chitin(at, end, r * 1.4f);
                    return;
                }
                // Stacked hex rings round a dark heart, wide and narrow in turn, a nacre band at its head.
                float len = at.distance(end);
                d.box(at, end, r * 1.1f, T_DARK);
                int n = Math.max(3, (int) (len / 1.6f));
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                for (int k = 0; k < n; k++) {
                    pose.pushPose();
                    pose.translate(0, (k + 0.5f) * len / n, 0);
                    pose.mulPose(Axis.YP.rotation(k * 0.18f));
                    boolean wide = k % 2 == 0;
                    d.prism(r * (wide ? 0.82f : 0.68f) * (1 - 0.25f * k / n), len / n * (wide ? 0.62f : 0.9f), wide ? T_MID : T_DARK);
                    if (wide && fine) d.prism(r * 0.86f * (1 - 0.25f * k / n), len / n * 0.16f, T_LIGHT);
                    pose.popPose();
                }
                if (fine) {
                    pose.translate(0, len * 0.94f, 0);
                    d.ring(0, r * 0.62f, 0, 0.14f, T_NACRE);
                }
                pose.popPose();
            }
            case FILAMENT -> {
                if (part.has(HegemonPart.LEG) || part.has(HegemonPart.FOOT)) {
                    if (d.tier == FAR) {
                        d.chitin(at, end, r * 1.3f);
                        return;
                    }
                    girder(d, at, end, r * 0.68f, 2.8f, fine, idx);
                    if (part.has(HegemonPart.FOOT)) {
                        // A hex foot pad where it meets the ground, a dark sole under a lit-edged plate.
                        pose.pushPose();
                        pose.translate(end.x, end.y + 0.12f, end.z);
                        d.prism(r * 1.5f, 0.24f, T_DARK);
                        if (fine) {
                            pose.translate(0, 0.16f, 0);
                            d.prism(r * 1.1f, 0.14f, T_LIGHT);
                        }
                        pose.popPose();
                    }
                } else if (detail(d, part)) {
                    // Hex collars strung on its light, shrinking to a pale tip.
                    float len = at.distance(end);
                    int n = Math.max(1, (int) (len / 1.8f));
                    Vector3f dir = new Vector3f(end).sub(at).normalize();
                    for (int i = 1; i <= n; i++) {
                        float f = i / (n + 1f);
                        Vector3f m = new Vector3f(at).lerp(end, f);
                        pose.pushPose();
                        BlightDraw.orient(pose, m, dir);
                        d.prism(r * (0.85f - 0.45f * f), 0.22f, i % 2 == 0 ? T_MID : T_DARK);
                        pose.popPose();
                    }
                    d.box(new Vector3f(end).sub(new Vector3f(dir).mul(Math.min(len * 0.2f, 1.2f))), end, Math.max(0.12f, r * 0.4f), T_LIGHT);
                }
            }
            case NODE -> {
                // A hub: a hex drum with dark caps, nacre rivets round its waist.
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                if (d.tier == FAR) {
                    pose.scale(r * 1.6f, r * 1.6f, r * 1.6f);
                    BlightDraw.cube(pose, d.vc, CHITIN_R, CHITIN_G, CHITIN_B, 1, d.light, d.overlay);
                    d.boxes++;
                    pose.popPose();
                    return;
                }
                d.prism(r * 0.95f, r * 1.2f, T_MID);
                d.prism(r * 0.7f, r * 1.6f, T_DARK);
                if (fine) {
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3 + Math.PI / 6;
                        d.knot(new Vector3f((float) Math.cos(a) * r * 0.85f, 0, (float) Math.sin(a) * r * 0.85f), Math.max(0.1f, r * 0.16f), T_NACRE);
                    }
                }
                pose.popPose();
            }
            case PLATE -> {
                // Stepped like the Works' plating: a mid frame, a light lip, a dark panel proud of both faces; the big
                // ones stamped with a glyph, nacre rivets at their corners.
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                float t = 0.3f + r * 0.06f;
                d.prism(r, t, T_MID);
                if (d.tier != FAR) {
                    d.prism(r * 0.86f, t + 0.08f, T_LIGHT);
                    d.prism(r * 0.7f, t + 0.18f, T_DARK);
                }
                if (fine) {
                    for (int i = 0; i < 6; i++) {
                        double a = i * Math.PI / 3 + Math.PI / 6;
                        float x = (float) Math.cos(a) * r * 0.93f, z = (float) Math.sin(a) * r * 0.93f;
                        d.knot(new Vector3f(x, t * 0.5f, z), Math.max(0.1f, r * 0.07f), T_NACRE);
                        d.knot(new Vector3f(x, -t * 0.5f, z), Math.max(0.1f, r * 0.07f), T_NACRE);
                    }
                    if (r >= 1.4f) {
                        pose.mulPose(Axis.YP.rotation((float) (Math.PI / 6)));
                        glyph(d, r * 0.62f, idx, t * 0.5f + 0.1f);
                        glyph(d, r * 0.62f, idx, -t * 0.5f - 0.1f);
                    }
                }
                pose.popPose();
            }
            case CORE -> {
                // A hex frame round its light (light rings over and under, mid ribs), and outside it a rotor: a dark
                // ring with nacre ticks in its symmetry that steps round a notch on every beat.
                if (d.tier == FAR) return;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.pushPose();
                pose.mulPose(Axis.YP.rotation(d.time * 0.01f));
                float h = r * 1.05f, hr = r * 1.35f, w = Math.max(0.12f, r * 0.14f);
                for (int s = -1; s <= 1; s += 2) d.ring(s * h, hr, 0, w, T_LIGHT);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = (float) Math.cos(a) * hr, z = (float) Math.sin(a) * hr;
                    d.box(new Vector3f(x, -h, z), new Vector3f(x * 1.12f, 0, z * 1.12f), w, T_MID);
                    d.box(new Vector3f(x * 1.12f, 0, z * 1.12f), new Vector3f(x, h, z), w, T_MID);
                }
                pose.popPose();
                if (!part.has(HegemonPart.BUDDED)) {
                    int ticks = Math.max(3, Math.min(8, d.sym));
                    float notch = (float) (2 * Math.PI / ticks / 2);
                    float rr = r * 1.95f, rw = Math.max(0.16f, r * 0.16f);
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotation(d.step * notch));
                    d.ring(0, rr, 0, rw, T_DARK);
                    if (fine) {
                        for (int i = 0; i < ticks; i++) {
                            double a = i * 2 * Math.PI / ticks;
                            // A tick: a short radial bar set across the ring (rf267: big flat nacre cubes here read as
                            // untextured boxes).
                            float cx = (float) Math.cos(a), cz = (float) Math.sin(a);
                            d.box(new Vector3f(cx * rr * 0.86f, 0, cz * rr * 0.86f), new Vector3f(cx * rr * 1.08f, 0, cz * rr * 1.08f), rw * 1.15f, T_LIGHT);
                        }
                    }
                    pose.popPose();
                    if (fine) {
                        // A second, tilted rotor turning the other way: the core reads as a machine, not an eye.
                        pose.pushPose();
                        pose.mulPose(Axis.XP.rotation(1.05f));
                        pose.mulPose(Axis.YP.rotation(-d.step * notch));
                        d.ring(0, rr * 0.82f, 0, rw * 0.8f, T_MID);
                        pose.popPose();
                    }
                }
                pose.popPose();
            }
            case CAGE -> {
                if (!detail(d, part)) return;
                float cr = (float) part.size(), bw = Math.max(0.15f, cr * 0.06f);
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = (float) Math.cos(a) * cr, z = (float) Math.sin(a) * cr;
                    d.box(new Vector3f(x * 0.7f, -cr * 0.85f, z * 0.7f), new Vector3f(x, 0, z), bw, T_MID);
                    d.box(new Vector3f(x, 0, z), new Vector3f(x * 0.7f, cr * 0.85f, z * 0.7f), bw, T_MID);
                    if (fine) {
                        // Nacre knots where its bars meet: the geodesic's vertices.
                        d.knot(new Vector3f(x, 0, z), bw * 1.35f, T_LIGHT);
                        d.knot(new Vector3f(x * 0.7f, cr * 0.85f, z * 0.7f), bw * 1.4f, T_LIGHT);
                        d.knot(new Vector3f(x * 0.7f, -cr * 0.85f, z * 0.7f), bw * 1.4f, T_LIGHT);
                    }
                }
                pose.popPose();
            }
            case CROWN -> {
                if (!detail(d, part)) return;
                // Spines in its symmetry, long and short in turn: a mid shaft tapering to a light tip, on a dark collar.
                float len = (float) part.size() * 1.6f;
                int n = Math.max(6, Math.min(12, d.sym * 2));
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                d.ring(0, len * 0.22f, 0, Math.max(0.12f, len * 0.07f), T_DARK);
                for (int i = 0; i < n; i++) {
                    double a = i * 2 * Math.PI / n;
                    float l = i % 2 == 0 ? len : len * 0.6f;
                    float cx = (float) Math.cos(a), cz = (float) Math.sin(a);
                    Vector3f base = new Vector3f(cx * 0.3f, 0, cz * 0.3f), tip = new Vector3f(cx * l * 0.8f, l * 0.7f, cz * l * 0.8f);
                    Vector3f mid = new Vector3f(base).lerp(tip, 0.55f);
                    float sw = Math.max(0.1f, len * 0.08f);
                    d.box(base, mid, sw * 1.25f, T_MID);
                    d.box(mid, new Vector3f(tip).mul(0.92f), sw * 0.7f, T_LIGHT);
                }
                pose.popPose();
            }
            case BUD -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                d.ring(0, r * 1.2f, d.time * 0.04f, Math.max(0.1f, r * 0.15f), T_MID);
                if (fine) d.ring(0, r * 1.38f, -d.step * 0.5f, Math.max(0.06f, r * 0.06f), T_NACRE);
                pose.popPose();
            }
        }
    }

    // --- light -----------------------------------------------------------------------------------------------

    /**
     * Its light along a girder: a heart showing through the gaps, a lit seam round every collar, and a pulse running
     * down it toward its core on the beat (the Works' conduits).
     */
    static void litGirder(Draw d, Vector3f a, Vector3f b, float r, float bay, boolean fine, boolean grille) {
        float len = a.distance(b);
        if (len < 1e-3f) return;
        Vector3f dir = new Vector3f(b).sub(a).div(len);
        d.lit(a, b, r * 0.5f, 0.55f * d.beat);
        int n = bays(len, bay);
        Vector3f half = new Vector3f(dir).mul(0.05f);
        for (int k = 1; k < n; k++) {
            Vector3f m = new Vector3f(a).lerp(b, k / (float) n);
            d.lit(new Vector3f(m).sub(half), new Vector3f(m).add(half), r * 1.85f + 0.2f, d.beat); // well proud of its collar, or they fight
        }
        if (!fine) return;
        // The pulse: from its far end to its root, slowly, fading in and out at the ends so it never pops back.
        Vector3f m = new Vector3f(b).lerp(a, d.slow);
        Vector3f pl = new Vector3f(dir).mul(Math.min(0.6f, len * 0.08f));
        d.lit(new Vector3f(m).sub(pl), new Vector3f(m).add(pl), r * 0.75f, (1.2f + 0.6f * d.beat) * (float) Math.sin(Math.PI * d.slow));
        if (grille && n >= 3) {
            // A grille in its middle bay's top face: slats that breathe light on the beat.
            Vector3f[] f = frame(dir);
            Vector3f w = new Vector3f(f[1]).mul(r * 0.82f), u = new Vector3f(f[0]).mul(r * 0.6f);
            int k = n / 2;
            for (int s = 0; s < 3; s++) {
                Vector3f c = new Vector3f(a).lerp(b, (k + 0.25f + s * 0.25f) / n).add(w);
                d.lit(new Vector3f(c).sub(u), new Vector3f(c).add(u), 0.09f, 0.4f + 1.1f * d.beat);
            }
        }
    }

    static void lit(Draw d, Posed p) {
        HegemonPart part = p.part();
        if (d.tier == FAR && part.has(HegemonPart.BUDDED)) return;
        Vector3f at = v(p.at()), end = v(p.end()), axis = v(p.axis());
        float r = (float) part.radius();
        PoseStack pose = d.pose;
        boolean fine = d.tier == NEAR && !part.has(HegemonPart.BUDDED);
        switch (part.kind()) {
            case SPAR -> {
                if (d.tier == FAR) {
                    farSeams(d, at, end, r, 2.2f);
                    return;
                }
                litGirder(d, at, end, r * 0.72f, 2.4f, fine, part.depth() <= 1);
            }
            case LOOM -> {
                if (d.tier == FAR) {
                    farSeams(d, at, end, r, 3f);
                    return;
                }
                // A lit spiral running up the outside of its rings, turning a notch on each beat.
                float len = at.distance(end);
                int turns = 3, seg = fine ? 14 : 7;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                float rr = r * 1.05f; // clear of the rings' corners, which it cut through as it turned
                Vector3f last = null;
                for (int i = 0; i <= turns * seg; i++) {
                    float f = i / (float) (turns * seg);
                    double ang = f * turns * 2 * Math.PI + d.step * 0.25;
                    float rad = rr * (1 - 0.25f * f);
                    Vector3f q = new Vector3f((float) Math.cos(ang) * rad, f * len, (float) Math.sin(ang) * rad);
                    if (last != null) d.lit(last, q, 0.11f, d.beat);
                    last = q;
                }
                // Its head: a lit cap.
                pose.translate(0, len, 0);
                d.litPrism(r * 0.45f, 0.3f, 1.2f * d.beat);
                pose.popPose();
            }
            case FILAMENT -> {
                if (part.has(HegemonPart.LEG) || part.has(HegemonPart.FOOT)) {
                    if (d.tier == FAR) {
                        Vector3f m = new Vector3f(at).lerp(end, 0.5f), dir = new Vector3f(end).sub(at).normalize().mul(0.1f);
                        d.lit(new Vector3f(m).sub(dir), new Vector3f(m).add(dir), r * 1.3f + 0.12f, d.beat);
                        return;
                    }
                    litGirder(d, at, end, r * 0.68f, 2.8f, fine, false);
                    // The joint (knee or hip): a lit knot.
                    Vector3f dir = new Vector3f(end).sub(at).normalize().mul(0.14f);
                    d.lit(new Vector3f(at).sub(dir), new Vector3f(at).add(dir), r * 1.55f, 1);
                    if (part.has(HegemonPart.FOOT) && fine) {
                        pose.pushPose();
                        pose.translate(end.x, end.y + 0.12f, end.z);
                        d.litRing(0.16f, r * 1.42f, (float) (Math.PI / 6), 0.08f, d.beat);
                        pose.popPose();
                    }
                } else if (fine || (d.tier == MID && !part.has(HegemonPart.BUDDED))) {
                    // A steady rod of light through its collars, tapering to its tip in a few still steps. (It was three
                    // thin strands wound round each other: at any distance they shimmered into bands racing along it,
                    // rf267.)
                    int seg = fine ? 4 : 2;
                    float rad = Math.max(0.1f, r * 0.5f);
                    for (int i = 0; i < seg; i++) {
                        Vector3f a0 = new Vector3f(at).lerp(end, i / (float) seg), a1 = new Vector3f(at).lerp(end, (i + 1) / (float) seg);
                        d.lit(a0, a1, rad * (1 - 0.6f * i / seg), d.beat);
                    }
                } else {
                    d.lit(at, end, Math.max(0.1f, r * 0.35f), d.beat);
                }
            }
            case NODE -> {
                if (!detail(d, part)) return;
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                d.litRing(0, r * 1.0f, -d.step * 0.5f, 0.09f, d.beat);
                pose.popPose();
            }
            case PLATE -> {
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                float t = 0.3f + r * 0.06f;
                // Its lit edge (rim), and the seam round its dark panel on each face.
                d.litRing(0, r * 1.02f, (float) (Math.PI / 6), Math.max(0.08f, t * 0.5f), d.beat);
                if (detail(d, part)) {
                    for (int s = -1; s <= 1; s += 2) d.litRing(s * (t * 0.5f + 0.1f), r * 0.71f, (float) (Math.PI / 6), 0.07f, 1);
                }
                pose.popPose();
            }
            case CORE -> {
                // A faceted crystal: a hex prism with smaller ones stepped above and below, turning slowly.
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                pose.mulPose(Axis.YP.rotation(d.time * 0.03f));
                float s = r * d.beat;
                if (d.tier == FAR) {
                    pose.mulPose(Axis.XP.rotation(0.6f));
                    pose.scale(s * 1.3f, s * 1.3f, s * 1.3f);
                    BlightDraw.cube(pose, d.vc, Mth.lerp(0.35f, d.c[0], 1), Mth.lerp(0.35f, d.c[1], 1), Mth.lerp(0.35f, d.c[2], 1), 1, FULL, OverlayTexture.NO_OVERLAY);
                    d.boxes++;
                } else {
                    float wr = 0.35f;
                    BlightDraw.prism(pose, d.vc, s * 0.78f, s * 0.9f, Mth.lerp(wr, d.c[0], 1), Mth.lerp(wr, d.c[1], 1), Mth.lerp(wr, d.c[2], 1), 1, FULL, OverlayTexture.NO_OVERLAY);
                    for (int k = -1; k <= 1; k += 2) {
                        pose.pushPose();
                        pose.translate(0, k * s * 0.62f, 0);
                        pose.mulPose(Axis.YP.rotation((float) (Math.PI / 6)));
                        d.litPrism(s * 0.52f, s * 0.36f, 1.15f);
                        pose.translate(0, k * s * 0.3f, 0);
                        pose.mulPose(Axis.YP.rotation((float) (Math.PI / 6)));
                        d.litPrism(s * 0.26f, s * 0.26f, 1.3f);
                        pose.popPose();
                    }
                    d.boxes += 3;
                }
                pose.popPose();
                if (detail(d, part)) {
                    pose.pushPose();
                    BlightDraw.orient(pose, at, axis);
                    d.litRing(0, r * 1.6f, d.time * 0.05f, Math.max(0.08f, r * 0.06f), 1);
                    if (fine) flakes(d, r, p.index());
                    pose.popPose();
                }
            }
            case CAGE -> {
                if (!detail(d, part)) return;
                float cr = (float) part.size();
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                d.litRing(0, cr * 1.01f, 0, Math.max(0.1f, cr * 0.05f), d.beat);
                d.litRing(cr * 0.85f, cr * 0.7f, 0, 0.08f, 1);
                d.litRing(-cr * 0.85f, cr * 0.7f, 0, 0.08f, 1);
                pose.popPose();
            }
            case CROWN -> {
                if (!detail(d, part)) return;
                float len = (float) part.size() * 1.6f;
                int n = Math.max(6, Math.min(12, d.sym * 2));
                pose.pushPose();
                BlightDraw.orient(pose, at, axis);
                // A lit tip on each long spine.
                for (int i = 0; i < n; i += 2) {
                    double a = i * 2 * Math.PI / n;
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
                if (d.tier == FAR) {
                    pose.scale(s, s, s);
                    BlightDraw.cube(pose, d.vc, d.c[0], d.c[1], d.c[2], 1, FULL, OverlayTexture.NO_OVERLAY);
                    d.boxes++;
                } else {
                    d.litPrism(s * 0.6f, s * 0.75f, 1);
                }
                pose.popPose();
            }
        }
    }

    /** Far away: a couple of lit bands round a long part, as before rf262. */
    private static void farSeams(Draw d, Vector3f at, Vector3f end, float r, float gap) {
        float len = at.distance(end);
        int n = Math.min(2, Math.max(1, (int) (len / gap)));
        Vector3f dir = new Vector3f(end).sub(at).normalize();
        for (int i = 1; i <= n; i++) {
            Vector3f m = new Vector3f(at).lerp(end, i / (n + 1f));
            Vector3f half = new Vector3f(dir).mul(0.09f);
            d.lit(new Vector3f(m).sub(half), new Vector3f(m).add(half), r * 1.4f + 0.24f, d.beat);
        }
    }

    /**
     * Hex flakes coming off a core and falling upward (the identity doc's flakes): a few, each rising and shrinking
     * over a beat or two, placed from the core's index so they don't flicker.
     */
    private static void flakes(Draw d, float r, int index) {
        for (int i = 0; i < 5; i++) {
            float life = ((d.time / (Rot.BEAT * 1.5f)) + hash(index, 20 + i)) % 1f;
            double a = hash(index, 40 + i) * 2 * Math.PI;
            float out = r * (1.1f + 0.9f * hash(index, 60 + i));
            Vector3f q = new Vector3f((float) Math.cos(a) * out, r * 0.4f + life * r * 5f, (float) Math.sin(a) * out);
            float s = Math.max(0.04f, 0.22f * (1 - life));
            d.lit(new Vector3f(q).sub(0, s * 0.5f, 0), new Vector3f(q).add(0, s * 0.5f, 0), s * 1.6f, 0.9f * (1 - life));
        }
    }
}
