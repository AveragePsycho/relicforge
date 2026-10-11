package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Map;

/**
 * The sky primitives of rf218 (runtime in effect.SkyWorks): {@code weather} calls clear skies, rain or a
 * thunderstorm over the Overworld for a while and then gives back the weather that was there; {@code time}
 * sweeps the sun to a time of day ("dawn", "noon", "dusk", "midnight") or on by some hours, and can hold it
 * there and sweep it back to where the day would have been. Both are the whole world's sky, so only players
 * call them (never a relic-bearing mob), the game rule relicforgeSkyPowers turns them off, and whoever
 * changes the sky by other means (a command, everyone sleeping) wins: the relic lets go.
 *
 * <p>The maths here is pure: day-time words, the nearest moment of a time of day, the sweep between two
 * moments.
 */
public final class SkyRules {
    private SkyRules() {}

    public static final List<String> WEATHER = List.of("clear", "rain", "thunder");
    /** Times of day by word, in day ticks (0 is just after sunrise, 24000 a whole day). */
    public static final Map<String, Integer> TIMES = Map.of("dawn", 23000, "noon", 6000, "dusk", 12500, "midnight", 18000);
    public static final int DAY = 24000;
    /** How long the sun takes to sweep to (or back from) a held time: 3 s. */
    public static final int SWEEP_TICKS = 60;
    /** The longest a weather call or a held time lasts. */
    public static final double MAX_WEATHER_SECONDS = 600, MAX_HOLD_SECONDS = 300;
    /** The furthest a shift moves the sun, in hours (a day either way). */
    public static final double MAX_HOURS = 24;
    /**
     * rf245: how long after one relic called the weather, or moved the sun, before any relic may again (operators
     * aren't held): one call can't be chained into endless rain, and a day passes before the sun can be moved again,
     * so nights can't be skipped one after another.
     */
    public static final double WEATHER_COOLDOWN_SECONDS = 300, TIME_COOLDOWN_SECONDS = 1200;
    /** Ticks the day may drift from what a relic set before it counts as someone else's change (a command, sleep). */
    public static final long DRIFT = 2;

    /** The absolute time nearest {@code now} that falls on day tick {@code phase} (ties go forward). */
    public static long nearest(long now, int phase) {
        long day = Math.floorDiv(now, DAY) * DAY;
        long best = day + phase;
        for (long c : new long[]{day - DAY + phase, day + DAY + phase}) {
            long d = Math.abs(c - now), b = Math.abs(best - now);
            if (d < b || (d == b && c > best)) best = c;
        }
        return best;
    }

    /** Where a sweep from {@code from} to {@code to} stands after {@code tick} of {@code ticks}, eased in and out. */
    public static long sweep(long from, long to, int tick, int ticks) {
        if (ticks <= 0 || tick >= ticks) return to;
        if (tick <= 0) return from;
        double t = (double) tick / ticks;
        double eased = t * t * (3 - 2 * t);
        return from + Math.round((to - from) * eased);
    }

    /** The first absolute time after {@code now} that falls on day tick {@code phase} (now itself if it does). */
    public static long next(long now, int phase) {
        return now + Math.floorMod(phase - now, DAY);
    }

    /**
     * Where a time effect sends the sun from {@code now}: its "to" word's next moment for a lasting shift (the day
     * only ever runs on), its nearest for a hold (it comes back after), or "hours" on.
     */
    public static long target(long now, EffectSpec e, boolean lasting) {
        String to = e.str("to", "");
        if (TIMES.containsKey(to)) return lasting ? next(now, TIMES.get(to)) : nearest(now, TIMES.get(to));
        double hours = Math.max(-MAX_HOURS, Math.min(MAX_HOURS, e.num("hours", 0)));
        return now + Math.round(hours * 1000);
    }

    /** Why a weather or time effect can't be used, or null. */
    public static String problem(EffectSpec e) {
        switch (e.type()) {
            case "weather" -> {
                if (!WEATHER.contains(e.str("to", ""))) return "weather's \"to\" is clear, rain or thunder";
                double s = e.num("seconds", 120);
                if (s <= 0 || s > MAX_WEATHER_SECONDS) return "weather lasts between 1 and " + (int) MAX_WEATHER_SECONDS + " seconds";
            }
            case "time" -> {
                String to = e.str("to", "");
                boolean word = TIMES.containsKey(to);
                if (!to.isEmpty() && !word) return "time's \"to\" is dawn, noon, dusk or midnight";
                if (!word && !(e.params().get("hours") instanceof Number)) return "time needs a \"to\" or a number of \"hours\"";
                if (word && e.params().containsKey("hours")) return "time takes a \"to\" or \"hours\", not both";
                if (Math.abs(e.num("hours", 0)) > MAX_HOURS) return "time shifts at most " + (int) MAX_HOURS + " hours either way";
                double s = e.num("seconds", 0);
                if (s < 0 || s > MAX_HOLD_SECONDS) return "time holds for 0 to " + (int) MAX_HOLD_SECONDS + " seconds";
            }
            default -> {}
        }
        return null;
    }
}
