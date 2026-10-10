package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf225: reveal, scry, decoys and mirror images. */
class IllusionRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void moreImagesMakeABlowLikelierToMiss() {
        assertEquals(0, IllusionRules.deflectChance(0));
        assertEquals(0.5, IllusionRules.deflectChance(1), 1e-9);
        assertEquals(0.75, IllusionRules.deflectChance(3), 1e-9);
        assertTrue(IllusionRules.deflectChance(5) < 1);
    }

    @Test
    void imagesStandEvenlyRoundYouAndKeepMoving() {
        int n = 4;
        double[][] at = new double[n][];
        for (int i = 0; i < n; i++) at[i] = IllusionRules.imageOffset(i, n, 0);
        for (int i = 0; i < n; i++) {
            double r = Math.hypot(at[i][0], at[i][1]);
            assertTrue(r > IllusionRules.IMAGE_RADIUS * 0.85 && r < IllusionRules.IMAGE_RADIUS * 1.15, "radius " + r);
            double[] next = at[(i + 1) % n];
            double gap = Math.hypot(at[i][0] - next[0], at[i][1] - next[1]);
            assertTrue(gap > 1.5, "images too close: " + gap);
        }
        double[] later = IllusionRules.imageOffset(0, n, 40);
        assertTrue(Math.hypot(later[0] - at[0][0], later[1] - at[0][1]) > 0.5, "they circle");
    }

    @Test
    void aRevealReadsItsBlocksAndReach() {
        EffectSpec hoard = EffectSpec.of("reveal", "what", "blocks", "blocks", List.of("chest", "#minecraft:shulker_boxes"), "target", "self");
        assertEquals(List.of("minecraft:chest", "#minecraft:shulker_boxes"), IllusionRules.blocks(hoard));
        assertEquals(10, IllusionRules.radius(hoard));
        assertEquals(24, IllusionRules.radius(EffectSpec.of("reveal", "target", "self")));
        assertEquals("creatures", IllusionRules.what(EffectSpec.of("reveal", "target", "self")));
    }

    @Test
    void typosAndMisplacedTargetsAreRefused() {
        assertNull(problem(EffectSpec.of("reveal", "what", "monsters", "radius", 40, "target", "self")));
        assertNotNull(problem(EffectSpec.of("reveal", "what", "monsters")), "reveal is yours");
        assertNotNull(problem(EffectSpec.of("reveal", "what", "ghosts", "target", "self")));
        assertNotNull(problem(EffectSpec.of("reveal", "what", "ores", "radius", 40, "target", "self")), "scans reach less");
        assertNotNull(problem(EffectSpec.of("reveal", "what", "blocks", "target", "self")), "blocks need a list");
        assertNotNull(problem(EffectSpec.of("reveal", "what", "ores", "blocks", List.of("chest"), "target", "self")));
        assertNotNull(problem(EffectSpec.of("reveal", "what", "blocks", "blocks", List.of("Big Chest"), "target", "self")));
        assertNotNull(problem(EffectSpec.of("reveal", "seconds", 600, "target", "self")));
        assertNull(problem(EffectSpec.of("scry", "seconds", 10)));
        assertNotNull(problem(EffectSpec.of("scry", "seconds", 60)));
        assertNotNull(problem(EffectSpec.of("scry", "target", "self")));
        assertNull(problem(EffectSpec.of("decoy", "target", "point", "hits", 3)));
        assertNull(problem(EffectSpec.of("decoy", "target", "self")));
        assertNotNull(problem(EffectSpec.of("decoy")), "a decoy stands somewhere, not on what's hit");
        assertNotNull(problem(EffectSpec.of("decoy", "target", "point", "hits", 0)));
        assertNotNull(problem(EffectSpec.of("decoy", "target", "point", "radius", 50)));
        assertNull(problem(EffectSpec.of("images", "count", 5, "target", "self")));
        assertNotNull(problem(EffectSpec.of("images", "count", 9, "target", "self")));
        assertNotNull(problem(EffectSpec.of("images", "target", "allies")));
        assertTrue(Primitives.known("reveal") && Primitives.known("scry") && Primitives.known("decoy") && Primitives.known("images"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "reveal", "what": "blocks", "blocks": ["minecraft:spawner"], "radius": 16, "target": "self"},
                             {"type": "images", "count": 2, "seconds": 12, "target": "self"}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "dungeon_eye", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "dungeon_eye", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("hunters_sight", "deep_sight", "hoard_sense", "clairvoyance", "sleight", "phantom_double", "mirror_image");
        for (String id : wanted) assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 20000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.payloads());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
