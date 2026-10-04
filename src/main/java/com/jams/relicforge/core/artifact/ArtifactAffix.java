package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One affix an artifact can roll. Three kinds, all in the same effect language as relics:
 * <ul>
 *   <li>{@link Kind#STAT}: stat lines ("+3 Intellect", "+6% fire power");</li>
 *   <li>{@link Kind#RELIC}: profile modifiers and rules for the wearer's relics, scoped by relic
 *       tags ("bolts fire +1 projectile", "fire relics' stacks last longer");</li>
 *   <li>{@link Kind#GEAR}: rules for the piece itself (a blade that roots on hit, a cuirass that
 *       throws attackers back when struck).</li>
 * </ul>
 * "{element}" anywhere (stats, scope tags) stands for the piece's element, or one the affix rolls
 * for itself. File: {@code relicforge/artifact/affix/<id>.json}.
 *
 * @param categories which artifact categories it rolls on
 * @param kinds      narrower: only these kinds (empty for every kind in its categories)
 * @param prefix     the name word it lends before the noun ("Keen"), or ""
 * @param suffix     the phrase it lends after ("of Embers"), or ""
 */
public record ArtifactAffix(String id, Kind kind, int weight, Rarity minRarity, Set<ArtifactCategory> categories,
                            Set<ArtifactKind> kinds, List<StatLine> stats, List<ProfileModifier> modifiers,
                            List<MotifRule> rules, String prefix, String suffix) {
    public enum Kind {
        STAT, RELIC, GEAR;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return STAT;
        }
    }

    public ArtifactAffix {
        categories = Set.copyOf(categories);
        kinds = Set.copyOf(kinds);
        stats = List.copyOf(stats);
        modifiers = List.copyOf(modifiers);
        rules = List.copyOf(rules);
    }

    public boolean fits(ArtifactKind k, Rarity r) {
        return r.atLeast(minRarity) && categories.contains(k.category) && (kinds.isEmpty() || kinds.contains(k));
    }

    /** Flaw ids start "flaw_": the forge workshop adds them for poor work; they never roll on their own. */
    public static final String FLAW_PREFIX = "flaw_";

    public boolean flaw() {
        return id.startsWith(FLAW_PREFIX);
    }

    /** Whether "{element}" appears anywhere, so it needs an element. */
    public boolean elemental() {
        for (StatLine s : stats) if (s.elemental()) return true;
        for (ProfileModifier m : modifiers) if (ArtifactProfile.mentionsElement(m.scope())) return true;
        for (MotifRule r : rules) if (ArtifactProfile.mentionsElement(r.scope())) return true;
        return prefix.contains("{Element}") || suffix.contains("{Element}");
    }
}
