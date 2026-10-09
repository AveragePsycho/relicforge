package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Anatomy;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Reads any entity model's part tree so the Blight can mangle it (core.blight.Anatomy decides what's what). A
 * hierarchical model gives its root; any other model's parts are found in its fields (ModelPart, or arrays of them).
 * Children and cubes are private on ModelPart, so they're reached by reflection, found by type rather than name so
 * it works in a shipped game as well as in development. One read per model, cached.
 */
public final class ModelAnatomy {
    public final List<ModelPart> parts;
    public final Anatomy anatomy;

    private ModelAnatomy(List<ModelPart> parts, Anatomy anatomy) {
        this.parts = parts;
        this.anatomy = anatomy;
    }

    private static final ModelAnatomy NONE = new ModelAnatomy(List.of(), null);
    private static final Map<EntityModel<?>, ModelAnatomy> CACHE = new WeakHashMap<>();
    private static Field children, cubes;
    private static boolean reflectionFailed;

    /** The model's anatomy, or null if it can't be read (no parts, no body, or reflection refused). */
    public static ModelAnatomy of(EntityModel<?> model) {
        ModelAnatomy a = CACHE.get(model);
        if (a == null) {
            try {
                a = read(model);
            } catch (Throwable t) {
                RelicForge.LOGGER.debug("Blight can't read model {}: {}", model.getClass().getName(), t.toString());
                a = NONE;
            }
            CACHE.put(model, a);
        }
        return a == NONE ? null : a;
    }

    @SuppressWarnings("unchecked")
    static Map<String, ModelPart> children(ModelPart p) throws IllegalAccessException {
        return children == null ? Map.of() : (Map<String, ModelPart>) children.get(p);
    }

    @SuppressWarnings("unchecked")
    static List<ModelPart.Cube> cubes(ModelPart p) throws IllegalAccessException {
        return cubes == null ? List.of() : (List<ModelPart.Cube>) cubes.get(p);
    }

    private static void findFields() {
        if (children != null || reflectionFailed) return;
        for (Field f : ModelPart.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (Map.class.isAssignableFrom(f.getType())) children = f;
            else if (List.class.isAssignableFrom(f.getType())) cubes = f;
        }
        if (children == null || cubes == null) {
            reflectionFailed = true;
            children = cubes = null;
            return;
        }
        children.setAccessible(true);
        cubes.setAccessible(true);
    }

    private static ModelAnatomy read(EntityModel<?> model) throws IllegalAccessException {
        findFields();
        if (reflectionFailed) return NONE;
        // Top-level parts with a name each where one is known.
        Map<ModelPart, String> found = new IdentityHashMap<>();
        List<ModelPart> order = new ArrayList<>();
        if (model instanceof HierarchicalModel<?> h) {
            found.put(h.root(), "root");
            order.add(h.root());
        } else {
            for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> t = f.getType();
                    if (t != ModelPart.class && t != ModelPart[].class) continue;
                    try {
                        f.setAccessible(true);
                    } catch (RuntimeException e) {
                        continue;
                    }
                    Object v = f.get(model);
                    if (v instanceof ModelPart p) add(found, order, p, f.getName());
                    else if (v instanceof ModelPart[] arr) for (int i = 0; i < arr.length; i++) add(found, order, arr[i], f.getName() + i);
                }
            }
        }
        // Drop any that hang under another (a field kept for a nested part).
        Set<ModelPart> nested = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart p : order) collectDescendants(p, nested);
        List<ModelPart> parts = new ArrayList<>();
        List<Anatomy.Part> info = new ArrayList<>();
        for (ModelPart top : order) if (!nested.contains(top)) walk(top, found.get(top), -1, parts, info);
        if (parts.isEmpty()) return NONE;
        Anatomy a = Anatomy.of(info);
        if (a.body < 0) return NONE;
        return new ModelAnatomy(List.copyOf(parts), a);
    }

    private static void add(Map<ModelPart, String> found, List<ModelPart> order, ModelPart p, String name) {
        if (p == null || found.containsKey(p)) return;
        found.put(p, name);
        order.add(p);
    }

    private static void collectDescendants(ModelPart p, Set<ModelPart> out) throws IllegalAccessException {
        for (ModelPart c : children(p).values()) {
            if (out.add(c)) collectDescendants(c, out);
        }
    }

    private static void walk(ModelPart p, String name, int parent, List<ModelPart> parts, List<Anatomy.Part> info) throws IllegalAccessException {
        if (parts.size() > 256) return; // nobody needs more; keeps a strange model cheap
        int index = parts.size();
        parts.add(p);
        PartPose pose = p.getInitialPose();
        List<double[]> boxes = new ArrayList<>();
        for (ModelPart.Cube c : cubes(p)) boxes.add(new double[]{c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ});
        info.add(new Anatomy.Part(parent, name, pose.x, pose.y, pose.z,
                Math.toDegrees(pose.xRot), Math.toDegrees(pose.yRot), Math.toDegrees(pose.zRot), boxes));
        for (Map.Entry<String, ModelPart> e : children(p).entrySet()) walk(e.getValue(), e.getKey(), index, parts, info);
    }
}
