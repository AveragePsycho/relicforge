package com.jams.relicforge.core.research;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf398): a worn title as an artifact piece, so its boon and quirk run through everything artifacts already
 * do (stats, relic modifiers and rules, gear rules), scaled by its rank like a charm of that rank. It sits in the
 * loadout as {@code "title<n>"}. Its boon only while its conduct is kept.
 */
public final class TitleProfile {
    private TitleProfile() {}

    public static final String BASE = "title", MATERIAL = "title";

    private static final ArtifactBase TITLE_BASE = new ArtifactBase(BASE, ArtifactKind.CHARM, 0, Rarity.COMMON, Map.of(), List.of(), List.of("Title"), Set.of());
    private static final ArtifactMaterial TITLE_MATERIAL = new ArtifactMaterial(MATERIAL, 0, Rarity.COMMON, Map.of(), List.of(),
            EnumSet.of(ArtifactCategory.TRINKET), Set.of(), List.of(), "", "", 0xD8B26A, List.of());

    /** New Leaf, Many Names: the piece with every stat it grants at half (its modifiers and rules as they are). */
    public static ArtifactProfile halved(ArtifactProfile p) {
        return scaled(p, 0.5);
    }

    /** The piece with every stat it grants times {@code by} (New Leaf, Hollow's quirks: Odd Habits, Every Quirk Twice). */
    public static ArtifactProfile scaled(ArtifactProfile p, double by) {
        Map<String, Double> stats = new LinkedHashMap<>();
        p.stats().forEach((k, v) -> stats.put(k, v * by));
        List<ArtifactProfile.Rolled> affixes = new ArrayList<>();
        for (ArtifactProfile.Rolled r : p.affixes()) {
            List<ArtifactProfile.Line> lines = new ArrayList<>();
            for (ArtifactProfile.Line l : r.stats()) lines.add(new ArtifactProfile.Line(l.stat(), l.value() * by));
            affixes.add(new ArtifactProfile.Rolled(r.affix(), r.element(), lines, r.modifiers(), r.rules()));
        }
        return new ArtifactProfile(p.genome(), p.base(), p.material(), p.numbers(), stats, p.implicits(), affixes, p.relicBook(),
                p.gearRules(), p.setKey(), p.sigils(), p.trait(), p.alloy());
    }

    /** Null when its theme is gone (a datapack removed it). */
    public static ArtifactProfile of(Title t, TitleTheme theme, boolean boonAwake) {
        if (theme == null) return null;
        Map<String, ArtifactAffix> affixes = new LinkedHashMap<>();
        List<ArtifactAffix> carried = new ArrayList<>();
        if (boonAwake && t.boon() >= 0 && t.boon() < theme.boons().size()) carried.add(theme.boons().get(t.boon()));
        for (int q : t.quirks()) if (q >= 0 && q < theme.quirks().size()) carried.add(theme.quirks().get(q).affix());
        long seed = Seeds.ofString(t.key());
        SeededRandom r = new SeededRandom(seed).fork("rolls");
        List<ArtifactGenome.Affix> rolled = new ArrayList<>();
        for (ArtifactAffix a : carried) {
            affixes.put(a.id(), a);
            List<Double> rolls = new ArrayList<>();
            for (int i = 0; i < a.stats().size(); i++) rolls.add(r.nextDouble());
            rolled.add(new ArtifactGenome.Affix(a.id(), "", rolls));
        }
        ArtifactPool pool = new ArtifactPool(Map.of(BASE, TITLE_BASE), Map.of(MATERIAL, TITLE_MATERIAL), affixes, Map.of());
        ArtifactGenome g = new ArtifactGenome(seed, t.rank(), Quality.FINE, ArtifactKind.CHARM, BASE, MATERIAL, "", List.of(), List.of(),
                rolled, t.name());
        return ArtifactProfile.of(g, pool);
    }
}
