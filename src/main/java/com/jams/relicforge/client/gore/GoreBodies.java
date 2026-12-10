package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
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
        if (e instanceof Facsimile || !(e instanceof Mob)) return;
        Limbs l = Limbs.get(e);
        if (l == null || l.state() == 0) return;
        if (GorePlans.resolve(e) == null) return;
        long state = l.state();
        BodyPlan plan = l.plan();
        if (!plan.id().startsWith("humanoid")) return;
        boolean any = false;
        for (int i = 0; i < plan.size(); i++) if (LimbState.stage(state, i) == LimbState.GONE) any = true;
        if (!any) return;
        EntityModel<?> model = event.getRenderer().getModel();
        if (!(model instanceof HumanoidModel<?> hm)) return;
        hide(hm, plan, state, true);
        for (HumanoidModel<?> armour : armour(event.getRenderer())) hide(armour, plan, state, false);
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
        // (Kept on the list: the Blight's Post may put a part back as it saw it after this; the next Pre shows it again.)
        for (ModelPart p : HIDDEN) p.skipDraw = false;
        unshorten();
        giveBack();
    }

    private static void showAll() {
        for (ModelPart p : HIDDEN) p.skipDraw = false;
        HIDDEN.clear();
        unshorten();
        SHORTENED.clear();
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

    /** A gone arm or leg is drawn this much of its length: the stub GoreLayer caps. */
    static final float STUB = 0.25f;
    /** Parts shortened to a stub, and their length before. */
    private static final List<Object[]> SHORTENED = new ArrayList<>();

    private static void shorten(ModelPart p) {
        if (p == null) return;
        SHORTENED.add(new Object[]{p, p.yScale});
        p.yScale *= STUB;
    }

    private static void unshorten() {
        for (int i = SHORTENED.size() - 1; i >= 0; i--) {
            Object[] o = SHORTENED.get(i);
            ((ModelPart) o[0]).yScale = (Float) o[1];
        }
    }

    private static void hide(HumanoidModel<?> m, BodyPlan plan, long state, boolean body) {
        for (int i = 0; i < plan.size(); i++) {
            if (LimbState.stage(state, i) != LimbState.GONE) continue;
            BodyPlan.Limb limb = plan.limb(i);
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
