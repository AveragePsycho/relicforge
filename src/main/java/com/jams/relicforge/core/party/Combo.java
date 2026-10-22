package com.jams.relicforge.core.party;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A cross-casting combo (Crews, G12A): one Crew-mate's {@code first} damage kind and another's {@code second} on the same
 * target within {@link CrewRules#COMBO_WINDOW} set off {@code effect}. Kinds are the mod's damage kinds (cold, shock,
 * scalding, gale...), the element's own damage, so a datapack element with a like's damage joins in. Data: one file per
 * combo under {@code data/<ns>/crew_combo/}.
 *
 * @param ordered only first-then-second counts; otherwise either way round
 * @param power   damage as a multiple of the blow that set it off ({@link CrewRules#comboDamage})
 * @param radius  how far round the target it reaches (blocks); 0 for the target alone
 * @param colour  its flash, as 0xRRGGBB
 */
public record Combo(String id, String first, String second, boolean ordered, String effect, double power, double radius, int colour) {
    /** What a combo can do once it fires. */
    public static final Set<String> EFFECTS = Set.of("shatter", "chain", "blaze", "burst", "wither", "stagger", "implode", "rend");

    public Combo {
        first = first.toLowerCase(Locale.ROOT);
        second = second.toLowerCase(Locale.ROOT);
        effect = effect.toLowerCase(Locale.ROOT);
        if (!EFFECTS.contains(effect)) throw new IllegalArgumentException("unknown combo effect " + effect);
        if (first.equals(second)) throw new IllegalArgumentException("a combo needs two different kinds");
    }

    /** Whether {@code earlier} then {@code later} sets this off. */
    public boolean matches(String earlier, String later) {
        if (first.equals(earlier) && second.equals(later)) return true;
        return !ordered && first.equals(later) && second.equals(earlier);
    }

    /** The combo {@code earlier} then {@code later} sets off, or null; ordered combos win over either-way ones. */
    public static Combo find(List<Combo> combos, String earlier, String later) {
        if (earlier == null || later == null || earlier.equals(later)) return null;
        Combo loose = null;
        for (Combo c : combos) {
            if (!c.matches(earlier, later)) continue;
            if (c.ordered) return c;
            if (loose == null) loose = c;
        }
        return loose;
    }
}
