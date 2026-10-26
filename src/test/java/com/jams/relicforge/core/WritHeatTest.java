package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritHeat;
import com.jams.relicforge.core.rune.works.WritStone;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Heat on a writ-language wall: steps warm a cell, too many crack it, stones bend the rule. */
class WritHeatTest {
    static final long A = WritGrid.key(0, 0), B = WritGrid.key(0, 1), C = WritGrid.key(1, 0);

    static WritHeat.Result run(Map<Long, Integer> steps, Map<Long, Integer> carried, WritStone stone, boolean cooled) {
        return WritHeat.cycle(steps, carried, k -> stone, k -> false, k -> cooled, k -> true);
    }

    @Test
    void stonesAreReadFromTheirBlocks() {
        assertEquals(WritStone.ANDESITE, WritStone.of("minecraft:polished_andesite"));
        assertEquals(WritStone.SANDSTONE, WritStone.of("minecraft:cut_red_sandstone"));
        assertEquals(WritStone.RED_NETHER_BRICKS, WritStone.of("minecraft:red_nether_bricks"));
        assertEquals(WritStone.NETHER_BRICKS, WritStone.of("minecraft:cracked_nether_bricks"));
        assertEquals(WritStone.GILDED, WritStone.of("minecraft:gilded_blackstone"));
        assertEquals(WritStone.BLACKSTONE, WritStone.of("minecraft:polished_blackstone_bricks"));
        assertEquals(WritStone.WEATHERED_COPPER, WritStone.of("minecraft:weathered_cut_copper"));
        assertEquals(WritStone.COPPER, WritStone.of("minecraft:waxed_oxidized_copper"));
        assertEquals(WritStone.PLAIN, WritStone.of("minecraft:deepslate_iron_ore"));
        assertEquals(WritStone.DEEPSLATE, WritStone.of("minecraft:deepslate_tiles"));
        assertEquals(WritStone.PLAIN, WritStone.of("somemod:weird_block"));
        assertTrue(WritStone.crackedForm("minecraft:cracked_stone_bricks"));
    }

    @Test
    void aGlyphGlowsPastFourStepsAndCracksPastEight() {
        WritHeat.Result r = run(Map.of(A, 5, B, 8, C, 9), Map.of(), WritStone.PLAIN, false);
        assertTrue(r.glows(A));
        assertEquals(Set.of(C), r.cracks());
        assertEquals(Set.of(), run(Map.of(C, 9), Map.of(), WritStone.PLAIN, true).cracks(), "water or ice beside it cools it");
        assertEquals(Set.of(), run(Map.of(C, 30), Map.of(), WritStone.BRICKS, false).cracks(), "kiln-fired bricks only glow");
        assertEquals(Set.of(A), run(Map.of(A, 5), Map.of(), WritStone.QUARTZ, false).cracks(), "quartz is brittle");
        assertEquals(Set.of(A), WritHeat.cycle(Map.of(A, 7), Map.of(), k -> WritStone.PLAIN, k -> true, k -> false, k -> true).cracks(),
                "a cracked form cracks 2 sooner");
    }

    @Test
    void stonesBendHeat() {
        assertEquals(Set.of(A), run(Map.of(A, 5), Map.of(), WritStone.MAGMA, false).cracks(), "magma starts at heat 4");
        WritHeat.Result nether = run(Map.of(A, 3), Map.of(), WritStone.NETHER_BRICKS, false);
        assertEquals(2, nether.carry().get(A), "nether bricks carry heat, less one");
        assertEquals(5, run(Map.of(A, 3), nether.carry(), WritStone.NETHER_BRICKS, false).heat().get(A));
        WritHeat.Result drip = run(Map.of(A, 6), Map.of(), WritStone.DRIPSTONE, false);
        assertEquals(6, drip.heat().get(B), "dripstone passes its heat to the cell below");
        WritHeat.Result copper = run(Map.of(A, 6), Map.of(), WritStone.COPPER, false);
        assertEquals(3, copper.heat().get(C), "copper spreads half its heat to touching copper");
    }
}
