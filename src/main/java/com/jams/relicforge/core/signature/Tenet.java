package com.jams.relicforge.core.signature;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A signature that builds no stacks (rf119): what a relic carries instead of an affliction or a
 * blessing, so not every relic adds another counter to the stack display.
 * <ul>
 *   <li>{@link #BRAND}: a single on/off mark on what it hits, which does one thing while it lasts and
 *       may pay off when the branded creature dies;</li>
 *   <li>{@link #VOW}: a condition the bearer keeps for a reward, often with a price paid all the time;</li>
 *   <li>{@link #BOND}: counts something in the bearer's loadout and grows with it;</li>
 *   <li>{@link #LEGACY}: grows over the relic's life from a deed it tallies, saved on the item;</li>
 *   <li>{@link #IMPRINT} (rf120): leaves something in the world (a burning patch, a snare, a mine, a
 *       spring...) where a kill, a hit, a blow taken or the bearer's steps put it;</li>
 *   <li>{@link #AURA} (rf121): a small field always around the bearer, free and never switched off,
 *       doing what no payload does to what stands in it (attacks miss, healing fails, arrows turn).</li>
 * </ul>
 * Like a {@link com.jams.relicforge.core.rite.Rite} it is a kind and a bag of numbers and strings that
 * {@link Tenets} composes and explains, so new parts need no new fields, NBT or sync code.
 *
 * @param kind   brand, vow, bond, legacy, imprint or aura ("" for none)
 * @param params the kind's parts: numbers (Double) and strings only
 */
public record Tenet(String kind, Map<String, Object> params) {
    public static final String BRAND = "brand", VOW = "vow", BOND = "bond", LEGACY = "legacy", IMPRINT = "imprint",
            AURA = "aura";
    public static final List<String> KINDS = List.of(BRAND, VOW, BOND, LEGACY, IMPRINT, AURA);

    public static final Tenet NONE = new Tenet("", Map.of());

    public Tenet {
        kind = Objects.requireNonNullElse(kind, "");
        Map<String, Object> clean = new LinkedHashMap<>();
        if (params != null) {
            for (Map.Entry<String, Object> e : params.entrySet()) {
                if (e.getValue() instanceof Number n) clean.put(e.getKey(), n.doubleValue());
                else if (e.getValue() instanceof String s) clean.put(e.getKey(), s);
            }
        }
        params = Collections.unmodifiableMap(clean);
    }

    public boolean none() {
        return kind.isEmpty();
    }

    public boolean is(String k) {
        return kind.equals(k);
    }

    public double num(String key) {
        return params.get(key) instanceof Double d ? d : 0;
    }

    public String str(String key) {
        return params.get(key) instanceof String s ? s : "";
    }

    /** The Mythic twist, or "" for none. */
    public String twist() {
        return str("twist");
    }

    public String describe() {
        return kind + params;
    }
}
