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
import org.joml.Quaternionf;
import org.joml.Vector3f;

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

        Active(LivingEntity entity, ModelAnatomy model, Mangle plan, float[][] saved, boolean hidden) {
            this.entity = entity;
            this.model = model;
            this.plan = plan;
            this.saved = saved;
            this.hidden = hidden;
        }
    }

    private record Cached(ModelAnatomy model, int stage, int strain, long seed, Mangle plan) {}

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
        Mangle plan = plan(e.getId(), ma, look);
        float[][] saved = new float[ma.parts.size()][];
        for (int i = 0; i < saved.length; i++) saved[i] = save(ma.parts.get(i));
        boolean hide = plan.distorts();
        if (hide) {
            for (ModelPart p : ma.parts) p.skipDraw = true;
            HIDDEN.add(model);
        }
        ACTIVE.push(new Active(e, ma, plan, saved, hide));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPost(RenderLivingEvent.Post<?, ?> event) {
        Active a = ACTIVE.peek();
        if (a == null || a.entity != event.getEntity()) return;
        ACTIVE.pop();
        for (int i = 0; i < a.saved.length; i++) restore(a.model.parts.get(i), a.saved[i]);
        if (a.hidden) HIDDEN.remove(event.getRenderer().getModel());
    }

    private static Mangle plan(int id, ModelAnatomy ma, ClientBlight.Look look) {
        Cached c = PLANS.get(id);
        if (c == null || c.model != ma || c.stage != look.stage() || c.strain != look.strain() || c.seed != look.seed()) {
            List<Mutation> muts = Mutation.roll(look.seed(), Strain.mutations(look.strain()));
            c = new Cached(ma, look.stage(), look.strain(), look.seed(), Mangle.plan(ma.anatomy, look.seed(), look.stage(), muts));
            PLANS.put(id, c);
        }
        return c.plan;
    }

    /**
     * Shows the model again and moves its parts (from {@link BlightLayer}, after the renderer has posed it).
     * {@code time} is in ticks, for the hovering.
     */
    static void apply(Active a, float time) {
        List<ModelPart> parts = a.model.parts;
        if (a.hidden) for (int i = 0; i < parts.size(); i++) parts.get(i).skipDraw = a.saved[i][10] != 0;
        Anatomy an = a.model.anatomy;
        a.gaps.clear();
        for (Mangle.Detach d : a.plan.detached) {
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
            for (int k = 0; k < 3; k++) {
                double ang = k * Math.PI * 2 / 3 + d.phase();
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
