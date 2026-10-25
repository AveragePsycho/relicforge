package com.jams.relicforge.core;

import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.List;

/** Shared by the cornerstone tests: a relic built from named entries, and the ranks cornerstones roll at. */
final class CornerstoneFixtures {
    private CornerstoneFixtures() {}

    static final List<Rarity> TIERS = List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC);

    static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                             List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }
}
