package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One sigil a sigil stone can carry (rf269): a single-use embeddable that sets into an artifact's sigil socket and
 * lends it something stronger and stranger than an affix. Written in the artifact effect language (stat lines,
 * relic modifiers, gear rules and relic rules), plus:
 * <ul>
 *   <li>{@code invoke} rules: gear rules with {@code "when": "invoke"} fire when the wearer presses Invoke Sigil
 *       (held pieces on a plain press, worn pieces and trinkets sneaking), aimed at what they look at;</li>
 *   <li>a {@code power}: a behaviour of its own the rule language can't say ({@link #POWERS}; "grow": the weapon
 *       grows at will);</li>
 *   <li>{@code twists}: variations a stone rolls on top (none below Rare, one at Rare and Fabled, two at Mythic),
 *       each lending its word to the stone's name;</li>
 *   <li>{@code costs}: for Blighted sigils, the price, as stat lines that never shrink with rank. Every Blighted
 *       sigil worn also counts as a Mark ({@code Sigils.marks}).</li>
 * </ul>
 * File: {@code relicforge/artifact/sigil/<id>.json}.
 *
 * @param name   what the sigil is called ("Colossus": "Sigil of the Colossus")
 * @param tint   the stone's colour (its glyph glows in its rank's)
 * @param power  "" for none, else one of {@link #POWERS}
 */
public record SigilDef(String id, String name, int weight, Rarity minRarity, boolean blighted, Set<ArtifactCategory> categories,
                       Set<ArtifactKind> kinds, int tint, List<StatLine> stats, List<ProfileModifier> modifiers,
                       List<MotifRule> gearRules, List<MotifRule> relicRules, String power, Map<String, Object> powerParams,
                       List<StatLine> costs, List<Twist> twists) {

    /** Powers with a runtime of their own (sigil.SigilPowers). */
    public static final Set<String> POWERS = Set.of("grow");

    public SigilDef {
        categories = Set.copyOf(categories);
        kinds = Set.copyOf(kinds);
        stats = List.copyOf(stats);
        modifiers = List.copyOf(modifiers);
        gearRules = List.copyOf(gearRules);
        relicRules = List.copyOf(relicRules);
        power = power == null ? "" : power;
        powerParams = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(powerParams));
        costs = List.copyOf(costs);
        twists = List.copyOf(twists);
    }

    /**
     * A variation a stone may roll: its own lines and rules, added to the sigil's.
     *
     * @param word the word it lends the stone's name ("Quaking")
     */
    public record Twist(String id, String word, int weight, List<StatLine> stats, List<ProfileModifier> modifiers,
                        List<MotifRule> gearRules, List<MotifRule> relicRules) {
        public Twist {
            stats = List.copyOf(stats);
            modifiers = List.copyOf(modifiers);
            gearRules = List.copyOf(gearRules);
            relicRules = List.copyOf(relicRules);
        }
    }

    public boolean fits(ArtifactKind k) {
        return categories.contains(k.category) && (kinds.isEmpty() || kinds.contains(k));
    }

    public java.util.Optional<Twist> twist(String id) {
        for (Twist t : twists) if (t.id().equals(id)) return java.util.Optional.of(t);
        return java.util.Optional.empty();
    }

    /** Whether it can be invoked at will (an invoke rule, or a power that answers the press). */
    public boolean invokes() {
        if (power.equals("grow")) return true;
        for (MotifRule r : gearRules) if (r.when().equals(INVOKE)) return true;
        return false;
    }

    /** The trigger Invoke Sigil fires. */
    public static final String INVOKE = "invoke";

    /** A power's number, or the fallback. */
    public double param(String key, double fallback) {
        return powerParams.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }

    /** Whether "{element}" appears anywhere, so a stone of it rolls an element. */
    public boolean elemental() {
        for (StatLine s : stats) if (s.elemental()) return true;
        for (ProfileModifier m : modifiers) if (ArtifactProfile.mentionsElement(m.scope())) return true;
        for (MotifRule r : gearRules) if (ArtifactProfile.mentionsElement(r.scope()) || mentions(r)) return true;
        for (MotifRule r : relicRules) if (ArtifactProfile.mentionsElement(r.scope()) || mentions(r)) return true;
        return name.contains("{Element}");
    }

    private static boolean mentions(MotifRule r) {
        for (var a : r.actions()) for (Object v : a.params().values()) if (v instanceof String s && s.contains("{element}")) return true;
        return false;
    }
}
