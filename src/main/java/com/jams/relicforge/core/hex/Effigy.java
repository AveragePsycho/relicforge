package com.jams.relicforge.core.hex;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One effigy on a Hexcraft relic's shelf (core.hex.Hex), or a lock in its pouch waiting to be made into one: what it's
 * of, what it's made of, and how much wear it has left.
 *
 * @param target   the creature's UUID ("" for a place)
 * @param kind     the creature's type id (for sympathy and its name)
 * @param name     what it's called (its custom name, or its kind's), shown on the panel
 * @param grade    what it's made of: {@link #LOCK} (a lock or shaving from a hit), {@link #TOOTH} (snipped up close) or
 *                 {@link #BLOOD} (taken from a creature near death); a place's is always blood
 * @param boss     made from a boss: short-lived
 * @param player   made from a player: weak and wears through fast
 * @param charges  charges left (an act spends some; at none it falls apart)
 * @param expires  game time it crumbles at (0: never)
 * @param place    an effigy of a place (Mythic): {@code dim}, {@code x}, {@code y}, {@code z} and {@code radius} say where
 */
public record Effigy(String target, String kind, String name, int grade, boolean boss, boolean player, int charges, long expires,
                     boolean place, String dim, int x, int y, int z, int radius) {

    public static final int LOCK = 0, TOOTH = 1, BLOOD = 2;
    public static final String[] GRADES = {"lock", "tooth", "blood"};
    /** An effigy's own link by grade (times the relic's). */
    public static final double[] GRADE_LINK = {0.5, 0.75, 1.0};
    /** Charges by grade before the relic's multiplier; a boss's, a player's and a place's are fixed. */
    public static final int[] GRADE_CHARGES = {6, 9, 12};
    public static final int BOSS_CHARGES = 3, PLAYER_CHARGES = 2, PLACE_CHARGES = 6;
    /** Ticks a boss's effigy (and its lock) lasts, and a place's. */
    public static final long BOSS_TICKS = 20 * 90, PLACE_TICKS = 20 * 600;

    public Effigy {
        target = target == null ? "" : target;
        kind = kind == null ? "" : kind;
        name = name == null ? "" : name;
        grade = Math.max(LOCK, Math.min(BLOOD, grade));
        charges = Math.max(0, charges);
        dim = dim == null ? "" : dim;
    }

    /** A lock of a creature, taken now (game time {@code now}). */
    public static Effigy lock(String target, String kind, String name, int grade, boolean boss, boolean player, long now) {
        return new Effigy(target, kind, name, grade, boss, player, 0, boss ? now + BOSS_TICKS : 0, false, "", 0, 0, 0, 0);
    }

    /** An effigy of the ground at {@code x, y, z} in {@code dim}, made now. */
    public static Effigy place(String dim, int x, int y, int z, int radius, long now) {
        return new Effigy("", "", "", BLOOD, false, false, PLACE_CHARGES, now + PLACE_TICKS, true, dim, x, y, z, radius);
    }

    /** This lock made into an effigy for a relic of {@code spec}, at game time {@code now}. */
    public Effigy made(HexSpec spec, long now) {
        int c = boss ? BOSS_CHARGES : player ? PLAYER_CHARGES : (int) Math.max(1, Math.round(GRADE_CHARGES[grade] * spec.chargeMult()));
        long until = boss ? (expires > 0 ? expires : now + BOSS_TICKS) : 0;
        return new Effigy(target, kind, name, grade, boss, player, c, until, false, dim, x, y, z, radius);
    }

    /** Its link on a relic of {@code spec}: its grade's, times the relic's; a player's is halved. */
    public double link(HexSpec spec) {
        return GRADE_LINK[grade] * spec.link() * (player ? 0.5 : 1);
    }

    public boolean expired(long now) {
        return expires > 0 && now >= expires;
    }

    public Effigy spent(int cost) {
        return new Effigy(target, kind, name, grade, boss, player, charges - cost, expires, place, dim, x, y, z, radius);
    }

    /** Whether this is of the same creature (or the same spot) as {@code o}. */
    public boolean sameAs(Effigy o) {
        if (place || o.place) return place && o.place && dim.equals(o.dim) && x == o.x && y == o.y && z == o.z;
        return target.equals(o.target);
    }

    Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("target", target);
        m.put("kind", kind);
        m.put("name", name);
        m.put("grade", (double) grade);
        if (boss) m.put("boss", true);
        if (player) m.put("player", true);
        m.put("charges", (double) charges);
        if (expires > 0) m.put("expires", (double) expires);
        if (place) {
            m.put("place", true);
            m.put("dim", dim);
            m.put("x", (double) x);
            m.put("y", (double) y);
            m.put("z", (double) z);
            m.put("radius", (double) radius);
        }
        return m;
    }

    static Effigy fromMap(Map<?, ?> m) {
        return new Effigy(str(m, "target"), str(m, "kind"), str(m, "name"), (int) num(m, "grade"), Boolean.TRUE.equals(m.get("boss")),
                Boolean.TRUE.equals(m.get("player")), (int) num(m, "charges"), (long) num(m, "expires"), Boolean.TRUE.equals(m.get("place")),
                str(m, "dim"), (int) num(m, "x"), (int) num(m, "y"), (int) num(m, "z"), (int) num(m, "radius"));
    }

    private static String str(Map<?, ?> m, String key) {
        return m.get(key) instanceof String s ? s : "";
    }

    private static double num(Map<?, ?> m, String key) {
        return m.get(key) instanceof Number n ? n.doubleValue() : 0;
    }
}
