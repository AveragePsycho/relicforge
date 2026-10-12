package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a Facsimile part from datapack JSON ({@code data/<ns>/relicforge/facsimile/<slot>/<id>.json}):
 *
 * <pre>
 * {
 *   "weight": 10,
 *   "provides": ["long_arms"], "requires_any": [], "excludes": [],
 *   "stats": {"health": 4, "speed": 0.01, "attack": 1},
 *   "affinity": ["touch", "element:blood"],
 *   "bones": [
 *     {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, 6], "stretch": [1.0, 1.25], "role": "upper",
 *      "cubes": [{"from": [-1.5, -12, -1.5], "to": [1.5, 0, 1.5], "mat": "skin"}]},
 *     {"name": "lower", "parent": "upper", "pivot": [0, -12, 0], ...}
 *   ],
 *   "sockets": {"neck": {"bone": "chest", "pos": [0, 12, 0], "rot": [0, 0, 0]}},
 *   "plan":  {...},                 (plans only; see BodyPart.Plan)
 *   "skin":  {"material": "skin_waxy", "tints": ["#e8dcc0", "#d9cfb4"]},   (skins only)
 *   "attach": ["back", "chest"],    (growths and fixtures: which sockets they can take)
 *   "mode": "stutter",              (gaits and quirks: which built-in behaviour)
 *   "attacks": ["blade"]            (what the part lets it do in a fight: blade, grab, lunge, spit, brood)
 * }
 * </pre>
 *
 * A cube may be drawn in block textures instead of the atlas (fixtures, and the heads and legs made of them):
 *
 * <pre>
 * {"from": [-6, 0, -2.5], "to": [6, 1.8, 2.5], "mat": "dark",
 *  "tex": "relicforge:block/fluorescent_frame",                       (every face, unless overridden)
 *  "tex_faces": {"up": "relicforge:block/fluorescent_lens_on"},
 *  "fit": ["up"],                  (the whole texture stretched over the face; true for every face)
 *  "glow": ["up"]}                 (drawn full-bright; true for every face)
 * </pre>
 */
public final class BodyJson {
    private BodyJson() {}

    public static BodyPart read(BodyPart.Slot slot, String id, Map<String, Object> o) {
        List<BodyPart.Bone> bones = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        for (Map<String, Object> b : objects(o.get("bones"), "bones")) {
            String name = str(b, "name", null);
            if (name == null || !names.add(name)) throw new IllegalArgumentException("bones need unique names");
            String parent = str(b, "parent", null);
            if (parent != null && !names.contains(parent) || name.equals(parent)) {
                throw new IllegalArgumentException("bone " + name + ": parent " + parent + " must come before it");
            }
            List<BodyPart.Cube> cubes = new ArrayList<>();
            for (Map<String, Object> c : objects(b.get("cubes"), "cubes")) {
                Map<String, String> faces = new LinkedHashMap<>();
                if (c.get("faces") instanceof Map<?, ?> f) {
                    for (Map.Entry<?, ?> e : f.entrySet()) faces.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                }
                double[] from = vec(c.get("from"), "from", null), to = vec(c.get("to"), "to", null);
                for (int i = 0; i < 3; i++) {
                    if (from[i] > to[i]) throw new IllegalArgumentException("cube from must not exceed to");
                }
                String tex = str(c, "tex", null);
                if (tex != null) texture(tex);
                Map<String, String> texFaces = new LinkedHashMap<>();
                if (c.get("tex_faces") instanceof Map<?, ?> f) {
                    for (Map.Entry<?, ?> e : f.entrySet()) {
                        String face = face(String.valueOf(e.getKey()));
                        if (!(e.getValue() instanceof String t)) throw new IllegalArgumentException("tex_faces needs strings");
                        texFaces.put(face, texture(t));
                    }
                } else if (c.get("tex_faces") != null) throw new IllegalArgumentException("tex_faces needs an object");
                cubes.add(new BodyPart.Cube(from, to, str(c, "mat", "skin"), Map.copyOf(faces), tex, Map.copyOf(texFaces),
                        faceSet(c.get("fit"), "fit"), faceSet(c.get("glow"), "glow")));
            }
            double[] stretch = vec2(b.get("stretch"));
            bones.add(new BodyPart.Bone(name, parent, vec(b.get("pivot"), "pivot", new double[3]),
                    vec(b.get("rot"), "rot", new double[3]), stretch, str(b, "role", "growth"), List.copyOf(cubes)));
        }
        if (bones.isEmpty() && (slot == BodyPart.Slot.TORSO || slot == BodyPart.Slot.HEAD || slot == BodyPart.Slot.ARM
                || slot == BodyPart.Slot.LEG || slot == BodyPart.Slot.GROWTH || slot == BodyPart.Slot.FIXTURE)) {
            throw new IllegalArgumentException(slot.id() + " parts need bones");
        }
        Map<String, BodyPart.Socket> sockets = new LinkedHashMap<>();
        if (o.get("sockets") instanceof Map<?, ?> s) {
            for (Map.Entry<?, ?> e : s.entrySet()) {
                if (!(e.getValue() instanceof Map<?, ?> raw)) throw new IllegalArgumentException("socket " + e.getKey() + " needs an object");
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) raw;
                String bone = str(m, "bone", null);
                if (bone == null || !names.contains(bone)) throw new IllegalArgumentException("socket " + e.getKey() + " needs one of this part's bones");
                sockets.put(String.valueOf(e.getKey()), new BodyPart.Socket(bone, vec(m.get("pos"), "pos", new double[3]), vec(m.get("rot"), "rot", new double[3])));
            }
        }
        BodyPart.Plan plan = null;
        if (slot == BodyPart.Slot.PLAN) {
            if (!(o.get("plan") instanceof Map<?, ?> raw)) throw new IllegalArgumentException("plans need a plan object");
            @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) raw;
            int[] seg = {1, 1};
            if (p.get("segments") instanceof List<?> l && l.size() == 2 && l.get(0) instanceof Number a && l.get(1) instanceof Number b) {
                seg = new int[]{Math.max(1, a.intValue()), Math.max(a.intValue(), Math.min(6, b.intValue()))};
            }
            String chain = str(p, "chain", "stack");
            if (!chain.equals("stack") && !chain.equals("line")) throw new IllegalArgumentException("chain is stack or line");
            plan = new BodyPart.Plan(num(p, "pitch", 0), chain, seg, limbs(p.get("limbs")), limbs(p.get("extra_limbs")), str(p, "family", "biped"));
        }
        BodyPart.Skin skin = null;
        if (slot == BodyPart.Slot.SKIN) {
            if (!(o.get("skin") instanceof Map<?, ?> raw)) throw new IllegalArgumentException("skins need a skin object");
            @SuppressWarnings("unchecked") Map<String, Object> s = (Map<String, Object>) raw;
            List<Integer> tints = new ArrayList<>();
            for (String t : strings(s.get("tints"), "tints")) tints.add(color(t));
            if (tints.isEmpty()) tints.add(0xFFFFFF);
            skin = new BodyPart.Skin(str(s, "material", "skin_waxy"), List.copyOf(tints));
        }
        Map<String, Double> stats = new LinkedHashMap<>();
        if (o.get("stats") instanceof Map<?, ?> st) {
            for (Map.Entry<?, ?> e : st.entrySet()) {
                if (!(e.getValue() instanceof Number n)) throw new IllegalArgumentException("stat " + e.getKey() + " needs a number");
                stats.put(String.valueOf(e.getKey()), n.doubleValue());
            }
        }
        int weight = (int) num(o, "weight", 10);
        if (weight < 0) throw new IllegalArgumentException("weight can't be negative");
        return new BodyPart(id, slot, weight, Set.copyOf(strings(o.get("provides"), "provides")),
                Set.copyOf(strings(o.get("requires_any"), "requires_any")), Set.copyOf(strings(o.get("excludes"), "excludes")),
                Map.copyOf(stats), List.copyOf(strings(o.get("affinity"), "affinity")), List.copyOf(bones), Map.copyOf(sockets),
                plan, skin, List.copyOf(strings(o.get("attach"), "attach")), str(o, "mode", id),
                List.copyOf(strings(o.get("attacks"), "attacks")));
    }

    static final List<String> FACES = List.of("north", "south", "west", "east", "up", "down");

    private static String face(String f) {
        if (!FACES.contains(f)) throw new IllegalArgumentException("unknown face " + f);
        return f;
    }

    /** A block texture id, "namespace:block/name". */
    private static String texture(String t) {
        int colon = t.indexOf(':');
        if (colon <= 0 || colon == t.length() - 1 || t.indexOf(':', colon + 1) >= 0 || !t.equals(t.toLowerCase(java.util.Locale.ROOT))
                || t.contains(" ")) {
            throw new IllegalArgumentException("textures are namespace:path, got " + t);
        }
        return t;
    }

    /** {@code true} (every face), a list of faces, or nothing. */
    private static Set<String> faceSet(Object v, String key) {
        if (v == null || Boolean.FALSE.equals(v)) return Set.of();
        if (Boolean.TRUE.equals(v)) return Set.copyOf(FACES);
        Set<String> out = new LinkedHashSet<>();
        for (String f : strings(v, key)) out.add(face(f));
        return Set.copyOf(out);
    }

    private static Map<String, BodyPart.Limb> limbs(Object v) {
        Map<String, BodyPart.Limb> out = new LinkedHashMap<>();
        if (v == null) return out;
        if (!(v instanceof Map<?, ?> m)) throw new IllegalArgumentException("limbs needs an object");
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?> raw)) throw new IllegalArgumentException("limb " + e.getKey() + " needs an object");
            @SuppressWarnings("unchecked") Map<String, Object> l = (Map<String, Object>) raw;
            String kind = str(l, "kind", "none");
            if (!kind.equals("arm") && !kind.equals("leg") && !kind.equals("none")) throw new IllegalArgumentException("limb kind is arm, leg or none");
            out.put(String.valueOf(e.getKey()), new BodyPart.Limb(kind, Boolean.TRUE.equals(l.get("upright")), vec(l.get("rot"), "rot", new double[3])));
        }
        return Map.copyOf(out);
    }

    static int color(String s) {
        String hex = s.startsWith("#") ? s.substring(1) : s;
        if (hex.length() != 6) throw new IllegalArgumentException("colours are #rrggbb");
        return Integer.parseInt(hex, 16);
    }

    private static double[] vec(Object v, String key, double[] fallback) {
        if (v == null && fallback != null) return fallback;
        if (!(v instanceof List<?> l) || l.size() != 3) throw new IllegalArgumentException(key + " needs three numbers");
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            if (!(l.get(i) instanceof Number n)) throw new IllegalArgumentException(key + " needs three numbers");
            out[i] = n.doubleValue();
        }
        return out;
    }

    private static double[] vec2(Object v) {
        if (v == null) return new double[]{1, 1};
        if (!(v instanceof List<?> l) || l.size() != 2 || !(l.get(0) instanceof Number a) || !(l.get(1) instanceof Number b)) {
            throw new IllegalArgumentException("stretch needs two numbers");
        }
        double lo = Math.max(0.3, a.doubleValue()), hi = Math.min(3, Math.max(lo, b.doubleValue()));
        return new double[]{lo, hi};
    }

    private static String str(Map<String, Object> o, String key, String fallback) {
        Object v = o.get(key);
        if (v == null) return fallback;
        if (v instanceof String s) return s;
        throw new IllegalArgumentException(key + " needs a string");
    }

    private static double num(Map<String, Object> o, String key, double fallback) {
        Object v = o.get(key);
        if (v == null) return fallback;
        if (v instanceof Number n) return n.doubleValue();
        throw new IllegalArgumentException(key + " needs a number");
    }

    private static List<String> strings(Object v, String key) {
        if (v == null) return List.of();
        if (!(v instanceof List<?> l)) throw new IllegalArgumentException(key + " needs a list of strings");
        List<String> out = new ArrayList<>();
        for (Object x : l) {
            if (!(x instanceof String s)) throw new IllegalArgumentException(key + " needs a list of strings");
            out.add(s);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Object v, String key) {
        if (v == null) return List.of();
        if (!(v instanceof List<?> l)) throw new IllegalArgumentException(key + " needs a list of objects");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object x : l) {
            if (!(x instanceof Map)) throw new IllegalArgumentException(key + " needs a list of objects");
            out.add((Map<String, Object>) x);
        }
        return out;
    }
}
