package com.jams.relicforge.core.fortune;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Fortune relic carries (rf448), kept on its stack: the luck meter, the debt it has run up, its
 * charm case (copies of each charm found), the charms set, whether it borrows, and the shifts it has
 * rerolled. Pure and immutable: the runtime asks it what a moment comes to and saves what comes back.
 *
 * <p>The rules:
 * <ul>
 *   <li>A charm that's set bends its kind of chance by its grade's odds (sure in a Lucky Streak), spending
 *       luck ({@link #bend}).</li>
 *   <li>Short of luck, it borrows (if allowed) up to the debt cap: the shortfall is debt.</li>
 *   <li>Luck gained pays off debt first ({@link #gain}).</li>
 *   <li>While in debt, bad luck comes back ({@link #misfortune}): your crits and chances fail and blows at you
 *       land harder, the deeper the debt the likelier.</li>
 * </ul>
 */
public record Fortune(double luck, double debt, Map<String, Integer> found, List<String> slots, boolean borrow, int rerolled,
                      boolean kitted) {

    /** A new relic's: nothing yet (it's given its starter charms the first time it's read with a spec). */
    public static final Fortune EMPTY = new Fortune(0, 0, Map.of(), List.of(), true, 0, false);

    /** Debt's misfortune at the cap; at least {@link #MISFORTUNE_FLOOR} with any debt at all. */
    public static final double MISFORTUNE_AT_CAP = 0.3, MISFORTUNE_FLOOR = 0.05;
    /** Debt one level of experience pays off. */
    public static final int DEBT_PER_LEVEL = 10;

    public Fortune {
        luck = Math.max(0, luck);
        debt = Math.max(0, debt);
        Map<String, Integer> f = new LinkedHashMap<>();
        if (found != null) for (Map.Entry<String, Integer> e : found.entrySet()) {
            if (Charm.byId(e.getKey()) != null && e.getValue() != null && e.getValue() > 0) f.put(e.getKey(), e.getValue());
        }
        found = Collections.unmodifiableMap(f);
        List<String> s = new ArrayList<>();
        if (slots != null) for (String id : slots) if (f.containsKey(id) && !s.contains(id)) s.add(id);
        slots = List.copyOf(s);
    }

    // --- the case --------------------------------------------------------------------------------------------

    /** Copies of {@code charm} found. */
    public int copies(Charm charm) {
        return found.getOrDefault(charm.id(), 0);
    }

    /** {@code charm}'s grade (-1: not found). */
    public int grade(Charm charm) {
        return Charm.grade(copies(charm));
    }

    public boolean set(Charm charm) {
        return slots.contains(charm.id());
    }

    /** The set charm that bends {@code bend}, or null. */
    public Charm setFor(Charm.Bend bend) {
        for (String id : slots) {
            Charm c = Charm.byId(id);
            if (c != null && c.bend() == bend) return c;
        }
        return null;
    }

    /**
     * Fitted to {@code spec}: the starter charms given (once), luck and debt within their caps, and no more
     * charms set than it has slots (the first filled from the case if none is set yet).
     */
    public Fortune fitted(FortuneSpec spec) {
        Map<String, Integer> f = new LinkedHashMap<>(found);
        List<String> s = new ArrayList<>(slots);
        boolean kit = kitted;
        if (!kit) {
            for (Charm c : Charm.starter()) f.merge(c.id(), 1, Integer::sum);
            for (Charm c : Charm.starter()) if (s.size() < spec.slots() && !s.contains(c.id())) s.add(c.id());
            kit = true;
        }
        while (s.size() > spec.slots()) s.remove(s.size() - 1);
        return new Fortune(Math.min(luck, spec.maxLuck()), Math.min(debt, spec.debtCap()), f, s, borrow, rerolled, kit);
    }

    /** One more copy of {@code charm} in the case; set in a free slot if it's new and one is free. */
    public Fortune withFound(Charm charm, FortuneSpec spec) {
        Map<String, Integer> f = new LinkedHashMap<>(found);
        boolean fresh = !f.containsKey(charm.id());
        f.merge(charm.id(), 1, Integer::sum);
        List<String> s = new ArrayList<>(slots);
        if (fresh && s.size() < spec.slots()) s.add(charm.id());
        return new Fortune(luck, debt, f, s, borrow, rerolled, kitted);
    }

    /** {@code charm} set in slot {@code slot} (moved there if it sat in another), or the slot cleared with null. */
    public Fortune withSlot(int slot, Charm charm, FortuneSpec spec) {
        if (slot < 0 || slot >= spec.slots()) return this;
        List<String> s = new ArrayList<>(slots);
        while (s.size() <= slot) s.add("");
        if (charm != null) {
            if (copies(charm) <= 0) return this;
            int at = s.indexOf(charm.id());
            if (at >= 0) s.set(at, s.get(slot));
            s.set(slot, charm.id());
        } else {
            s.set(slot, "");
        }
        s.removeIf(String::isEmpty);
        return new Fortune(luck, debt, found, s, borrow, rerolled, kitted);
    }

    public Fortune withBorrow(boolean on) {
        return new Fortune(luck, debt, found, slots, on, rerolled, kitted);
    }

    public Fortune withLuck(double l) {
        return new Fortune(l, debt, found, slots, borrow, rerolled, kitted);
    }

    public Fortune withDebt(double d) {
        return new Fortune(luck, d, found, slots, borrow, rerolled, kitted);
    }

    public Fortune withReroll() {
        return new Fortune(0, debt, found, slots, borrow, rerolled + 1, kitted);
    }

    // --- luck ------------------------------------------------------------------------------------------------

    /** {@code amount} of luck: debt is paid off first, the rest fills the meter up to its size. */
    public Fortune gain(double amount, FortuneSpec spec) {
        if (amount <= 0) return this;
        double pay = Math.min(debt, amount);
        return new Fortune(Math.min(spec.maxLuck(), luck + amount - pay), debt - pay, found, slots, borrow, rerolled, kitted);
    }

    /** What a bend came to: whether it bent, and the fortune after (luck spent, debt run up). */
    public record Bent(boolean bent, boolean borrowed, Fortune after) {
        static Bent no(Fortune f) {
            return new Bent(false, false, f);
        }
    }

    /**
     * Whether the set charm bending {@code bend} turns this moment, given a uniform {@code roll} in [0,1).
     * It must be set, win its odds (sure while {@code streaking}), and be paid for: from luck, or, short of
     * it and allowed to borrow, partly in debt up to the cap.
     */
    public Bent bend(Charm.Bend bend, FortuneSpec spec, double roll, boolean streaking) {
        Charm c = setFor(bend);
        if (c == null) return Bent.no(this);
        int grade = grade(c);
        if (roll >= spec.chance(c, grade, streaking)) return Bent.no(this);
        return pay(spec.cost(c, grade), spec);
    }

    /** Pays {@code cost} luck, borrowing what's short if it may; no bend if it can't. */
    public Bent pay(int cost, FortuneSpec spec) {
        if (luck >= cost) return new Bent(true, false, withLuck(luck - cost));
        double shortfall = cost - luck;
        if (!borrow || debt + shortfall > spec.debtCap()) return Bent.no(this);
        return new Bent(true, true, new Fortune(0, debt + shortfall, found, slots, borrow, rerolled, kitted));
    }

    /** The chance that debt turns a moment against you: none out of debt, climbing to {@link #MISFORTUNE_AT_CAP}. */
    public double misfortune(FortuneSpec spec) {
        if (debt <= 0) return 0;
        double share = spec.debtCap() <= 0 ? 1 : Math.min(1, debt / spec.debtCap());
        return Math.max(MISFORTUNE_FLOOR, MISFORTUNE_AT_CAP * share);
    }

    /** Levels of experience that pay off all the debt. */
    public int levelsToClear() {
        return (int) Math.ceil(debt / DEBT_PER_LEVEL);
    }

    /** Pays off {@code levels} levels' worth of debt. */
    public Fortune payWithLevels(int levels) {
        return withDebt(Math.max(0, debt - levels * (double) DEBT_PER_LEVEL));
    }

    // --- finding charms --------------------------------------------------------------------------------------

    /** What died, for which charm it leaves: its kind, by what can be read off it. */
    public record Quarry(boolean monster, boolean animal, boolean flier, boolean boss, boolean facsimile) {}

    /** A kill's chance to turn up a charm: the relic's find chance, half again for a Facsimile, sure for a boss. */
    public static double findChance(FortuneSpec spec, Quarry q) {
        if (q.boss()) return 1;
        return spec.findChance() * (q.facsimile() ? 1.5 : 1);
    }

    /**
     * Which charm a kill turns up: monsters lean to horseshoes, cat's eyes and coins, animals to rabbit's
     * feet and clovers, fliers to wishbones. A Rare relic only finds the starter three.
     */
    public static Charm pick(FortuneSpec spec, Quarry q, SeededRandom rng) {
        List<Charm> pool = new ArrayList<>(spec.fabled() ? List.of(Charm.values()) : Charm.starter());
        return rng.pickWeighted(pool, c -> switch (c) {
            case RABBIT_FOOT -> q.animal() ? 6 : 2;
            case HORSESHOE -> q.monster() ? 5 : 2;
            case FOUR_LEAF_CLOVER -> q.animal() ? 5 : 2;
            case LUCKY_COIN -> q.monster() ? 3 : 1;
            case CATS_EYE -> q.monster() || q.boss() ? 2 : 1;
            case WISHBONE -> q.flier() ? 4 : q.boss() ? 2 : 1;
        });
    }

    // --- saving ----------------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("luck", Math.round(luck * 100) / 100.0);
        m.put("debt", Math.round(debt * 100) / 100.0);
        Map<String, Object> f = new LinkedHashMap<>();
        found.forEach((k, v) -> f.put(k, (double) v));
        m.put("found", f);
        m.put("slots", new ArrayList<Object>(slots));
        m.put("borrow", borrow);
        m.put("rerolled", (double) rerolled);
        m.put("kitted", kitted);
        return Json.write(m);
    }

    public static Fortune fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Map<String, Integer> f = new LinkedHashMap<>();
            if (m.get("found") instanceof Map<?, ?> fm) {
                for (Map.Entry<?, ?> e : fm.entrySet()) if (e.getValue() instanceof Number n) f.put(String.valueOf(e.getKey()), n.intValue());
            }
            List<String> s = new ArrayList<>();
            if (m.get("slots") instanceof List<?> l) for (Object o : l) s.add(String.valueOf(o));
            return new Fortune(num(m, "luck"), num(m, "debt"), f, s, !Boolean.FALSE.equals(m.get("borrow")), (int) num(m, "rerolled"),
                    Boolean.TRUE.equals(m.get("kitted")));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static double num(Map<String, Object> m, String key) {
        return m.get(key) instanceof Number n ? n.doubleValue() : 0;
    }
}
