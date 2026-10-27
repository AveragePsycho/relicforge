package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.core.stats.Attribute;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a reagent lends a brew (alchemy, rf106). Every aspect is one of:
 * <ul>
 *   <li>a <b>blessing facet</b> or an <b>affliction facet</b> ({@link SignatureParts}): stacks on whoever the
 *       brew touches, worked by the same code as relic signatures;</li>
 *   <li>a <b>reserve</b>: mana, stamina or health, restored at once with a short tail;</li>
 *   <li>an <b>elixir</b>: one of the six attributes, or mana_regen, stamina_regen, status_resist, raised for a while;</li>
 *   <li><b>cleanse</b>: strips afflictions and the mod's crowd control;</li>
 *   <li>an <b>oddity</b>: water breathing, night vision, fire resistance, shrink or grow.</li>
 * </ul>
 * Special aspects never become effects: {@link #CORRUPT} (Hive Ichor) makes the brew corrupt ({@link BlightBrews}); {@link #INVERT} (a fermented eye) turns every facet in the brew
 * into its opposite, and {@link #POTENCY} (essences) strengthens everything a little.
 */
public final class Aspects {
    private Aspects() {}

    public enum Kind { BLESSING, AFFLICTION, RESERVE, ELIXIR, CLEANSE, ODDITY, SPECIAL }

    public static final String MANA = "mana", STAMINA = "stamina", HEALTH = "health";
    public static final List<String> RESERVES = List.of(MANA, STAMINA, HEALTH);
    public static final String MANA_REGEN = "mana_regen", STAMINA_REGEN = "stamina_regen", STATUS_RESIST = "status_resist";
    public static final List<String> DERIVED_ELIXIRS = List.of(MANA_REGEN, STAMINA_REGEN, STATUS_RESIST);
    public static final String CLEANSE = "cleanse";
    /** Blightward and Hive Taint ({@link BlightBrews}): oddities, the second only ever put there by corruption. */
    public static final String BLIGHTWARD = "blightward", TAINT = "taint";
    /** Nether/End step 8 (design 4b.2): Between, from dragon's breath: blows sometimes slip you out from under them. */
    public static final String BETWEEN = "between";
    public static final List<String> ODDITIES = List.of("water_breathing", "night_vision", "fire_resist", "shrink", "grow", BLIGHTWARD, TAINT, BETWEEN);
    /** Corruption (Hive Ichor, {@link BlightBrews}) never becomes an effect itself: it makes the brew corrupt. */
    public static final String INVERT = "invert", POTENCY = "potency", CORRUPT = "corrupt";

    /** Each facet's opposite, both ways (bleed and doom have none). */
    public static final Map<String, String> OPPOSITE;

    static {
        Map<String, String> m = new HashMap<>();
        String[][] pairs = {{"mend", "rot"}, {"ward", "expose"}, {"fervor", "weaken"}, {"quicken", "slow"}, {"keen", "falter"},
                {"shell", "shred"}, {"poise", "anchor"}, {"thirst", "leech"}, {"radiance", "sting"}, {"spite", "sour"},
                {CORRUPT, BLIGHTWARD}}; // a fermented eye turns a corrupt brew into a ward against the Blight
        for (String[] p : pairs) {
            m.put(p[0], p[1]);
            m.put(p[1], p[0]);
        }
        OPPOSITE = Map.copyOf(m);
    }

    private static final Map<String, Kind> KINDS;
    static {
        Map<String, Kind> m = new HashMap<>();
        for (String f : SignatureParts.BLESSING_FACETS) m.put(f, Kind.BLESSING);
        for (String f : SignatureParts.AFFLICTION_FACETS) m.put(f, Kind.AFFLICTION);
        for (String r : RESERVES) m.put(r, Kind.RESERVE);
        for (Attribute a : Attribute.values()) m.put(a.id(), Kind.ELIXIR);
        for (String d : DERIVED_ELIXIRS) m.put(d, Kind.ELIXIR);
        m.put(CLEANSE, Kind.CLEANSE);
        for (String o : ODDITIES) m.put(o, Kind.ODDITY);
        m.put(INVERT, Kind.SPECIAL);
        m.put(POTENCY, Kind.SPECIAL);
        m.put(CORRUPT, Kind.SPECIAL);
        KINDS = Map.copyOf(m);
    }

    /** The aspect's kind, or null for an unknown id. */
    public static Kind kind(String aspect) {
        return KINDS.get(aspect);
    }

    public static boolean known(String aspect) {
        return KINDS.containsKey(aspect);
    }

    public static boolean facet(String aspect) {
        Kind k = kind(aspect);
        return k == Kind.BLESSING || k == Kind.AFFLICTION;
    }

    /** Every aspect that can become an effect, in a stable order. */
    public static Set<String> effects() {
        Set<String> out = new LinkedHashSet<>();
        for (Map.Entry<String, Kind> e : KINDS.entrySet()) if (e.getValue() != Kind.SPECIAL) out.add(e.getKey());
        return out;
    }

    /** "status_resist" reads as "Status Resist". */
    public static String title(String aspect) {
        StringBuilder sb = new StringBuilder();
        for (String w : aspect.split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }
}
