package com.jams.relicforge.core.glass;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Looking-Glass relic has gathered (core.rite.LookingGlassRite), kept on the relic stack as JSON so it
 * travels with it: its <b>anchors</b> (shards left in mirror surfaces, which you can always step out of) and its
 * <b>trophies</b> (the reflections of what you beat inside, sent out as decoys), plus which anchor sneak-cast
 * steps out at and which trophy sneak-cast sends. Immutable: every change returns a new one.
 */
public record GlassCollection(List<Anchor> anchors, List<Trophy> trophies, String home, String decoy) {
    public static final GlassCollection EMPTY = new GlassCollection(List.of(), List.of(), "", "");
    /** The longest name an anchor takes. */
    public static final int MAX_NAME = 24;
    /** A trophy's saved creature is kept only under this size (longer: it's sent out as a plain one of its kind). */
    public static final int MAX_NBT = 16_000;

    public GlassCollection {
        anchors = List.copyOf(anchors);
        trophies = List.copyOf(trophies);
        home = home == null ? "" : home;
        decoy = decoy == null ? "" : decoy;
    }

    /**
     * A shard left in a mirror surface.
     *
     * @param key       stable id
     * @param name      the player's name for it ("" for none)
     * @param dimension the dimension's id
     */
    public record Anchor(String key, String name, String dimension, int x, int y, int z) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", key);
            if (!name.isEmpty()) m.put("name", name);
            m.put("dim", dimension);
            m.put("x", (double) x);
            m.put("y", (double) y);
            m.put("z", (double) z);
            return m;
        }

        static Anchor fromMap(Map<?, ?> m) {
            return new Anchor(str(m, "key"), str(m, "name"), str(m, "dim"), num(m, "x"), num(m, "y"), num(m, "z"));
        }
    }

    /**
     * The reflection something left when it was beaten in the glass.
     *
     * @param key  stable id
     * @param type its entity type ("minecraft:zombie")
     * @param name its name as a translation key, or a literal custom name (with {@code custom})
     * @param nbt  the creature as it was (SNBT, without its place or health), for a decoy that looks like it; "" if too big
     * @param boss whether it was a boss
     */
    public record Trophy(String key, String type, String name, boolean custom, String nbt, boolean boss) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", key);
            m.put("type", type);
            m.put("name", name);
            if (custom) m.put("custom", 1.0);
            if (!nbt.isEmpty()) m.put("nbt", nbt);
            if (boss) m.put("boss", 1.0);
            return m;
        }

        static Trophy fromMap(Map<?, ?> m) {
            return new Trophy(str(m, "key"), str(m, "type"), str(m, "name"), num(m, "custom") != 0, str(m, "nbt"), num(m, "boss") != 0);
        }

        /** The same trophy with its saved creature dropped if it's too big to keep. */
        public static Trophy of(String key, String type, String name, boolean custom, String nbt, boolean boss) {
            return new Trophy(key, type, name, custom, nbt == null || nbt.length() > MAX_NBT ? "" : nbt, boss);
        }
    }

    public boolean isEmpty() {
        return anchors.isEmpty() && trophies.isEmpty();
    }

    // --- anchors ---------------------------------------------------------------------------------

    /** Adds an anchor if there's room under {@code capacity}; the first becomes home. */
    public GlassCollection withAnchor(Anchor a, int capacity) {
        if (anchors.size() >= capacity) return this;
        List<Anchor> out = new ArrayList<>(anchors);
        out.add(a);
        return new GlassCollection(out, trophies, home.isEmpty() ? a.key() : home, decoy);
    }

    public GlassCollection withoutAnchor(String key) {
        List<Anchor> out = new ArrayList<>(anchors);
        out.removeIf(a -> a.key().equals(key));
        String h = home.equals(key) ? (out.isEmpty() ? "" : out.get(0).key()) : home;
        return new GlassCollection(out, trophies, h, decoy);
    }

    public GlassCollection renamed(String key, String name) {
        List<Anchor> out = new ArrayList<>();
        for (Anchor a : anchors) out.add(a.key().equals(key) ? new Anchor(a.key(), name, a.dimension(), a.x(), a.y(), a.z()) : a);
        return new GlassCollection(out, trophies, home, decoy);
    }

    public GlassCollection withHome(String key) {
        return anchor(key) == null ? this : new GlassCollection(anchors, trophies, key, decoy);
    }

    public Anchor anchor(String key) {
        for (Anchor a : anchors) if (a.key().equals(key)) return a;
        return null;
    }

    /** The anchor sneak-cast steps out at: home, or the first if home is gone; null with none. */
    public Anchor homeAnchor() {
        Anchor a = anchor(home);
        return a != null ? a : anchors.isEmpty() ? null : anchors.get(0);
    }

    /** A key past every one with this prefix, so a trophy that went never lends its key to a new one. */
    public String freshKey(String prefix) {
        int max = 0;
        List<String> keys = new ArrayList<>();
        for (Anchor a : anchors) keys.add(a.key());
        for (Trophy t : trophies) keys.add(t.key());
        for (String k : keys) {
            if (!k.startsWith(prefix)) continue;
            try {
                max = Math.max(max, Integer.parseInt(k.substring(prefix.length())));
            } catch (NumberFormatException ignored) {
                // a key of another shape
            }
        }
        return prefix + (max + 1);
    }

    // --- trophies --------------------------------------------------------------------------------

    /** Keeps a trophy; past {@code capacity} the oldest goes. The first becomes the decoy. With no room at all nothing is kept. */
    public GlassCollection withTrophy(Trophy t, int capacity) {
        if (capacity <= 0) return this;
        List<Trophy> out = new ArrayList<>(trophies);
        out.add(t);
        while (out.size() > capacity) out.remove(0);
        boolean kept = out.stream().anyMatch(x -> x.key().equals(decoy));
        return new GlassCollection(anchors, out, home, kept ? decoy : out.get(out.size() - 1).key());
    }

    public GlassCollection withoutTrophy(String key) {
        List<Trophy> out = new ArrayList<>(trophies);
        out.removeIf(t -> t.key().equals(key));
        String d = decoy.equals(key) ? (out.isEmpty() ? "" : out.get(out.size() - 1).key()) : decoy;
        return new GlassCollection(anchors, out, home, d);
    }

    public GlassCollection withDecoy(String key) {
        return trophy(key) == null ? this : new GlassCollection(anchors, trophies, home, key);
    }

    public Trophy trophy(String key) {
        for (Trophy t : trophies) if (t.key().equals(key)) return t;
        return null;
    }

    /** The trophy sneak-cast sends: the chosen one, or the newest; null with none. */
    public Trophy decoyTrophy() {
        Trophy t = trophy(decoy);
        return t != null ? t : trophies.isEmpty() ? null : trophies.get(trophies.size() - 1);
    }

    // --- saving ----------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> as = new ArrayList<>(), ts = new ArrayList<>();
        for (Anchor a : anchors) as.add(a.toMap());
        for (Trophy t : trophies) ts.add(t.toMap());
        m.put("anchors", as);
        m.put("trophies", ts);
        if (!home.isEmpty()) m.put("home", home);
        if (!decoy.isEmpty()) m.put("decoy", decoy);
        return Json.write(m);
    }

    public static GlassCollection fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Anchor> as = new ArrayList<>();
            List<Trophy> ts = new ArrayList<>();
            if (m.get("anchors") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> am) as.add(Anchor.fromMap(am));
            if (m.get("trophies") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> tm) ts.add(Trophy.fromMap(tm));
            return new GlassCollection(as, ts, str(m, "home"), str(m, "decoy"));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static String str(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v instanceof String s ? s : "";
    }

    private static int num(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v instanceof Number n ? (int) Math.round(n.doubleValue()) : 0;
    }
}
