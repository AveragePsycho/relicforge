package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Set;

/** Relics rolled from the default pool, the same for every test. */
public final class TestRelics {
    private static final RelicGenerator GEN = new RelicGenerator(DefaultAxisPool.create());

    private TestRelics() {}

    /** The relic the default pool rolls at {@code r} from {@code seed}. */
    public static RelicGenome relic(Rarity r, long seed) {
        return GEN.generate(r, Seeds.mix(seed), Set.of());
    }
}
