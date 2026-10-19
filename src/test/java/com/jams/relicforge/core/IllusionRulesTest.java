package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.IllusionRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf225: reveal, scry, decoys and mirror images. */
class IllusionRulesTest {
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
}
