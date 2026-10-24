package com.jams.relicforge.core.warband;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Warband relic's company (cornerstone 33, core.rite.WarbandRite), kept on its stack: the soldiers serving it, the
 * names of those who fell (a fallen soldier is gone for good), the standing order and formation, and where the company
 * holds (the banner, Fabled up). Pure and immutable.
 *
 * @param soldiers   in the order they joined
 * @param fallen     names of the dead, newest last, at most {@link #MAX_FALLEN}
 * @param order      {@link #HOLD}, {@link #ADVANCE} or {@link #GUARD}
 * @param formation  one of {@link Formation#IDS}
 * @param dim        the hold point's dimension ("" for none)
 * @param yaw        the way the company faces at the hold point (degrees)
 * @param recruited  soldiers ever taken in (names are drawn from this)
 */
public record Roster(List<Soldier> soldiers, List<String> fallen, String order, String formation, String dim, int x, int y, int z, float yaw,
                     int recruited) {

    public static final String HOLD = "hold", ADVANCE = "advance", GUARD = "guard";
    public static final List<String> ORDERS = List.of(GUARD, HOLD, ADVANCE);
    public static final int MAX_FALLEN = 10;
    public static final Roster EMPTY = new Roster(List.of(), List.of(), GUARD, Formation.LOOSE, "", 0, 0, 0, 0, 0);

    /**
     * One soldier.
     *
     * @param id   its UUID
     * @param name the name it serves under
     * @param kind its entity type id
     * @param xp   experience from fighting (veterans keep it)
     */
    public record Soldier(String id, String name, String kind, int xp) {
        public Soldier {
            name = name == null ? "?" : name;
            kind = kind == null ? "" : kind;
            xp = Math.max(0, xp);
        }

        public Rank rank() {
            return Rank.of(xp);
        }
    }

    public Roster {
        soldiers = soldiers == null ? List.of() : List.copyOf(soldiers);
        List<String> f = new ArrayList<>(fallen == null ? List.of() : fallen);
        while (f.size() > MAX_FALLEN) f.remove(0);
        fallen = List.copyOf(f);
        order = ORDERS.contains(order) ? order : GUARD;
        formation = Formation.IDS.contains(formation) ? formation : Formation.LOOSE;
        dim = dim == null ? "" : dim;
        recruited = Math.max(0, recruited);
    }

    public boolean hasPoint() {
        return !dim.isEmpty();
    }

    public int size() {
        return soldiers.size();
    }

    public int indexOf(String id) {
        for (int i = 0; i < soldiers.size(); i++) if (soldiers.get(i).id().equals(id)) return i;
        return -1;
    }

    /** With a new soldier (if there's room under {@code max}). */
    public Roster recruit(String id, String name, String kind, int max) {
        if (indexOf(id) >= 0 || soldiers.size() >= max) return this;
        List<Soldier> s = new ArrayList<>(soldiers);
        s.add(new Soldier(id, name, kind, 0));
        return new Roster(s, fallen, order, formation, dim, x, y, z, yaw, recruited + 1);
    }

    /** Without soldier {@code id}; with {@code died} its name joins the fallen. */
    public Roster lost(String id, boolean died) {
        int i = indexOf(id);
        if (i < 0) return this;
        List<Soldier> s = new ArrayList<>(soldiers);
        Soldier gone = s.remove(i);
        List<String> f = new ArrayList<>(fallen);
        if (died) f.add(gone.name());
        return new Roster(s, f, order, formation, dim, x, y, z, yaw, recruited);
    }

    public Roster gained(String id, int xp) {
        int i = indexOf(id);
        if (i < 0 || xp <= 0) return this;
        List<Soldier> s = new ArrayList<>(soldiers);
        Soldier o = s.get(i);
        s.set(i, new Soldier(o.id(), o.name(), o.kind(), o.xp() + xp));
        return new Roster(s, fallen, order, formation, dim, x, y, z, yaw, recruited);
    }

    public Roster ordered(String order) {
        return new Roster(soldiers, fallen, order, formation, dim, x, y, z, yaw, recruited);
    }

    public Roster formed(String formation) {
        return new Roster(soldiers, fallen, order, formation, dim, x, y, z, yaw, recruited);
    }

    /** Holds (or advances on) a point now. */
    public Roster at(String dim, int x, int y, int z, float yaw, String order) {
        return new Roster(soldiers, fallen, order, formation, dim, x, y, z, yaw, recruited);
    }

    /** The company cut down to {@code max} (the newest leave first), after a rarity change. */
    public Roster fitted(int max) {
        return soldiers.size() <= max ? this
                : new Roster(soldiers.subList(0, Math.max(0, max)), fallen, order, formation, dim, x, y, z, yaw, recruited);
    }

    public String toJson() {
        List<Object> s = new ArrayList<>();
        for (Soldier k : soldiers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", k.id());
            m.put("name", k.name());
            m.put("kind", k.kind());
            m.put("xp", (double) k.xp());
            s.add(m);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("soldiers", s);
        m.put("fallen", new ArrayList<Object>(fallen));
        m.put("order", order);
        m.put("formation", formation);
        m.put("dim", dim);
        m.put("x", (double) x);
        m.put("y", (double) y);
        m.put("z", (double) z);
        m.put("yaw", (double) yaw);
        m.put("recruited", (double) recruited);
        return Json.write(m);
    }

    public static Roster fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Soldier> s = new ArrayList<>();
            if (m.get("soldiers") instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> k && k.get("id") instanceof String id) {
                        s.add(new Soldier(id, str(k.get("name")), str(k.get("kind")), k.get("xp") instanceof Number n ? n.intValue() : 0));
                    }
                }
            }
            List<String> f = new ArrayList<>();
            if (m.get("fallen") instanceof List<?> l) for (Object o : l) f.add(String.valueOf(o));
            return new Roster(s, f, str(m.get("order")), str(m.get("formation")), str(m.get("dim")), (int) num(m, "x"), (int) num(m, "y"),
                    (int) num(m, "z"), (float) num(m, "yaw"), (int) num(m, "recruited"));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static double num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.doubleValue() : 0;
    }
}
