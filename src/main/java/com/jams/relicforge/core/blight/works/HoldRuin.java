package com.jams.relicforge.core.blight.works;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a dead Hive's Hold leaves in its world (Jams 2026-10-25: Holds stood on after their Hive was destroyed). Its
 * first floor is dug under the Heart, and under a tall Apex or on a hillside it stands partly in the open air; when the
 * Hive dies the whole floor and its shaft come down. Every cell it took heals over as {@link HiveRegrade} heals a
 * Hive's ground: the land's top on the columns round it, smoothed across the columns it took; a cell under that top is
 * ground again (with its depth under the top, so the top can be grassed), a cell over it is air.
 * Pure, so it can be tested; the game measures the edge and lays the blocks.
 */
public final class HoldRuin {
    private HoldRuin() {}

    /** A cell that goes back to air. */
    public static final int AIR = -1;

    /**
     * Each cell ({@code x, y, z}) of the floor, in order: its depth under the healed ground's top (0 the top block), or
     * {@link #AIR}. {@code edge} gives the ground's top on the columns round the floor (none at all: every cell is air,
     * as there is no land to go by).
     */
    public static int[] depths(List<int[]> cells, Map<Long, Integer> edge) {
        Set<Long> cols = new HashSet<>();
        for (int[] c : cells) cols.add(HiveRegrade.column(c[0], c[2]));
        Map<Long, Integer> heal = new HashMap<>(HiveRegrade.heights(cols, edge));
        int[] out = new int[cells.size()];
        for (int i = 0; i < out.length; i++) {
            int[] c = cells.get(i);
            Integer top = heal.get(HiveRegrade.column(c[0], c[2]));
            out[i] = top == null || c[1] > top ? AIR : top - c[1];
        }
        return out;
    }
}
