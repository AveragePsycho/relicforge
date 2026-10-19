package com.jams.relicforge.core.umbral;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What an Umbral relic's shadow keeps (Fabled up): item stacks and whole living creatures, and which creature rises
 * next. The item keeps it as JSON on the relic stack, so the hold travels with the relic; the game's own data for each
 * stack and creature rides along as an opaque string. Immutable: every change returns a new hold.
 *
 * @param items     stacks, oldest first
 * @param creatures creatures, oldest first
 * @param ready     the key of the creature a sneak-cast raises ("" for the first one able to)
 */
public record ShadowHold(List<Item> items, List<Kept> creatures, String ready) {
    public static final ShadowHold EMPTY = new ShadowHold(List.of(), List.of(), "");

    /**
     * A stack kept in the shadow.
     *
     * @param id     the item's registry id
     * @param count  how many
     * @param name   its translation key
     * @param custom its custom name ("" for none)
     * @param data   the stack as the game saves it
     */
    public record Item(String id, int count, String name, String custom, String data) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("count", (double) count);
            m.put("name", name);
            if (!custom.isEmpty()) m.put("custom", custom);
            m.put("data", data);
            return m;
        }

        static Item fromMap(Map<?, ?> m) {
            return new Item(str(m, "id"), (int) num(m, "count", 1), str(m, "name"), str(m, "custom"), str(m, "data"));
        }
    }

    /**
     * A creature kept in the shadow.
     *
     * @param key       its own key in the hold (stays the same while it's out and back)
     * @param type      its entity type id
     * @param name      its type's translation key
     * @param custom    its own name ("" for none)
     * @param health    its health when it last sank
     * @param maxHealth its max health
     * @param kills     what it has killed while serving (its bond, {@link UmbralSpec#bond})
     * @param data      the creature as the game saves it
     * @param out       the live servant's UUID while it serves ("" while it's in the hold)
     * @param restUntil game time before which it can't rise (it fell)
     */
    public record Kept(String key, String type, String name, String custom, double health, double maxHealth, int kills, String data,
                       String out, long restUntil) {
        public boolean isOut() {
            return !out.isEmpty();
        }

        public boolean rested(long now) {
            return now >= restUntil;
        }

        public Kept sentOut(String uuid) {
            return new Kept(key, type, name, custom, health, maxHealth, kills, data, uuid, restUntil);
        }

        /** Back in the hold, as it is now. */
        public Kept back(double health, String data, long restUntil) {
            return new Kept(key, type, name, custom, health, maxHealth, kills, data, "", restUntil);
        }

        public Kept withKill() {
            return new Kept(key, type, name, custom, health, maxHealth, kills + 1, data, out, restUntil);
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", key);
            m.put("type", type);
            m.put("name", name);
            if (!custom.isEmpty()) m.put("custom", custom);
            m.put("health", health);
            m.put("max", maxHealth);
            if (kills > 0) m.put("kills", (double) kills);
            m.put("data", data);
            if (!out.isEmpty()) m.put("out", out);
            if (restUntil > 0) m.put("rest", (double) restUntil);
            return m;
        }

        static Kept fromMap(Map<?, ?> m) {
            return new Kept(str(m, "key"), str(m, "type"), str(m, "name"), str(m, "custom"), num(m, "health", 1), num(m, "max", 1),
                    (int) num(m, "kills", 0), str(m, "data"), str(m, "out"), (long) num(m, "rest", 0));
        }
    }

    public ShadowHold {
        items = List.copyOf(items);
        creatures = List.copyOf(creatures);
        ready = ready == null ? "" : ready;
    }

    public boolean isEmpty() {
        return items.isEmpty() && creatures.isEmpty();
    }

    /** Keeps a stack, if there's room under {@code capacity}; null when there isn't. */
    public ShadowHold withItem(Item item, int capacity) {
        if (items.size() >= capacity) return null;
        List<Item> out = new ArrayList<>(items);
        out.add(item);
        return new ShadowHold(out, creatures, ready);
    }

    public ShadowHold withoutItem(int index) {
        if (index < 0 || index >= items.size()) return this;
        List<Item> out = new ArrayList<>(items);
        out.remove(index);
        return new ShadowHold(out, creatures, ready);
    }

    /** Keeps a creature, if there's room under {@code capacity}; null when there isn't. */
    public ShadowHold withCreature(Kept kept, int capacity) {
        if (creatures.size() >= capacity) return null;
        List<Kept> out = new ArrayList<>(creatures);
        out.add(kept);
        return new ShadowHold(items, out, ready);
    }

    /** The creature under {@code key} replaced (or, with null, let go). */
    public ShadowHold with(String key, Kept kept) {
        List<Kept> out = new ArrayList<>();
        for (Kept k : creatures) {
            if (!k.key().equals(key)) out.add(k);
            else if (kept != null) out.add(kept);
        }
        return new ShadowHold(items, out, kept == null && ready.equals(key) ? "" : ready);
    }

    public ShadowHold withReady(String key) {
        return new ShadowHold(items, creatures, key);
    }

    public Kept creature(String key) {
        for (Kept k : creatures) if (k.key().equals(key)) return k;
        return null;
    }

    /** The creature serving as {@code uuid}, or null. */
    public Kept servingAs(String uuid) {
        for (Kept k : creatures) if (k.out().equals(uuid)) return k;
        return null;
    }

    /** What a sneak-cast raises now: the ready one if it can rise, else the first that can, else null. */
    public Kept next(long now) {
        Kept r = creature(ready);
        if (r != null && !r.isOut() && r.rested(now)) return r;
        for (Kept k : creatures) if (!k.isOut() && k.rested(now)) return k;
        return null;
    }

    /** Whether more creatures are kept than {@code capacity} allows (a relic that lost tiers): only the first ones answer. */
    public ShadowHold within(int items, int creatures) {
        List<Item> is = this.items.size() > items ? this.items.subList(0, Math.max(0, items)) : this.items;
        List<Kept> cs = this.creatures.size() > creatures ? this.creatures.subList(0, Math.max(0, creatures)) : this.creatures;
        return new ShadowHold(is, cs, ready);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> is = new ArrayList<>(), cs = new ArrayList<>();
        for (Item i : items) is.add(i.toMap());
        for (Kept k : creatures) cs.add(k.toMap());
        m.put("items", is);
        m.put("creatures", cs);
        if (!ready.isEmpty()) m.put("ready", ready);
        return Json.write(m);
    }

    public static ShadowHold fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Item> is = new ArrayList<>();
            List<Kept> cs = new ArrayList<>();
            if (m.get("items") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> im) is.add(Item.fromMap(im));
            if (m.get("creatures") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> cm) cs.add(Kept.fromMap(cm));
            return new ShadowHold(is, cs, m.get("ready") instanceof String r ? r : "");
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static String str(Map<?, ?> m, String key) {
        return m.get(key) instanceof String s ? s : "";
    }

    private static double num(Map<?, ?> m, String key, double fallback) {
        return m.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }
}
