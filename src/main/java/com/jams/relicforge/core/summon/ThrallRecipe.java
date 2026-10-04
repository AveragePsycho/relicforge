package com.jams.relicforge.core.summon;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How the next thrall is put together from an ossuary: one remains as the body, and grafts, each a
 * slot filled from another remains (see {@link Grafting} for which grafts take).
 *
 * @param base   index of the body's remains in the ossuary, or -1 for "the newest"
 * @param grafts the grafts, at most one per slot (a growth graft may repeat with different donors)
 */
public record ThrallRecipe(int base, List<Graft> grafts) {
    public static final ThrallRecipe NONE = new ThrallRecipe(-1, List.of());

    /** One graft: {@code slot} (head, arm_l, arm_r, leg_l, leg_r, skin, growth) taken from remains {@code donor}. */
    public record Graft(String slot, int donor) {}

    public ThrallRecipe {
        grafts = List.copyOf(grafts);
    }

    public boolean none() {
        return base < 0 && grafts.isEmpty();
    }

    /** Which remains is the body, given the ossuary holds {@code size}. */
    public int baseIn(int size) {
        return base >= 0 && base < size ? base : size - 1;
    }

    /** The same recipe after the oldest remains left: every index one lower, anything that pointed at it dropped. */
    public ThrallRecipe shifted() {
        List<Graft> g = new ArrayList<>();
        for (Graft x : grafts) if (x.donor() > 0) g.add(new Graft(x.slot(), x.donor() - 1));
        return new ThrallRecipe(base > 0 ? base - 1 : -1, g);
    }

    /** Drops anything pointing past an ossuary of {@code size}. */
    public ThrallRecipe within(int size) {
        List<Graft> g = new ArrayList<>();
        for (Graft x : grafts) if (x.donor() >= 0 && x.donor() < size) g.add(x);
        return new ThrallRecipe(base < size ? base : -1, g);
    }

    /** The recipe with {@code slot} taken from {@code donor} (replacing any graft in that slot but growths). */
    public ThrallRecipe withGraft(String slot, int donor) {
        List<Graft> g = new ArrayList<>();
        for (Graft x : grafts) if (slot.equals(Grafting.GROWTH) || !x.slot().equals(slot)) g.add(x);
        g.add(new Graft(slot, donor));
        return new ThrallRecipe(base, g);
    }

    public ThrallRecipe withoutGraft(String slot) {
        List<Graft> g = new ArrayList<>();
        for (Graft x : grafts) if (!x.slot().equals(slot)) g.add(x);
        return new ThrallRecipe(base, g);
    }

    public ThrallRecipe withBase(int b) {
        return new ThrallRecipe(b, grafts);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("base", (double) base);
        List<Object> gs = new ArrayList<>();
        for (Graft g : grafts) gs.add(List.of(g.slot(), (double) g.donor()));
        m.put("grafts", gs);
        return m;
    }

    public static ThrallRecipe fromMap(Map<?, ?> m) {
        int base = m.get("base") instanceof Number n ? n.intValue() : -1;
        List<Graft> gs = new ArrayList<>();
        if (m.get("grafts") instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof List<?> p && p.size() == 2 && p.get(0) instanceof String s && p.get(1) instanceof Number d) {
                    gs.add(new Graft(s, d.intValue()));
                }
            }
        }
        return new ThrallRecipe(base, gs);
    }
}
