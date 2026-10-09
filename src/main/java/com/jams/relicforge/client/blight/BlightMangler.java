package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.Mangle;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.jams.relicforge.core.blight.Puppet;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Moves a blighted creature's own model parts for one frame (core.blight.Mangle's plan): limbs come away at the joint
 * and hover, the head lifts off its neck. The renderer poses the model after {@link RenderLivingEvent.Pre}, so a
 * creature that distorts has its model hidden there (every part's {@code skipDraw}); {@link BlightLayer}, first of the
 * renderer's layers, shows it again, moves the parts and draws it. Every layer after it (held items, armour, eyes)
 * then follows the moved parts. {@link RenderLivingEvent.Post} puts every part back as it was.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BlightMangler {
    private BlightMangler() {}

    /** One creature being drawn: its model's parts as they were, and the plan. */
    public static final class Active {
        final LivingEntity entity;
        final ModelAnatomy model;
        final Mangle plan;
        final float[][] saved;
        final boolean hidden;
        /** Threads to draw across the gaps opened this frame: frame index, then from and to (pixels, in that frame). */
        final List<float[]> gaps = new ArrayList<>();
        /** Hollowed: where each stilt's foot is this frame (model space, pixels), and its hip. */
        Vector3f[] stiltFeet, stiltHips;
        /** Its puppet feet (null if it walks on none), and where the renderer put it before drawing (Pre's pose). */
        final BlightRig rig;
        final Matrix4f pre;
        final long hive;

        Active(LivingEntity entity, ModelAnatomy model, Mangle plan, float[][] saved, boolean hidden, BlightRig rig, Matrix4f pre, long hive) {
            this.entity = entity;
            this.model = model;
            this.plan = plan;
            this.saved = saved;
            this.hidden = hidden;
            this.rig = rig;
            this.pre = pre;
            this.hive = hive;
        }
    }

    private record Cached(ModelAnatomy model, int stage, int strain, long seed, Mangle plan, BlightRig rig) {}

    private static final Deque<Active> ACTIVE = new ArrayDeque<>();
    private static final Int2ObjectOpenHashMap<Cached> PLANS = new Int2ObjectOpenHashMap<>();
    /** Models hidden in a Pre whose Post hasn't come yet (so a lost Post can't leave a model invisible for good). */
    private static final Set<EntityModel<?>> HIDDEN = Collections.newSetFromMap(new IdentityHashMap<>());

    /** The creature being drawn now, if it's this one and blighted. */
    public static Active current(LivingEntity e) {
        Active a = ACTIVE.peek();
        return a != null && a.entity == e ? a : null;
    }

    static void forget(int entityId) {
        PLANS.remove(entityId);
    }

    static void clear() {
        PLANS.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        ClientBlight.Look look = ClientBlight.get(e.getId());
        if (look == null || look.stage() < Strain.BLIGHTED || e.isBaby()) return;
        EntityModel<?> model = event.getRenderer().getModel();
        ModelAnatomy ma = ModelAnatomy.of(model);
        if (ma == null) return;
        if (HIDDEN.remove(model)) for (ModelPart p : ma.parts) p.skipDraw = false;
        Cached c = plan(e, ma, look);
        Mangle plan = c.plan;
        float[][] saved = new float[ma.parts.size()][];
        for (int i = 0; i < saved.length; i++) saved[i] = save(ma.parts.get(i));
        boolean hide = plan.distorts();
        if (hide) {
            for (ModelPart p : ma.parts) p.skipDraw = true;
            HIDDEN.add(model);
        }
        ACTIVE.push(new Active(e, ma, plan, saved, hide, c.rig, new Matrix4f(event.getPoseStack().last().pose()), look.hive()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPost(RenderLivingEvent.Post<?, ?> event) {
        Active a = ACTIVE.peek();
        if (a == null || a.entity != event.getEntity()) return;
        ACTIVE.pop();
        for (int i = 0; i < a.saved.length; i++) restore(a.model.parts.get(i), a.saved[i]);
        if (a.hidden) HIDDEN.remove(event.getRenderer().getModel());
    }

    private static Cached plan(LivingEntity e, ModelAnatomy ma, ClientBlight.Look look) {
        Cached c = PLANS.get(e.getId());
        if (c == null || c.model != ma || c.stage != look.stage() || c.strain != look.strain() || c.seed != look.seed()) {
            List<Mutation> muts = Mutation.roll(look.seed(), Strain.mutations(look.strain()));
            Mangle plan = Mangle.plan(ma.anatomy, look.seed(), look.stage(), muts);
            c = new Cached(ma, look.stage(), look.strain(), look.seed(), plan, BlightRig.of(ma.anatomy, plan, e));
            PLANS.put(e.getId(), c);
        }
        return c;
    }

    /**
     * Shows the model again and moves its parts (from {@link BlightLayer}, after the renderer has posed it).
     * {@code time} is in ticks, for the hovering.
     */
    static void apply(Active a, float time, Matrix4f layer, float partial) {
        List<ModelPart> parts = a.model.parts;
        if (a.hidden) for (int i = 0; i < parts.size(); i++) parts.get(i).skipDraw = a.saved[i][10] != 0;
        Anatomy an = a.model.anatomy;
        a.gaps.clear();
        Mangle plan = a.plan;
        // Hollowed: the whole creature a quarter bigger (its top-level parts, so every later layer follows).
        if (plan.grow != 1) {
            float g = (float) plan.grow, ground = (float) an.ground;
            for (int i = 0; i < parts.size(); i++) {
                if (an.parts.get(i).parent() >= 0) continue;
                ModelPart p = parts.get(i);
                p.x *= g;
                p.y = ground - (ground - p.y) * g;
                p.z *= g;
                p.xScale *= g;
                p.yScale *= g;
                p.zScale *= g;
            }
        }
        if (plan.raise != 0) {
            for (int i = 0; i < parts.size(); i++) if (an.parts.get(i).parent() < 0) parts.get(i).y -= (float) plan.raise;
        }
        for (Mangle.Explode x : plan.exploded) {
            ModelPart p = parts.get(x.part());
            int frame = an.parts.get(x.part()).parent();
            // Out from the body, said in the part's parent's frame (R^T of its rest turn).
            double[] r = frame >= 0 ? an.frames[frame].rotation() : new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            Vector3f dir = new Vector3f((float) (r[0] * x.dx() + r[3] * x.dy() + r[6] * x.dz()),
                    (float) (r[1] * x.dx() + r[4] * x.dy() + r[7] * x.dz()), (float) (r[2] * x.dx() + r[5] * x.dy() + r[8] * x.dz()));
            float dist = (float) (x.distance() * plan.grow + 0.6 * Math.sin(time * 0.06 + x.phase()));
            Vector3f move = dir.mul(dist);
            float px = p.x, py = p.y, pz = p.z;
            float spin = (float) (0.3 * Math.sin(time * 0.03 + x.phase()));
            // Limbs swing out flat (the tilt is said in the model; near enough in the parent's frame for top-level limbs).
            float tx = (float) Math.toRadians(x.tiltX()), tz = (float) Math.toRadians(x.tiltZ());
            explode(p, move, spin, tx, tz);
            for (int t : an.twins[x.part()]) explode(parts.get(t), move, spin, tx, tz);
            for (int j = 0; j < 2; j++) {
                float o = j == 0 ? -0.9f : 0.9f;
                a.gaps.add(new float[]{frame, px + o, py, pz + o, px + move.x + o, py + move.y, pz + move.z + o});
            }
        }
        // Hollowed bulk: its own cubes aren't drawn here (BlightLayer draws the husk and its cage).
        for (Mangle.Hollow h : plan.hollows) {
            parts.get(h.part()).skipDraw = true;
            for (int t : an.twins[h.part()]) parts.get(t).skipDraw = true;
        }
        // Stilts: hips on the body as it's posed now; feet where the rig has them (or at rest till it's down).
        if (!plan.stilts.isEmpty()) {
            int n = plan.stilts.size();
            a.stiltFeet = new Vector3f[n];
            a.stiltHips = new Vector3f[n];
            PoseStack ps = new PoseStack();
            BlightDraw.frame(ps, a.model, an.body);
            Matrix4f bodyFrame = ps.last().pose();
            for (int k = 0; k < n; k++) {
                Mangle.Stilt st = plan.stilts.get(k);
                Vector4f h = new Vector4f((float) st.hip()[0] / 16, (float) st.hip()[1] / 16, (float) st.hip()[2] / 16, 1).mul(bodyFrame);
                a.stiltHips[k] = new Vector3f(h.x * 16, h.y * 16, h.z * 16);
                a.stiltFeet[k] = new Vector3f((float) st.home()[0], (float) st.home()[1], (float) st.home()[2]);
            }
        }
        // Legs on strings: each planted where it last touched down (BlightRig), hanging from its foothold to the body.
        boolean[] strung = new boolean[a.plan.detached.size()];
        if (a.rig != null) {
            BlightRig.ToModel toModel = new BlightRig.ToModel(a.pre, layer, a.entity, partial);
            a.rig.scale = toModel.scale();
            a.rig.update(a.entity, a.hive);
            if (a.rig.rig.weight(partial) > 0.5) {
                for (int k = 0; k < a.rig.feet.size(); k++) {
                    Puppet.Foot foot = a.rig.feet.get(k);
                    Vector3f at = toModel.apply(a.rig.rig.foot(k, partial));
                    if (foot.stilt() >= 0) {
                        if (a.stiltFeet != null && at.isFinite()) a.stiltFeet[foot.stilt()] = at;
                    } else {
                        strung[foot.detach()] = hang(a, a.plan.detached.get(foot.detach()), at);
                    }
                }
            }
        }
        for (int k = 0; k < a.plan.detached.size(); k++) {
            if (strung[k]) continue;
            Mangle.Detach d = a.plan.detached.get(k);
            ModelPart p = parts.get(d.part());
            Quaternionf turn = new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot);
            float shift = (float) ((1 - d.keep()) * d.length() + d.bob() * Math.sin(time * 0.09 + d.phase()));
            Vector3f along = axis(d.axis(), d.sign()).rotate(turn);
            Vector3f move = new Vector3f(along).mul(shift);
            float px = p.x, py = p.y, pz = p.z;
            detach(p, d, move);
            for (int t : an.twins[d.part()]) detach(parts.get(t), d, move);
            // Three threads across the gap, spread round the joint.
            int frame = an.parts.get(d.part()).parent();
            Vector3f side1 = axis((d.axis() + 1) % 3, 1).rotate(turn), side2 = axis((d.axis() + 2) % 3, 1).rotate(turn);
            for (int j = 0; j < 3; j++) {
                double ang = j * Math.PI * 2 / 3 + d.phase();
                float ox = (float) (Math.cos(ang) * 1.1), oy = (float) (Math.sin(ang) * 1.1);
                Vector3f off = new Vector3f(side1).mul(ox).add(new Vector3f(side2).mul(oy));
                a.gaps.add(new float[]{frame, px + off.x, py + off.y, pz + off.z,
                        px + move.x + off.x, py + move.y + off.y, pz + move.z + off.z});
            }
        }
        for (Mangle.Lift l : a.plan.lifts) {
            ModelPart p = parts.get(l.part());
            int frame = an.parts.get(l.part()).parent();
            // Up in the model, said in the head's parent's frame.
            double[] r = frame >= 0 ? an.frames[frame].rotation() : new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            Vector3f up = new Vector3f((float) -r[3], (float) -r[4], (float) -r[5]); // R^T (0,-1,0)
            float bob = (float) (0.4 * Math.sin(time * 0.07 + l.dy()));
            Vector3f move = up.mul((float) l.dy() + bob);
            float px = p.x, py = p.y, pz = p.z;
            lift(p, l, move);
            for (int t : an.twins[l.part()]) lift(parts.get(t), l, move);
            for (int k = 0; k < 3; k++) {
                float ox = (float) (Math.cos(k * 2.1 + 0.5) * 1.6), oz = (float) (Math.sin(k * 2.1 + 0.5) * 1.6);
                a.gaps.add(new float[]{frame, px + ox, py, pz + oz, px + move.x + ox * 0.6f, py + move.y, pz + move.z + oz * 0.6f});
            }
        }
    }

    /**
     * Hangs a detached leg from its foothold ({@code foot}, model space): its far end on the foot, pointing back up at its
     * joint, as far from the joint as it must be (the gap opens as the body walks on). False if it can't be placed.
     */
    private static boolean hang(Active a, Mangle.Detach d, Vector3f foot) {
        Anatomy an = a.model.anatomy;
        ModelPart p = a.model.parts.get(d.part());
        int parent = an.parts.get(d.part()).parent();
        PoseStack ps = new PoseStack();
        BlightDraw.frame(ps, a.model, parent);
        Matrix4f inv = new Matrix4f(ps.last().pose()).invert();
        Vector4f f4 = new Vector4f(foot.x / 16, foot.y / 16, foot.z / 16, 1).mul(inv);
        Vector3f target = new Vector3f(f4.x * 16, f4.y * 16, f4.z * 16);
        if (!target.isFinite()) return false;
        // The leg's far end in its own frame, shortened as the detach shortens it.
        double[] b = an.mainBox(d.part());
        Vector3f end = new Vector3f((float) ((b[0] + b[3]) / 2), (float) ((b[1] + b[4]) / 2), (float) ((b[2] + b[5]) / 2));
        end.setComponent(d.axis(), (float) (d.length() * d.sign()));
        end.setComponent(d.axis(), end.get(d.axis()) * (float) d.keep());
        float reach = end.length();
        if (reach < 0.5f) return false;
        Vector3f hip = new Vector3f(p.x, p.y, p.z);
        Vector3f span = new Vector3f(target).sub(hip);
        float dist = span.length();
        if (dist < 1e-3f) return false;
        Vector3f dir = span.div(dist);
        // Always a gap you can see; past that, as much as the foothold asks.
        float gap = Math.max(1.5f, dist - reach);
        Vector3f pivot = new Vector3f(hip).add(new Vector3f(dir).mul(gap));
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(end).normalize(), dir);
        Vector3f euler = q.getEulerAnglesZYX(new Vector3f());
        place(p, d, pivot, euler);
        for (int t : an.twins[d.part()]) place(a.model.parts.get(t), d, pivot, euler);
        Vector3f side1 = new Vector3f(dir).cross(0, 0, 1);
        if (side1.lengthSquared() < 1e-4f) side1 = new Vector3f(dir).cross(1, 0, 0);
        side1.normalize();
        Vector3f side2 = new Vector3f(dir).cross(side1).normalize();
        for (int k = 0; k < 3; k++) {
            double ang = k * Math.PI * 2 / 3 + d.phase();
            Vector3f off = new Vector3f(side1).mul((float) Math.cos(ang) * 1.1f).add(new Vector3f(side2).mul((float) Math.sin(ang) * 1.1f));
            a.gaps.add(new float[]{parent, hip.x + off.x, hip.y + off.y, hip.z + off.z, pivot.x + off.x, pivot.y + off.y, pivot.z + off.z});
        }
        return true;
    }

    private static void place(ModelPart p, Mangle.Detach d, Vector3f pivot, Vector3f euler) {
        float keep = (float) d.keep();
        switch (d.axis()) {
            case 0 -> p.xScale *= keep;
            case 1 -> p.yScale *= keep;
            default -> p.zScale *= keep;
        }
        p.x = pivot.x;
        p.y = pivot.y;
        p.z = pivot.z;
        p.xRot = euler.x;
        p.yRot = euler.y;
        p.zRot = euler.z;
    }

    private static void detach(ModelPart p, Mangle.Detach d, Vector3f move) {
        float keep = (float) d.keep();
        switch (d.axis()) {
            case 0 -> p.xScale *= keep;
            case 1 -> p.yScale *= keep;
            default -> p.zScale *= keep;
        }
        p.x += move.x;
        p.y += move.y;
        p.z += move.z;
    }

    private static void explode(ModelPart p, Vector3f move, float spin, float tiltX, float tiltZ) {
        p.x += move.x;
        p.y += move.y;
        p.z += move.z;
        p.xRot += tiltX;
        p.yRot += spin;
        p.zRot += tiltZ;
    }

    private static void lift(ModelPart p, Mangle.Lift l, Vector3f move) {
        p.x += move.x;
        p.y += move.y;
        p.z += move.z;
        p.xRot += (float) Math.toRadians(l.xRot());
        p.zRot += (float) Math.toRadians(l.zRot());
    }

    private static Vector3f axis(int axis, int sign) {
        Vector3f v = new Vector3f();
        v.setComponent(axis, sign);
        return v;
    }

    private static float[] save(ModelPart p) {
        return new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale, p.visible ? 1 : 0, p.skipDraw ? 1 : 0};
    }

    private static void restore(ModelPart p, float[] s) {
        p.x = s[0];
        p.y = s[1];
        p.z = s[2];
        p.xRot = s[3];
        p.yRot = s[4];
        p.zRot = s[5];
        p.xScale = s[6];
        p.yScale = s[7];
        p.zScale = s[8];
        p.visible = s[9] != 0;
        p.skipDraw = s[10] != 0;
    }
}
