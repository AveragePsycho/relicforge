package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.fusion.Ascension;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Apotheosis Engine (fabled-mythic/apotheosis-engine): its crucible, its numbers, and what a rising keeps. */
class ApotheosisTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    /** A crucible 9 across outside (7 inside), its floor at y 0, walls from y 1 up {@code h} rows, keystone south. */
    private static WorksTest.World crucible(int h) {
        WorksTest.World w = new WorksTest.World();
        w.box(-4, 0, -4, 4, h, 4, 2).clear(-3, 1, -3, 3, h, 3);
        return w;
    }

    @Test
    void aCrucibleIsATallSquareTubeOnAFloor() {
        WorksTest.World w = crucible(20);
        Shapes.Shape s = Shapes.find(ModuleKind.APOTHEOSIS, w, new Cell(0, 1, 4), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(49 * 20, s.space().size());
        assertEquals(7 * 7 * 20, s.size());
        assertArrayEquals(new int[] {7, 20}, Shapes.crucibleSize(s));
        assertEquals(2, s.tier());
        assertEquals("crucible_side", Shapes.find(ModuleKind.APOTHEOSIS, w, new Cell(0, 1, 4), Side.UP).problem());
        assertEquals("crucible_short", Shapes.find(ModuleKind.APOTHEOSIS, crucible(19), new Cell(0, 1, 4), Side.SOUTH).problem());
        // Carved too high: no floor under the inside there.
        assertEquals("crucible_floor", Shapes.find(ModuleKind.APOTHEOSIS, w, new Cell(0, 5, 4), Side.SOUTH).problem());
        // A gap in a wall corner low down breaks it.
        w.kinds.remove(new Cell(4, 3, 4));
        assertFalse(Shapes.find(ModuleKind.APOTHEOSIS, w, new Cell(0, 1, 4), Side.SOUTH).ok());
        // Something standing inside does too.
        WorksTest.World full = crucible(20).put(0, 10, 0, com.jams.relicforge.core.rune.works.Terrain.Kind.SOLID);
        assertEquals("crucible_inside", Shapes.find(ModuleKind.APOTHEOSIS, full, new Cell(0, 1, 4), Side.SOUTH).problem());
        // Rows past 40 don't count.
        assertEquals(7 * 7 * 40, Shapes.find(ModuleKind.APOTHEOSIS, crucible(48), new Cell(0, 1, 4), Side.SOUTH).size());
    }

    @Test
    void theNumbersAreTheAgreedOnes() {
        assertEquals(1, GrandRules.essence(Rarity.COMMON));
        assertEquals(9, GrandRules.essence(Rarity.RARE));
        assertEquals(27, GrandRules.essence(Rarity.FABLED));
        assertEquals(Rarity.FABLED, GrandRules.ascendsTo(Rarity.RARE));
        assertEquals(Rarity.MYTHIC, GrandRules.ascendsTo(Rarity.FABLED));
        assertNull(GrandRules.ascendsTo(Rarity.UNCOMMON));
        assertNull(GrandRules.ascendsTo(Rarity.MYTHIC));
        // Jams 3C: twice the first draft.
        assertEquals(240, GrandRules.essenceNeed(Rarity.FABLED));
        assertEquals(800, GrandRules.essenceNeed(Rarity.MYTHIC));
        assertEquals(240_000 * GrandRules.COST, GrandRules.manaNeed(Rarity.FABLED), 1e-9);
        assertEquals(1_200_000 * GrandRules.COST, GrandRules.manaNeed(Rarity.MYTHIC), 1e-9);
        // Size buys time: about 50 minutes for a Fabled at the smallest, half that at the largest.
        assertEquals(50, GrandRules.manaNeed(Rarity.FABLED) / GrandRules.drawRate(Rarity.FABLED, 7 * 7 * 20) / 60, 0.5);
        assertEquals(2, GrandRules.drawRate(Rarity.MYTHIC, 13 * 13 * 40) / GrandRules.drawRate(Rarity.MYTHIC, 980), 1e-9);
        assertEquals(0, GrandRules.renders(3));
        assertEquals(2, GrandRules.renders(4));
        assertEquals(0, GrandRules.octant(1, 0.01));
        assertEquals(2, GrandRules.octant(-0.01, 1));
        assertEquals(7, GrandRules.octant(1, -0.01));
        Map<String, Integer> lean = new HashMap<>(Map.of("element:fire", 3, "payload:burn", 1));
        assertEquals(lean, GrandRules.readLean(GrandRules.writeLean(lean)));
        assertEquals(1, GrandRules.lean(0));
        assertEquals(GrandRules.lean(GrandRules.LEAN_MOST), GrandRules.lean(99));
    }

    @Test
    void aRisenRelicKeepsWhatItHadAndFillsItsNewSlots() {
        int fire = 0, tries = 0;
        for (long seed = 0; seed < 400; seed++) {
            RelicGenome g = generator.generate(Rarity.RARE, Seeds.mix(seed), Set.of());
            RelicGenome up = Ascension.ascend(g, Map.of("element:fire", 6), seed, pool);
            assertNotNull(up);
            assertEquals(Rarity.FABLED, up.rarity());
            assertNull(CoreTestSupport.firstIncoherence(pool, up), "seed " + seed);
            assertEquals(g.seed(), up.seed());
            assertEquals(g.name(), up.name());
            assertEquals(g.level(), up.level());
            assertEquals(g.delivery(), up.delivery());
            assertEquals(g.roles(), up.roles());
            assertEquals(g.signature(), up.signature());
            assertTrue(up.payloads().containsAll(g.payloads()));
            assertTrue(up.motifs().containsAll(g.motifs()));
            assertTrue(up.modifiers().containsAll(g.modifiers()));
            assertTrue(up.elements().containsAll(g.elements()));
            if (!g.elements().contains("fire")) {
                tries++;
                if (up.elements().contains("fire")) fire++;
            }
            RelicGenome top = Ascension.ascend(up, Map.of(), seed, pool);
            assertEquals(Rarity.MYTHIC, top.rarity());
            assertNull(CoreTestSupport.firstIncoherence(pool, top), "seed " + seed);
            assertTrue(top.payloads().containsAll(up.payloads()));
            assertNull(Ascension.ascend(top, Map.of(), seed, pool), "Mythic is the top");
        }
        // Fed fire relics fill the new element slot with fire wherever fire fits.
        assertTrue(fire > tries / 2, fire + " of " + tries);
        assertNull(Ascension.ascend(generator.generate(Rarity.UNCOMMON, 5, Set.of()), Map.of(), 1, pool));
    }

    @Test
    void aRisenArtifactKeepsItsQualityAndGainsAnAffix() {
        ArtifactGenerator gen = new ArtifactGenerator(DefaultArtifactPool.create());
        int checked = 0;
        for (long seed = 0; seed < 200; seed++) {
            ArtifactGenome g = gen.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FACSIMILE)).orElse(null);
            if (g == null || g.kind().utility()) continue;
            ArtifactGenome up = gen.ascended(g, seed);
            assertEquals(Rarity.FABLED, up.rarity());
            assertEquals(g.quality(), up.quality());
            assertEquals(g.name(), up.name());
            assertTrue(up.affixes().containsAll(g.affixes()));
            assertTrue(up.affixes().size() >= g.affixes().size());
            assertEquals(Rarity.MYTHIC, gen.ascended(up, seed).rarity());
            checked++;
        }
        assertTrue(checked > 50);
        assertNull(gen.ascended(gen.generate(3, ArtifactGenerator.Request.of(Rarity.UNCOMMON, ArtifactGenerator.Source.FACSIMILE)).orElseThrow(), 1));
    }

    @Test
    void leanKeysNameEveryEntryOnce() {
        RelicGenome g = generator.generate(Rarity.RARE, 11, Set.of());
        Set<String> keys = Ascension.leanKeys(g, pool);
        for (String e : g.elements()) assertTrue(keys.contains("element:" + e));
        for (String p : g.payloads()) assertTrue(keys.contains("payload:" + p));
        assertFalse(keys.isEmpty());
        assertEquals(List.copyOf(keys), keys.stream().sorted().toList());
    }
}
