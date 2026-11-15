package com.jams.relicforge.core.workshop;

import java.util.Set;

/**
 * Plan 07 (block feel): the workshop and lab blocks that never take water, though their kind can sit waterlogged:
 * they hold fire or their own liquid. Block id paths.
 */
public final class DryBlocks {
    private DryBlocks() {}

    public static final Set<String> IDS = Set.of(
            // fire
            "bellows_furnace", "relic_forge", "annealing_furnace", "forge_brazier", "athanor", "crucible", "font_candles",
            "beam_lantern", "font_lantern",
            // their own liquid
            "quench_trough", "slack_tub", "kiln_tank", "casting_basin", "pour_channel", "faucet", "output_spout", "soul_font");

    public static boolean has(String id) {
        return IDS.contains(id);
    }
}
