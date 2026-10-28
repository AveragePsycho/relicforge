package com.jams.relicforge.core.rune;

import java.util.List;
import java.util.Map;

/**
 * A compiled array (rf85): what fires it, what it picks, what it does and how, with every number
 * already worked out (widened, extended, quickened). The runtime only carries it out.
 *
 * @param all       every trigger must hold at once ("and"), else any one fires it
 * @param filters   which kinds of thing it may pick (empty for an array that picks nothing)
 * @param pick      nearest, weakest, strongest or all
 * @param max       how many it picks
 * @param cost      charge per firing
 * @param restTicks the least time between firings
 * @param lines     what it does, in plain words (core.ui.panel.Txt), for the slate and tooltips
 */
public record Program(List<Step> triggers, boolean all, List<String> filters, String pick, int max, List<Step> actions, Mods mods,
                      double cost, int restTicks, int runes, List<Map<String, Object>> lines) {
    /** One trigger or action with its final numbers. {@code negated}: a trigger after "not". */
    public record Step(String type, boolean negated, Map<String, Double> params) {
        public double num(String key, double fallback) {
            Double v = params.get(key);
            return v == null ? fallback : v;
        }
    }

    /**
     * The HOW clause, folded together.
     *
     * @param power   multiplier on the focus's hit
     * @param repeats times each firing happens ({@link ArrayClock#REPEAT_GAP} ticks apart)
     * @param delay   ticks between the trigger and the firing
     * @param forks   targets' worth of copies each focus action makes (a split)
     * @param every   fires on every nth trigger (1: each)
     */
    /** ... and {@code muffled}: a Muffle rune beside a module's own on its keystone silences the module (Jams 2026-10-28). */
    public record Mods(double power, int repeats, int delay, int forks, boolean lead, boolean hidden, int every, boolean muffled) {
        public static final Mods NONE = new Mods(1, 1, 0, 1, false, false, 1, false);

        public Mods(double power, int repeats, int delay, int forks, boolean lead, boolean hidden, int every) {
            this(power, repeats, delay, forks, lead, hidden, every, false);
        }
    }

    public boolean triggeredBy(String type) {
        return triggers.stream().anyMatch(s -> s.type().equals(type));
    }

    public boolean picks() {
        return !filters.isEmpty();
    }
}
