package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Something that can go into a brew (rf106): an item and what it lends. Datapack-defined
 * ({@code relicforge/reagent/<id>.json}, written by {@code tools/gen_reagents.py}), except essences, which
 * come from relic shards ({@link #essence}).
 *
 * @param id         the reagent's id
 * @param item       the item it is ("minecraft:glowstone_dust"), or "" for an essence
 * @param aspects    aspect id to weight per item (see {@link Aspects}); about 1 is a normal dose
 * @param element    the element it carries ("" for none): flavours the brew and calls for the altar with another
 * @param rarity     the rank it lends the brew (null for none): the brew is the rank of its highest reagent
 * @param toxicity   toxicity per item
 * @param fineness   where the mortar's band sits for it, 0 (coarse) to 1 (fine)
 * @param bloom      the crucible's hue at which it should go in, 0 to 1
 * @param volatility how much it makes the crucible foam, 0 to 1
 * @param base       the base it is, or null (a base gives the brew its liquid and lends nothing else)
 */
public record Reagent(String id, String item, Map<String, Double> aspects, String element, Rarity rarity, double toxicity,
                      double fineness, double bloom, double volatility, Base base) {

    public Reagent {
        Objects.requireNonNull(id);
        item = Objects.requireNonNullElse(item, "");
        aspects = Map.copyOf(aspects);
        element = Objects.requireNonNullElse(element, "");
        fineness = clamp(fineness);
        bloom = clamp(bloom);
        volatility = clamp(volatility);
        toxicity = Math.max(0, toxicity);
    }

    public boolean isBase() {
        return base != null;
    }

    public double aspect(String id) {
        return aspects.getOrDefault(id, 0.0);
    }

    /** Toxicity of an essence by rank. */
    static final double[] ESSENCE_TOXICITY = {2, 3, 4, 6, 8};

    /**
     * A relic shard ground into essence: its element (if it carries one) and its rank, a little potency, and a
     * bloom at the element's own hue.
     */
    public static Reagent essence(String element, Rarity rarity) {
        String el = Objects.requireNonNullElse(element, "");
        Map<String, Double> aspects = new LinkedHashMap<>();
        aspects.put(Aspects.POTENCY, 0.5 + 0.25 * rarity.ordinal());
        return new Reagent("essence/" + (el.isEmpty() ? "pure" : el) + "/" + rarity.id(), "", aspects, el, rarity,
                ESSENCE_TOXICITY[rarity.ordinal()], 0.85, Elements.hue(el), Elements.volatility(el), null);
    }

    /** A reagent from its JSON. Throws {@link IllegalArgumentException} for a bad entry. */
    public static Reagent read(String id, Map<String, Object> m) {
        Base base = null;
        if (m.get("base") != null) {
            base = Base.byId(String.valueOf(m.get("base")));
            if (base == null) throw new IllegalArgumentException(id + ": unknown base " + m.get("base"));
        }
        String item = String.valueOf(m.getOrDefault("item", ""));
        if (item.isEmpty() || !item.contains(":")) throw new IllegalArgumentException(id + ": needs an item id like minecraft:sugar");
        Map<String, Double> aspects = new LinkedHashMap<>();
        if (m.get("aspects") instanceof Map<?, ?> a) {
            for (Map.Entry<?, ?> e : a.entrySet()) {
                String k = String.valueOf(e.getKey());
                if (!Aspects.known(k)) throw new IllegalArgumentException(id + ": unknown aspect " + k);
                if (!(e.getValue() instanceof Number n)) throw new IllegalArgumentException(id + ": aspect " + k + " needs a number");
                aspects.put(k, n.doubleValue());
            }
        }
        if (aspects.isEmpty() && base == null) throw new IllegalArgumentException(id + ": lends no aspects");
        Rarity rarity = null;
        if (m.get("rarity") != null) {
            try {
                rarity = Rarity.byId(String.valueOf(m.get("rarity")));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(id + ": unknown rarity " + m.get("rarity"));
            }
        }
        String element = String.valueOf(m.getOrDefault("element", ""));
        return new Reagent(id, item, aspects, element, rarity, num(m, "toxicity", 1), num(m, "fineness", 0.5),
                num(m, "bloom", element.isEmpty() ? 0.5 : Elements.hue(element)), num(m, "volatility", Elements.volatility(element)), base);
    }

    private static double num(Map<String, Object> m, String key, double fallback) {
        return m.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
