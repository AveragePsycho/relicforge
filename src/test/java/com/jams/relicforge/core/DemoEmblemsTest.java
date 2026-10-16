package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.emblem.DemoEmblems;
import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.emblem.Purpose;
import com.jams.relicforge.core.emblem.PurposeTable;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Emblems step 5: the demo emblems the command and the test tab hand out. */
class DemoEmblemsTest {
    @Test
    void everyPurposeGetsAFullBindableDemo() throws Exception {
        AxisPool pool = DefaultAxisPool.create();
        RelicGenerator gen = new RelicGenerator(pool);
        PurposeTable t = EmblemTest.shipped();
        for (Purpose p : t.all()) {
            for (int count : new int[] {2, 4, 6}) {
                List<RelicGenome> gs = DemoEmblems.pick(gen, t, pool, p.id(), count, Rarity.RARE, 77);
                assertEquals(count, gs.size(), p.id() + " x" + count);
                assertNull(EmblemRules.refusal(gs, p.id(), t, pool), p.id());
                assertEquals(count, new HashSet<>(gs.stream().map(RelicGenome::seed).toList()).size(), "all different");
                assertTrue(gs.get(0).isActive(), p.id() + ": the first one casts");
                assertEquals(gs.stream().map(RelicGenome::seed).toList(),
                        DemoEmblems.pick(gen, t, pool, p.id(), count, Rarity.RARE, 77).stream().map(RelicGenome::seed).toList(), "same seed, same relics");
            }
        }
    }
}
