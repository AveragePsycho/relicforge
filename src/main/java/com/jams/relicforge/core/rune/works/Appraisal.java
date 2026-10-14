package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What an Appraise port lets through (Runeworks step 4, rf353): gear that hits its mark. The bar (30% to 100%, set on
 * the port's Works page) is how good a roll must be; what's framed on the port's block says which rolls count.
 *
 * <ul>
 *   <li>A framed artifact: every affix it carries must be on the piece, each rolled at least the bar.</li>
 *   <li>A framed relic: a relic must carry each of its payloads, motifs, modifiers and elements, at a potency at least
 *       the bar of the natural range.</li>
 *   <li>Framed elements (a relic shard's affinity): the piece must be of one of them (an artifact's element or an
 *       affix's, a relic's elements).</li>
 *   <li>Nothing framed: an artifact's affixes must average at least the bar, a relic's potency reach it.</li>
 * </ul>
 * Each framed artifact or relic is its own mark, and hitting any one passes; elements apply on top. A Cull port passes
 * exactly what an Appraise port with the same frames would hold back, so the two close a loop between them.
 */
public final class Appraisal {
    private Appraisal() {}

    public static final double MIN_BAR = 0.3, MAX_BAR = 1.0, DEFAULT_BAR = 0.8, STEP = 0.05;

    /** What the port is told to look for. */
    public record Mark(double bar, List<ArtifactGenome> artifacts, List<RelicGenome> relics, Set<String> elements) {
        public Mark {
            bar = Math.max(MIN_BAR, Math.min(MAX_BAR, bar));
            artifacts = List.copyOf(artifacts);
            relics = List.copyOf(relics);
            elements = Set.copyOf(elements);
        }
    }

    public static double bar(String setting) {
        try {
            return setting == null ? DEFAULT_BAR : Math.max(MIN_BAR, Math.min(MAX_BAR, Double.parseDouble(setting)));
        } catch (NumberFormatException e) {
            return DEFAULT_BAR;
        }
    }

    public static boolean hits(ArtifactGenome g, Mark m) {
        if (!m.elements().isEmpty() && !ofElement(g, m.elements())) return false;
        if (m.artifacts().isEmpty()) return m.relics().isEmpty() && mean(g) >= m.bar() - 1e-9;
        for (ArtifactGenome t : m.artifacts()) if (carries(g, t, m.bar())) return true;
        return false;
    }

    public static boolean hits(RelicGenome g, Mark m) {
        if (!m.elements().isEmpty() && g.elements().stream().noneMatch(m.elements()::contains)) return false;
        if (Etching.potencyShare(g.potency()) < m.bar() - 1e-9) return false;
        if (m.relics().isEmpty()) return m.artifacts().isEmpty();
        for (RelicGenome t : m.relics()) {
            if (g.payloads().containsAll(t.payloads()) && g.motifs().containsAll(t.motifs()) && g.modifiers().containsAll(t.modifiers())
                    && g.elements().containsAll(t.elements())) return true;
        }
        return false;
    }

    /** Every non-flaw affix of the template on the piece, each rolled at least {@code bar}. */
    private static boolean carries(ArtifactGenome g, ArtifactGenome template, double bar) {
        boolean any = false;
        for (ArtifactGenome.Affix want : template.affixes()) {
            if (want.id().startsWith(ArtifactAffix.FLAW_PREFIX)) continue;
            any = true;
            ArtifactGenome.Affix have = null;
            for (ArtifactGenome.Affix a : g.affixes()) if (a.id().equals(want.id())) have = a;
            if (have == null || Etching.mean(have.rolls()) < bar - 1e-9) return false;
        }
        return any;
    }

    private static boolean ofElement(ArtifactGenome g, Set<String> elements) {
        if (elements.contains(g.element())) return true;
        for (ArtifactGenome.Affix a : g.affixes()) if (!a.element().isEmpty() && elements.contains(a.element())) return true;
        return false;
    }

    /** An artifact's affixes' mean roll, flaws aside (its base and material rolls when it has no affixes). */
    public static double mean(ArtifactGenome g) {
        List<Double> rolls = new ArrayList<>();
        for (ArtifactGenome.Affix a : g.affixes()) if (!a.id().startsWith(ArtifactAffix.FLAW_PREFIX)) rolls.addAll(a.rolls());
        if (rolls.isEmpty()) {
            rolls.addAll(g.baseRolls());
            rolls.addAll(g.materialRolls());
        }
        return Etching.mean(rolls);
    }
}
