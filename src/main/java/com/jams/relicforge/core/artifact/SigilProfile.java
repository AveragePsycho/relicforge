package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * What one sigil stone does (rf270), worked out from its genome and the pool: its stat lines (scaled by the
 * stone's rank, twists included), the costs a Blighted one carries (never scaled), the modifiers and rules it
 * lends the wearer's relics, and the gear rules it runs itself. Pure, so a loose stone's tooltip, the anvil and
 * the runtime agree.
 *
 * @param element the element "{element}" means: the stone's own, else the piece it's set in
 */
public record SigilProfile(SigilGenome genome, SigilDef def, String element, List<ArtifactProfile.Line> stats,
                           List<ArtifactProfile.Line> costs, List<ProfileModifier> modifiers, List<MotifRule> gearRules,
                           List<MotifRule> relicRules, List<SigilDef.Twist> twists) {

    /** Null when the sigil is gone from the pool (a datapack removed it). */
    public static SigilProfile of(SigilGenome g, ArtifactPool pool, String hostElement) {
        SigilDef def = pool.sigil(g.id()).orElse(null);
        if (def == null) return null;
        String e = !g.element().isEmpty() ? g.element() : hostElement == null ? "" : hostElement;
        double scale = ArtifactProfile.rarityScale(g.rarity());
        List<ArtifactProfile.Line> stats = new ArrayList<>();
        for (int i = 0; i < def.stats().size(); i++) {
            StatLine s = def.stats().get(i);
            stats.add(new ArtifactProfile.Line(s.resolve(e), s.value(ArtifactGenome.roll(g.rolls(), i), scale)));
        }
        List<ArtifactProfile.Line> costs = new ArrayList<>();
        for (StatLine s : def.costs()) costs.add(new ArtifactProfile.Line(s.resolve(e), s.value(0.5, 1)));
        List<ProfileModifier> mods = new ArrayList<>(ArtifactProfile.resolveModifiers(def.modifiers(), e));
        List<MotifRule> gear = new ArrayList<>(ArtifactProfile.resolveRules(def.gearRules(), e));
        List<MotifRule> relic = new ArrayList<>(ArtifactProfile.resolveRules(def.relicRules(), e));
        List<SigilDef.Twist> twists = new ArrayList<>();
        for (SigilGenome.Twist t : g.twists()) {
            SigilDef.Twist tw = def.twist(t.id()).orElse(null);
            if (tw == null) continue;
            twists.add(tw);
            for (int i = 0; i < tw.stats().size(); i++) {
                StatLine s = tw.stats().get(i);
                stats.add(new ArtifactProfile.Line(s.resolve(e), s.value(ArtifactGenome.roll(t.rolls(), i), scale)));
            }
            mods.addAll(ArtifactProfile.resolveModifiers(tw.modifiers(), e));
            gear.addAll(ArtifactProfile.resolveRules(tw.gearRules(), e));
            relic.addAll(ArtifactProfile.resolveRules(tw.relicRules(), e));
        }
        return new SigilProfile(g, def, e, stats, costs, mods, gear, relic, twists);
    }

    /** Every stat it grants, costs included (a cost is a negative line). */
    public List<ArtifactProfile.Line> allStats() {
        List<ArtifactProfile.Line> out = new ArrayList<>(stats);
        out.addAll(costs);
        return out;
    }

    /** "Quaking Sigil of the Colossus": twist words first, then the sigil's name. */
    public String name() {
        StringBuilder b = new StringBuilder();
        for (SigilDef.Twist t : twists) b.append(t.word()).append(' ');
        b.append(ArtifactNames.fill(def.name(), element));
        return b.toString();
    }

    /**
     * The relic its gear rules fire as: the stone's own rank (a Mythic stone hits like a Mythic relic in any
     * piece) and its element. Rule damage is a share of what a relic of that rank deals.
     */
    public RelicGenome relic() {
        List<String> elements = element.isEmpty() ? List.of() : List.of(element);
        return new RelicGenome(genome.seed(), genome.rarity(), 1, 1.0, "touch", "", List.of(), List.of(), List.of(), elements,
                List.of(), List.of(), name(), com.jams.relicforge.core.role.Roles.DEFAULT, "", "",
                com.jams.relicforge.core.signature.Signature.NONE);
    }
}
