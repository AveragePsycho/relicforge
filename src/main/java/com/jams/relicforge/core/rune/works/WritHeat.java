package com.jams.relicforge.core.rune.works;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Heat on a writ-language wall (design automation/writ-language, "Heat pushes writs outward"): each step the quill
 * takes on a glyph in one cycle warms its cell. Past {@link WritStone#GLOW} steps it glows white, past its stone's crack
 * limit it cracks and must be recut. Stones bend it: magma starts hot, nether bricks carry heat over, dripstone drips it
 * to the cell below, copper spreads it to touching copper, water or ice beside a block cools its cells. Pure.
 */
public final class WritHeat {
    private WritHeat() {}

    /**
     * One cycle's heat.
     *
     * @param heat  each cell's heat this cycle
     * @param carry what each cell carries into the next cycle
     * @param cracks the cells that cracked
     */
    public record Result(Map<Long, Integer> heat, Map<Long, Integer> carry, Set<Long> cracks) {
        public static final Result NONE = new Result(Map.of(), Map.of(), Set.of());

        public boolean glows(long cell) {
            return heat.getOrDefault(cell, 0) > WritStone.GLOW;
        }
    }

    /**
     * @param steps   steps the quill took on each cell this cycle
     * @param carried what each cell carried in from the last cycle
     * @param stone   the stone each cell is cut on
     * @param cracked each cell's stone is a cracked form
     * @param cooled  each cell's block has water or ice beside it
     * @param glyph   whether a cell holds a glyph (only glyphs crack)
     */
    public static Result cycle(Map<Long, Integer> steps, Map<Long, Integer> carried, Function<Long, WritStone> stone, Predicate<Long> cracked,
                               Predicate<Long> cooled, Predicate<Long> glyph) {
        Map<Long, Integer> heat = new HashMap<>();
        for (Map.Entry<Long, Integer> e : steps.entrySet()) {
            if (e.getValue() <= 0) continue;
            heat.merge(e.getKey(), e.getValue() + stone.apply(e.getKey()).startHeat(), Integer::sum);
        }
        for (Map.Entry<Long, Integer> e : carried.entrySet()) if (e.getValue() > 0) heat.merge(e.getKey(), e.getValue(), Integer::sum);
        // Copper: each copper cell takes half the heat of each touching copper cell.
        Map<Long, Integer> spread = new HashMap<>();
        for (Map.Entry<Long, Integer> e : heat.entrySet()) {
            long k = e.getKey();
            if (!stone.apply(k).spreads()) continue;
            for (long n : neighbours(k)) if (stone.apply(n).spreads()) spread.merge(n, e.getValue() / 2, Integer::sum);
        }
        spread.forEach((k, v) -> {
            if (v > 0) heat.merge(k, v, Integer::sum);
        });
        // Dripstone: top to bottom, each dripping cell passes its heat to the cell below (which may drip on in turn).
        for (long k : WritGrid.order(heat.keySet())) {
            if (!stone.apply(k).drips()) continue;
            int h = heat.getOrDefault(k, 0);
            if (h > 0) heat.merge(WritGrid.key(WritGrid.col(k), WritGrid.row(k) + 1), h, Integer::sum);
        }
        Map<Long, Integer> carry = new HashMap<>();
        Set<Long> cracks = new LinkedHashSet<>();
        for (long k : WritGrid.order(heat.keySet())) {
            int h = heat.get(k);
            WritStone s = stone.apply(k);
            boolean cool = cooled.test(k);
            if (glyph.test(k) && h > s.crackAt(cracked.test(k), cool)) cracks.add(k);
            else if (s.carriesHeat() && h - 1 - (cool ? 1 : 0) > 0) carry.put(k, h - 1 - (cool ? 1 : 0));
        }
        return new Result(Map.copyOf(heat), Map.copyOf(carry), Set.copyOf(cracks));
    }

    private static long[] neighbours(long k) {
        int c = WritGrid.col(k), r = WritGrid.row(k);
        return new long[] {WritGrid.key(c + 1, r), WritGrid.key(c - 1, r), WritGrid.key(c, r + 1), WritGrid.key(c, r - 1)};
    }
}
