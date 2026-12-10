package com.jams.relicforge.client.gore;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A young creature's model draws its head parts bigger and its body smaller, each moved into place
 * (AgeableListModel.renderToBuffer). Whatever gore draws on a part by hand (carved parts, stumps, marks) takes the
 * same turn first, or a baby zombie's head floats above it (Jams playtest 2026-12-10). The model's sizes are private,
 * read by type in their declared order; which parts are its head parts is asked of the model itself.
 */
final class GoreBaby {
    private GoreBaby() {}

    private static final Map<EntityModel<?>, Object[]> INFO = Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static List<Field> floats;
    private static Field scaleHead;
    private static List<Method> lists;
    private static boolean failed;

    /** Turns {@code pose} as the model would before drawing {@code top} (a top-level part), if the model is young. */
    static void apply(PoseStack pose, EntityModel<?> model, ModelPart top) {
        if (!(model instanceof AgeableListModel<?> am) || !model.young || failed) return;
        Object[] info = INFO.computeIfAbsent(model, k -> read(am));
        if (info == null) return;
        @SuppressWarnings("unchecked")
        Set<ModelPart> heads = (Set<ModelPart>) info[0];
        float[] f = (float[]) info[1];
        boolean scale = (Boolean) info[2];
        if (heads.contains(top)) {
            if (scale) {
                float s = 1.5f / f[2];
                pose.scale(s, s, s);
            }
            pose.translate(0, f[0] / 16, f[1] / 16);
        } else {
            float s = 1 / f[3];
            pose.scale(s, s, s);
            pose.translate(0, f[4] / 16, 0);
        }
    }

    private static Object[] read(AgeableListModel<?> m) {
        try {
            if (floats == null) {
                floats = new ArrayList<>();
                lists = new ArrayList<>();
                for (Field fl : AgeableListModel.class.getDeclaredFields()) {
                    if (Modifier.isStatic(fl.getModifiers())) continue;
                    fl.setAccessible(true);
                    if (fl.getType() == float.class) floats.add(fl);
                    else if (fl.getType() == boolean.class) scaleHead = fl;
                }
                for (Method me : AgeableListModel.class.getDeclaredMethods()) {
                    if (me.getParameterCount() == 0 && Iterable.class.isAssignableFrom(me.getReturnType())) {
                        me.setAccessible(true);
                        lists.add(me);
                    }
                }
                if (floats.size() != 5 || scaleHead == null || lists.size() != 2) {
                    failed = true;
                    return null;
                }
            }
            float[] f = new float[5];
            for (int i = 0; i < 5; i++) f[i] = floats.get(i).getFloat(m);
            // The head list is the one holding fewer parts that sit highest: a humanoid's head and hat, an animal's head.
            Set<ModelPart> a = set(lists.get(0).invoke(m)), b = set(lists.get(1).invoke(m));
            Set<ModelPart> heads = m instanceof net.minecraft.client.model.HumanoidModel<?> hm ? (a.contains(hm.head) ? a : b) : a.size() <= b.size() ? a : b;
            return new Object[]{heads, f, scaleHead.getBoolean(m)};
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Set<ModelPart> set(Object it) {
        Set<ModelPart> s = Collections.newSetFromMap(new IdentityHashMap<>());
        if (it instanceof Iterable<?> i) for (Object o : i) if (o instanceof ModelPart p) s.add(p);
        return s;
    }
}
