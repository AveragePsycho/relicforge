package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A swarm relic's colony (the Swarm cornerstone), kept on the relic stack so it travels with it: how many motes live,
 * what they ate since the last queen, the royal jelly toward the next one, the queens and which one reigns, and the
 * choices made on the panel (how many squads it splits into, which shape it takes).
 *
 * <p>Everything here is pure, so tests can prove the breeding rules: feeding grows motes up to the cap and fills the
 * jelly; a full jelly raises a queen with a trait from what was eaten most, or crosses two queens into a daughter.
 *
 * @param motes    living motes, 0 to the cap
 * @param eaten    food points eaten since the last queen was raised or crossed
 * @param jelly    royal jelly, 1.0 for one queen (only gathered once the rite keeps queens)
 * @param queens   the queens, in the order they came
 * @param reigning the reigning queen's index, or -1 for none
 * @param shape    the shape a sneak-cast takes ({@link SwarmSpec#SHIELD}...)
 * @param squads   how many squads to split into (1 to the rite's)
 * @param born     queens raised or bred so far (names their seeds)
 */
public record Colony(int motes, Map<Food, Integer> eaten, double jelly, List<Queen> queens, int reigning, String shape,
                     int squads, int born) {
    /** Food points a queen's jelly takes. */
    public static final int JELLY_COST = 40;

    public Colony {
        EnumMap<Food, Integer> e = new EnumMap<>(Food.class);
        if (eaten != null) eaten.forEach((k, v) -> {
            if (k != null && v != null && v > 0) e.put(k, v);
        });
        eaten = java.util.Collections.unmodifiableMap(e);
        queens = List.copyOf(queens == null ? List.of() : queens);
        motes = Math.max(0, motes);
        jelly = Math.max(0, Math.min(1, jelly));
        reigning = reigning >= 0 && reigning < queens.size() ? reigning : (queens.isEmpty() ? -1 : 0);
        shape = shape == null ? "" : shape;
        squads = Math.max(1, squads);
        born = Math.max(0, born);
    }

    /** A new colony, as the relic hatches it. */
    public static Colony fresh(SwarmSpec spec) {
        String shape = spec.shapeList().isEmpty() ? "" : spec.shapeList().get(0);
        return new Colony(spec.start(), Map.of(), 0, List.of(), -1, shape, 1, 0);
    }

    /** This colony under {@code spec}: motes, squads, queens and shape kept within what the rite allows. */
    public Colony within(SwarmSpec spec) {
        List<Queen> qs = queens.size() > spec.queens() ? queens.subList(0, spec.queens()) : queens;
        List<String> shapes = spec.shapeList();
        String s = shapes.contains(shape) ? shape : shapes.isEmpty() ? "" : shapes.get(0);
        return new Colony(Math.min(motes, spec.cap()), eaten, spec.queens() > 0 ? jelly : 0, qs, reigning, s,
                Math.min(squads, spec.squads()), born);
    }

    /** The reigning queen, or null. */
    public Queen queen() {
        return reigning >= 0 ? queens.get(reigning) : null;
    }

    /** The reigning queen's level in {@code t} (0 with no queen): the swarm's own. */
    public int trait(Trait t) {
        Queen q = queen();
        return q == null ? 0 : q.level(t);
    }

    public double fullness(SwarmSpec spec) {
        return spec.cap() <= 0 ? 0 : Math.min(1, motes / (double) spec.cap());
    }

    // --- feeding ----------------------------------------------------------------------------------------

    /** Motes {@code bites} of {@code food} grow: its worth, double the favourite, more with Fecund and the brood. */
    public int growth(Food food, int bites, SwarmSpec spec) {
        double g = food.motes * bites * (food == spec.species().favourite ? 2 : 1);
        g *= 1 + 0.5 * trait(Trait.FECUND);
        if (spec.brood()) g *= 1.5;
        return (int) Math.max(bites > 0 ? 1 : 0, Math.round(g));
    }

    /** The colony after eating {@code bites} of {@code food}. */
    public Colony fed(Food food, int bites, SwarmSpec spec) {
        if (bites <= 0) return this;
        EnumMap<Food, Integer> e = new EnumMap<>(Food.class);
        e.putAll(eaten);
        int points = food.motes * bites * (food == spec.species().favourite ? 2 : 1);
        e.merge(food, points, Integer::sum);
        double j = spec.queens() > 0 ? jelly + points * (spec.brood() ? 1.5 : 1.0) / JELLY_COST : 0;
        return new Colony(Math.min(spec.cap(), motes + growth(food, bites, spec)), e, j, queens, reigning, shape, squads, born);
    }

    /** {@code n} motes died (stinging, shielding, scattered blows). */
    public Colony lost(int n) {
        return n <= 0 ? this : new Colony(motes - n, eaten, jelly, queens, reigning, shape, squads, born);
    }

    /** Motes come back (a squad home again, a brood joining). */
    public Colony gained(int n, SwarmSpec spec) {
        return n <= 0 ? this : new Colony(Math.min(spec.cap(), motes + n), eaten, jelly, queens, reigning, shape, squads, born);
    }

    /** Recovering on its own: one mote, while it's under what it starts with. */
    public Colony recovered(SwarmSpec spec) {
        return motes >= spec.start() ? this : new Colony(motes + 1, eaten, jelly, queens, reigning, shape, squads, born);
    }

    /** Seconds between motes recovering on their own (Fecund shortens it). */
    public int recoverySeconds() {
        return Math.max(8, 30 - 7 * trait(Trait.FECUND));
    }

    // --- queens -----------------------------------------------------------------------------------------

    /** What it ate most since its last queen, or null if nothing. Ties go to the earlier food. */
    public Food dominant() {
        Food best = null;
        int most = 0;
        for (Food f : Food.values()) {
            int n = eaten.getOrDefault(f, 0);
            if (n > most) {
                most = n;
                best = f;
            }
        }
        return best;
    }

    /** Why a queen can't be raised now, or null if she can. */
    public String raiseWhy(SwarmSpec spec) {
        if (spec.queens() <= 0) return "no_queens";
        if (queens.size() >= spec.queens()) return "full";
        if (jelly < 1) return "jelly";
        if (dominant() == null) return "hungry";
        return null;
    }

    /** Why queens {@code a} and {@code b} can't be crossed now, or null if they can. */
    public String crossWhy(int a, int b, SwarmSpec spec) {
        if (spec.queens() <= 0) return "no_queens";
        if (a == b || a < 0 || b < 0 || a >= queens.size() || b >= queens.size()) return "pair";
        if (queens.size() >= spec.queens()) return "full";
        if (jelly < 1) return "jelly";
        return null;
    }

    /** The trait a queen raised now would carry: one of the dominant food's, picked by her seed. */
    public Trait raisedTrait(long relicSeed) {
        Food f = dominant();
        if (f == null) return null;
        return new SeededRandom(queenSeed(relicSeed)).fork("trait").pick(f.traits);
    }

    private long queenSeed(long relicSeed) {
        return relicSeed * 31 + 7919L * (born + 1);
    }

    /** A queen raised from what it ate (check {@link #raiseWhy} first): she reigns if none did, and the jelly and the tally start over. */
    public Colony raise(SwarmSpec spec, long relicSeed) {
        if (raiseWhy(spec) != null) return this;
        Queen q = new Queen(queenSeed(relicSeed), Map.of(raisedTrait(relicSeed), 1));
        return withQueen(q);
    }

    /** A daughter of queens {@code a} and {@code b} (check {@link #crossWhy} first); they stay. */
    public Colony cross(int a, int b, SwarmSpec spec, long relicSeed) {
        if (crossWhy(a, b, spec) != null) return this;
        return withQueen(Queen.cross(queens.get(a), queens.get(b), spec.traits(), queenSeed(relicSeed)));
    }

    private Colony withQueen(Queen q) {
        List<Queen> qs = new ArrayList<>(queens);
        qs.add(q);
        return new Colony(motes, Map.of(), 0, qs, reigning < 0 ? qs.size() - 1 : reigning, shape, squads, born + 1);
    }

    /** Queen {@code i} let go (the reign passes to the first left if it was hers). */
    public Colony released(int i) {
        if (i < 0 || i >= queens.size()) return this;
        List<Queen> qs = new ArrayList<>(queens);
        qs.remove(i);
        int r = reigning == i ? 0 : reigning > i ? reigning - 1 : reigning;
        return new Colony(motes, eaten, jelly, qs, qs.isEmpty() ? -1 : r, shape, squads, born);
    }

    public Colony reign(int i) {
        return i < 0 || i >= queens.size() ? this : new Colony(motes, eaten, jelly, queens, i, shape, squads, born);
    }

    public Colony withShape(String s) {
        return new Colony(motes, eaten, jelly, queens, reigning, s, squads, born);
    }

    public Colony withSquads(int n) {
        return new Colony(motes, eaten, jelly, queens, reigning, shape, n, born);
    }

    // --- saving -----------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("motes", (double) motes);
        Map<String, Object> e = new LinkedHashMap<>();
        eaten.forEach((k, v) -> e.put(k.id(), v.doubleValue()));
        m.put("eaten", e);
        m.put("jelly", jelly);
        List<Object> qs = new ArrayList<>();
        for (Queen q : queens) qs.add(q.toMap());
        m.put("queens", qs);
        m.put("reigning", (double) reigning);
        m.put("shape", shape);
        m.put("squads", (double) squads);
        m.put("born", (double) born);
        return Json.write(m);
    }

    /** The colony saved as {@code text}, or null if there is none (or it can't be read). */
    public static Colony fromJson(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            Map<String, Object> m = Json.parseObject(text);
            EnumMap<Food, Integer> eaten = new EnumMap<>(Food.class);
            if (m.get("eaten") instanceof Map<?, ?> e) e.forEach((k, v) -> {
                Food f = Food.byId(String.valueOf(k));
                if (f != null && v instanceof Number n) eaten.put(f, n.intValue());
            });
            List<Queen> qs = new ArrayList<>();
            if (m.get("queens") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> q) qs.add(Queen.fromMap(q));
            return new Colony(num(m, "motes"), eaten, m.get("jelly") instanceof Number j ? j.doubleValue() : 0, qs,
                    m.containsKey("reigning") ? num(m, "reigning") : -1, String.valueOf(m.getOrDefault("shape", "")),
                    num(m, "squads"), num(m, "born"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.intValue() : 0;
    }
}
