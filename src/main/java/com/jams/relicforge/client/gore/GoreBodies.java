package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.Carve;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.gore.GorePlans;
import com.jams.relicforge.gore.Limbs;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hides a vanilla humanoid's limbs that are gone, for one frame (gore step 3). Models are shared by every creature of
 * a kind, so the parts are hidden in {@link RenderLivingEvent.Pre} ({@code skipDraw}, which the Blight's mangler saves
 * and puts back as it found it) and shown again at the start of the next creature's Pre and in Post, so one lost Post
 * can never leave every zombie armless. The armour on a missing limb goes with it (the renderer's armour layers'
 * models, found once per renderer by type, not by name), and a missing arm's hand holds nothing this frame.
 * Runs first of all Pre handlers.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GoreBodies {
    private GoreBodies() {}

    /** Parts hidden by gore since they were last shown. */
    private static final List<ModelPart> HIDDEN = new ArrayList<>();
    /** Hand items taken away this frame: the creature, its hand list, the index, the stack. */
    private static final List<Object[]> TAKEN = new ArrayList<>();
    private static final Map<LivingEntityRenderer<?, ?>, List<HumanoidModel<?>>> ARMOUR = new IdentityHashMap<>();
    private static Field layersField;
    private static boolean layersLooked;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        showAll();
        LivingEntity e = event.getEntity();
        current = null;
        main = null;
        GoreGait.POSED_NOW.clear();
        LAYERED.clear();
        COVERS.clear();
        if (e instanceof Facsimile || !(e instanceof Mob)) return;
        Limbs l = Limbs.get(e);
        // (A creature with no stage yet still carves its blows and flinches: impact pass steps 2 and 3.)
        if (l == null || (l.state() == 0 && !l.anyHits() && !GoreFlinch.active(e, l) && !GoreCorpses.dying(e))) return;
        if (GorePlans.resolve(e) == null) return;
        long state = l.state();
        BodyPlan plan = l.plan();
        EntityModel<?> model = event.getRenderer().getModel();
        current = e;
        main = model;
        // The pose layers (GoreGait) move parts that the model's own animation never puts back (a head's roll, a
        // trunk's depth): the model's parts as they are now are put back after this creature, so the next one
        // drawn with the same model doesn't inherit them.
        if (model instanceof HumanoidModel<?> sm) snapshot(sm);
        else snapshot(com.jams.relicforge.client.blight.ModelAnatomy.of(model));
        carve(e, l, model, plan);
        boolean any = false;
        for (int i = 0; i < plan.size(); i++) if (LimbState.stage(state, i) == LimbState.GONE) any = true;
        if (!any) return;
        if (!(model instanceof HumanoidModel<?> hm) || !plan.id().startsWith("humanoid")) {
            anyModel(model, plan, state, l.cutAway);
            return;
        }
        hide(hm, plan, state, true, l.cutAway);
        for (HumanoidModel<?> armour : armour(event.getRenderer())) hide(armour, plan, state, false, l.cutAway);
        // A missing arm holds nothing (the server already took it; this covers the moment before the item update).
        for (int i : plan.of(BodyPlan.Role.ARM)) {
            if (LimbState.stage(state, i) != LimbState.GONE) continue;
            boolean right = plan.limb(i).side() > 0;
            int hand = right != ((Mob) e).isLeftHanded() ? 0 : 1;
            if (e.getHandSlots() instanceof NonNullList<ItemStack> hands && hand < hands.size() && !hands.get(hand).isEmpty()) {
                TAKEN.add(new Object[]{hands, hand, hands.get(hand)});
                hands.set(hand, ItemStack.EMPTY);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        current = null;
        main = null;
        // (Kept on the list: the Blight's Post may put a part back as it saw it after this; the next Pre shows it again.)
        for (ModelPart p : HIDDEN) p.skipDraw = false;
        unshorten();
        unpose();
        giveBack();
    }

    /** The wounded creature being drawn now and its renderer's own model (null between creatures). */
    private static LivingEntity current;
    private static EntityModel<?> main;
    /** Layer models already given this creature's wounds this frame. */
    private static final java.util.Set<EntityModel<?>> LAYERED = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * A layer's own copy of the body (a sheep's wool, horse armour, a saddle), just posed by its setupAnim: it gets the
     * body's wounds too (lost parts hidden or stubbed, wounded parts posed), put back after the creature like the body's.
     * Called from the layer mixins; does nothing for an unwounded creature or a model that is the body itself.
     */
    public static void layer(EntityModel<?> model, net.minecraft.world.entity.Entity e, float age) {
        if (e != current || model == null || model == main || !(e instanceof LivingEntity le)) return;
        Limbs l = Limbs.get(le);
        if (l == null || l.plan() == null || (l.state() == 0 && !l.anyHits() && !GoreFlinch.active(le, l) && !GoreCorpses.dying(le))) return;
        if (model instanceof HumanoidModel<?> hm) {
            // A humanoid's outer skin or clothes: off where a limb is gone, and over a carved wound, so it shows.
            if (!LAYERED.add(model) || !l.plan().id().startsWith("humanoid")) return;
            hide(hm, l.plan(), l.state(), false, l.cutAway);
            for (GoreCarve.Job j : GoreCarve.JOBS) {
                BodyPlan.Limb limb = l.plan().limb(j.limb());
                ModelPart cover = j.skinOnly() ? hm.hat : GoreLayer.part(hm, limb);
                if (cover != null && !cover.skipDraw) {
                    cover.skipDraw = true;
                    HIDDEN.add(cover);
                }
            }
            return;
        }
        if (LAYERED.add(model)) {
            snapshot(com.jams.relicforge.client.blight.ModelAnatomy.of(model));
            anyModel(model, l.plan(), l.state(), l.cutAway);
            covers(model);
        }
        GoreGait.poseParts(model, le, l, age - le.tickCount);
    }

    /** Carved jobs owed to each layer copy drawn for the creature now (its own parts hidden, drawn holed by {@link #cover}). */
    private static final Map<EntityModel<?>, List<GoreCarve.Job>> COVERS = new IdentityHashMap<>();

    /**
     * A layer's copy over a carved part (Jams playtest 2026-12-12: horse armour z-fought over a carved horse, the
     * wound showing through it in streaks): the copy's part is taken off and drawn with the same holes, in the
     * layer's own texture, so the wound shows through a hole in the armour or wool and nothing lies on top of it.
     */
    private static void covers(EntityModel<?> copy) {
        if (main == null || GoreCarve.JOBS.isEmpty()) return;
        com.jams.relicforge.client.blight.ModelAnatomy mm = com.jams.relicforge.client.blight.ModelAnatomy.of(main);
        com.jams.relicforge.client.blight.ModelAnatomy cm = com.jams.relicforge.client.blight.ModelAnatomy.of(copy);
        if (mm == null || cm == null || mm.parts.size() != cm.parts.size()) return;
        List<GoreCarve.Job> out = new ArrayList<>();
        for (GoreCarve.Job j : GoreCarve.JOBS) {
            if (j.mainBox() == null) continue;
            int p = mm.parts.indexOf(j.part());
            if (p < 0 || !java.util.Objects.equals(mm.anatomy.parts.get(p).name(), cm.anatomy.parts.get(p).name())) continue;
            ModelPart cp = cm.parts.get(p);
            if (GoreCarve.cubes(cp).isEmpty() || !hideOwn(cp)) continue;
            List<ModelPart> chain = new ArrayList<>();
            for (int q = p; q >= 0 && chain.size() < 64; q = cm.anatomy.parts.get(q).parent()) chain.add(0, cm.parts.get(q));
            out.add(new GoreCarve.Job(cp, chain, j.limb(), j.role(), j.face(), true, j.mainBox(), j.rot()));
        }
        if (!out.isEmpty()) COVERS.put(copy, out);
    }

    /** Draws a layer copy's holed parts, right after the layer drew the copy (its renderToBuffer, hooked per layer). */
    public static void cover(EntityModel<?> copy, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc,
                             int light, int overlay, float r, float g, float b) {
        List<GoreCarve.Job> jobs = COVERS.get(copy);
        if (jobs == null || current == null) return;
        Limbs l = Limbs.get(current);
        if (l == null || l.plan() == null) return;
        GoreCarve.drawCover(jobs, pose, vc, copy, current, l, light, overlay, r, g, b);
    }

    /** Parts' poses as they were before a gore pose took them: part, then x, y, z, xRot, yRot, zRot. */
    private static final List<Object[]> POSED = new ArrayList<>();

    private static void snapshot(HumanoidModel<?> m) {
        List<ModelPart> parts = new ArrayList<>(List.of(m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg));
        if (m instanceof PlayerModel<?> pm) parts.addAll(List.of(pm.jacket, pm.rightSleeve, pm.leftSleeve, pm.rightPants, pm.leftPants));
        for (ModelPart p : parts) POSED.add(new Object[]{p, new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot}});
    }

    /** Any other model: every part GoreGait.anyModel may pose (it reads the same anatomy). */
    private static void snapshot(com.jams.relicforge.client.blight.ModelAnatomy ma) {
        if (ma == null) return;
        for (ModelPart p : ma.parts) POSED.add(new Object[]{p, new float[]{p.x, p.y, p.z, p.xRot, p.yRot, p.zRot}});
    }

    private static void unpose() {
        for (int i = POSED.size() - 1; i >= 0; i--) {
            Object[] o = POSED.get(i);
            ModelPart p = (ModelPart) o[0];
            float[] v = (float[]) o[1];
            p.x = v[0];
            p.y = v[1];
            p.z = v[2];
            p.xRot = v[3];
            p.yRot = v[4];
            p.zRot = v[5];
        }
    }

    /** Wounded parts are hidden here and drawn carved by GoreLayer (GoreCarve). */
    private static void carve(LivingEntity e, Limbs l, EntityModel<?> model, BodyPlan plan) {
        if (model instanceof HumanoidModel<?> hm && plan.id().startsWith("humanoid")) {
            for (int i = 0; i < plan.size(); i++) {
                if (!GoreCarve.wanted(e, l, i)) continue;
                BodyPlan.Limb limb = plan.limb(i);
                ModelPart part = GoreLayer.part(hm, limb);
                int face = GoreLayer.face(LimbState.side(l.state(), i));
                if (part == null || !hideOwn(part)) continue;
                GoreCarve.JOBS.add(new GoreCarve.Job(part, List.of(part), i, GoreCarve.role(limb.role()), face, false, null));
                // The hat layer over a head is holed with it, or it would cover the wound.
                if (limb.role() == BodyPlan.Role.HEAD && hideOwn(hm.hat)) {
                    GoreCarve.JOBS.add(new GoreCarve.Job(hm.hat, List.of(hm.hat), i, Carve.Role.HEAD, face, true, null));
                }
            }
            return;
        }
        com.jams.relicforge.client.blight.ModelAnatomy ma = com.jams.relicforge.client.blight.ModelAnatomy.of(model);
        int[] m = match(ma, plan);
        if (m == null) return;
        com.jams.relicforge.core.blight.Anatomy an = ma.anatomy;
        for (int i = 0; i < plan.size(); i++) {
            int p = m[i];
            if (p < 0 || !GoreCarve.wanted(e, l, i)) continue;
            double[] mb = an.mainBox(p);
            if (mb == null) continue;
            List<ModelPart> chain = new ArrayList<>();
            for (int q = p; q >= 0 && chain.size() < 64; q = an.parts.get(q).parent()) chain.add(0, ma.parts.get(q));
            // The face toward the blow, in this part's own turn at rest (the model's front is -Z, its right -X).
            int side = LimbState.side(l.state(), i);
            double dx = side == LimbState.RIGHT ? -1 : side == LimbState.LEFT ? 1 : 0, dz = side == LimbState.BACK ? 1 : side == LimbState.FRONT ? -1 : 0;
            double[] r = an.frames[p].rotation();
            double[] local = {r[0] * dx + r[6] * dz, r[1] * dx + r[7] * dz, r[2] * dx + r[8] * dz};
            int axis = 0;
            for (int k = 1; k < 3; k++) if (Math.abs(local[k]) > Math.abs(local[axis])) axis = k;
            ModelPart part = ma.parts.get(p);
            if (!hideOwn(part)) continue;
            GoreCarve.JOBS.add(new GoreCarve.Job(part, chain, i, GoreCarve.role(plan.limb(i).role()), axis * 2 + (local[axis] > 0 ? 1 : 0), false, mb, r));
        }
    }

    /** Hides a part's own cubes (not its children), if nothing else has; false if it was already hidden. */
    private static boolean hideOwn(ModelPart p) {
        if (p == null || p.skipDraw || HIDDEN.size() > 64) return false;
        p.skipDraw = true;
        HIDDEN.add(p);
        return true;
    }

    private static void showAll() {
        GoreCarve.JOBS.clear();
        for (ModelPart p : HIDDEN) p.skipDraw = false;
        HIDDEN.clear();
        unshorten();
        SHORTENED.clear();
        unpose();
        POSED.clear();
        giveBack();
    }

    @SuppressWarnings("unchecked")
    private static void giveBack() {
        for (Object[] t : TAKEN) {
            NonNullList<ItemStack> hands = (NonNullList<ItemStack>) t[0];
            int i = (Integer) t[1];
            if (hands.get(i).isEmpty()) hands.set(i, (ItemStack) t[2]);
        }
        TAKEN.clear();
    }

    private static final Map<com.jams.relicforge.client.blight.ModelAnatomy, Map<String, int[]>> MATCHES = new java.util.WeakHashMap<>();

    /** Which model part each plan limb is, for any model (core.gore.AnatomyMatch); null if the model can't be read. */
    static int[] match(com.jams.relicforge.client.blight.ModelAnatomy ma, BodyPlan plan) {
        if (ma == null) return null;
        return MATCHES.computeIfAbsent(ma, k -> new java.util.HashMap<>())
                .computeIfAbsent(plan.id() + "/" + plan.size(), k -> com.jams.relicforge.core.gore.AnatomyMatch.match(plan, ma.anatomy));
    }

    /**
     * The part a head turns by (Jams playtest 2026-12-12: a horse's skull lolled off its neck, its muzzle left
     * behind): where the head hangs in a holder named for it (a horse's head_parts, with the neck, mane and mouth),
     * the holder; else the head itself.
     */
    static ModelPart headPivot(com.jams.relicforge.client.blight.ModelAnatomy ma, int head) {
        com.jams.relicforge.core.blight.Anatomy a = ma.anatomy;
        int up = a.parts.get(head).parent();
        String n = up < 0 ? null : a.parts.get(up).name();
        if (up >= 0 && up != a.body && n != null && n.toLowerCase(java.util.Locale.ROOT).contains("head")) return ma.parts.get(up);
        return ma.parts.get(head);
    }

    /** Parts beside a head that belong to it (a horse's muzzle and bridle), gone with it. */
    static int[] headKin(com.jams.relicforge.client.blight.ModelAnatomy ma, int head) {
        com.jams.relicforge.core.blight.Anatomy a = ma.anatomy;
        int up = a.parts.get(head).parent();
        if (up < 0 || up == a.body) return new int[0];
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < a.parts.size(); i++) {
            if (i == head || a.parts.get(i).parent() != up || a.parts.get(i).name() == null) continue;
            String n = a.parts.get(i).name().toLowerCase(java.util.Locale.ROOT);
            for (String w : new String[]{"mouth", "jaw", "muzzle", "snout", "nose", "beak", "bill", "ear", "horn", "tooth", "teeth", "eye", "head"}) {
                if (n.contains(w)) {
                    out.add(i);
                    break;
                }
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** The longest axis of a part's main box, in its own frame (0 x, 1 y, 2 z). */
    static int longAxis(double[] box) {
        int a = 0;
        for (int k = 1; k < 3; k++) if (box[k + 3] - box[k] > box[a + 3] - box[a]) a = k;
        return a;
    }

    /** Any other model (animals, spiders, villagers...): a gone limb is shortened to a stub along its length, a gone head hidden. */
    private static void anyModel(EntityModel<?> model, BodyPlan plan, long state, int away) {
        com.jams.relicforge.client.blight.ModelAnatomy ma = com.jams.relicforge.client.blight.ModelAnatomy.of(model);
        int[] m = match(ma, plan);
        if (m == null) return;
        for (int i = 0; i < plan.size(); i++) {
            if (LimbState.stage(state, i) != LimbState.GONE || m[i] < 0) continue;
            int p = m[i];
            ModelPart part = ma.parts.get(p);
            if (plan.limb(i).role() == BodyPlan.Role.HEAD || (away & (1 << i)) != 0) {
                // (A head, or a limb that went with a cut-off half: not a stub, nothing at all.)
                hide(part);
                for (int t : ma.anatomy.twins[p]) hide(ma.parts.get(t));
                if (plan.limb(i).role() == BodyPlan.Role.HEAD) for (int t : headKin(ma, p)) hide(ma.parts.get(t));
                continue;
            }
            double[] box = ma.anatomy.mainBox(p);
            if (box == null) continue;
            int axis = longAxis(box);
            shorten(part, axis);
            for (int t : ma.anatomy.twins[p]) hide(ma.parts.get(t));
        }
    }

    /** A gone arm or leg is drawn this much of its length: the stub GoreLayer caps. */
    static final float STUB = 0.25f;
    /** Parts shortened to a stub, and their length before. */
    private static final List<Object[]> SHORTENED = new ArrayList<>();

    private static void shorten(ModelPart p) {
        shorten(p, 1);
    }

    private static void shorten(ModelPart p, int axis) {
        if (p == null) return;
        SHORTENED.add(new Object[]{p, p.xScale, p.yScale, p.zScale});
        if (axis == 0) p.xScale *= STUB;
        else if (axis == 1) p.yScale *= STUB;
        else p.zScale *= STUB;
    }

    private static void unshorten() {
        for (int i = SHORTENED.size() - 1; i >= 0; i--) {
            Object[] o = SHORTENED.get(i);
            ModelPart p = (ModelPart) o[0];
            p.xScale = (Float) o[1];
            p.yScale = (Float) o[2];
            p.zScale = (Float) o[3];
        }
    }

    private static void hide(HumanoidModel<?> m, BodyPlan plan, long state, boolean bodyModel, int away) {
        for (int i = 0; i < plan.size(); i++) {
            if (LimbState.stage(state, i) != LimbState.GONE) continue;
            BodyPlan.Limb limb = plan.limb(i);
            // A limb that went with a cut-off half leaves no stub.
            boolean body = bodyModel && (away & (1 << i)) == 0;
            boolean right = limb.side() > 0;
            switch (limb.role()) {
                case HEAD -> {
                    hide(m.head);
                    hide(m.hat);
                }
                case ARM -> {
                    if (body) shorten(right ? m.rightArm : m.leftArm);
                    else hide(right ? m.rightArm : m.leftArm);
                    if (m instanceof PlayerModel<?> pm) hide(right ? pm.rightSleeve : pm.leftSleeve);
                }
                case LEG -> {
                    if (body) shorten(right ? m.rightLeg : m.leftLeg);
                    else hide(right ? m.rightLeg : m.leftLeg);
                    if (m instanceof PlayerModel<?> pm) hide(right ? pm.rightPants : pm.leftPants);
                }
                default -> {
                }
            }
        }
    }

    private static void hide(ModelPart p) {
        if (p == null || p.skipDraw) return;
        if (HIDDEN.size() > 64) return;
        p.skipDraw = true;
        HIDDEN.add(p);
        // (A head's children, a piglin's ears, go with it: skipDraw only skips a part's own cubes.)
        for (ModelPart child : children(p)) hide(child);
    }

    private static final Map<ModelPart, List<ModelPart>> CHILDREN = new IdentityHashMap<>();
    private static Field childrenField;
    private static boolean childrenLooked;

    @SuppressWarnings("unchecked")
    private static List<ModelPart> children(ModelPart p) {
        List<ModelPart> c = CHILDREN.get(p);
        if (c != null) return c;
        c = List.of();
        try {
            if (!childrenLooked) {
                childrenLooked = true;
                for (Field f : ModelPart.class.getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        childrenField = f;
                        break;
                    }
                }
            }
            if (childrenField != null) c = List.copyOf(((Map<String, ModelPart>) childrenField.get(p)).values());
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Children stay drawn.
        }
        CHILDREN.put(p, c);
        return c;
    }

    /** The armour layers' models of a renderer (found by type: the build has no name mappings). */
    @SuppressWarnings("unchecked")
    private static List<HumanoidModel<?>> armour(LivingEntityRenderer<?, ?> r) {
        List<HumanoidModel<?>> out = ARMOUR.get(r);
        if (out != null) return out;
        out = new ArrayList<>();
        try {
            if (!layersLooked) {
                layersLooked = true;
                for (Field f : LivingEntityRenderer.class.getDeclaredFields()) {
                    if (List.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        layersField = f;
                        break;
                    }
                }
            }
            if (layersField != null) {
                for (Object layer : (List<RenderLayer<?, ?>>) layersField.get(r)) {
                    if (!(layer instanceof HumanoidArmorLayer<?, ?, ?>)) continue;
                    for (Field f : HumanoidArmorLayer.class.getDeclaredFields()) {
                        if (!HumanoidModel.class.isAssignableFrom(f.getType()) || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                        f.setAccessible(true);
                        Object m = f.get(layer);
                        if (m instanceof HumanoidModel<?> hm) out.add(hm);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Armour stays drawn on a missing limb.
        }
        ARMOUR.put(r, out);
        return out;
    }
}
