package com.jams.relicforge.core.role;

import java.util.List;
import java.util.Optional;

/**
 * What sets a reactive relic off, and where it aims when it does. A trigger is an axis entry (it
 * rolls, forges and can be reweighted by packs); this is its behaviour, by id.
 */
public final class Triggers {
    private Triggers() {}

    /** Where the relic goes off: at what triggered it, at you, or ahead of you. */
    public enum Aim { SOURCE, SELF, AHEAD, VICTIM }

    /**
     * @param minCooldown fewest ticks between two firings, whatever the relic's own cooldown
     */
    public record Spec(String id, Aim aim, int minCooldown) {}

    public static final double LOW_HEALTH = 0.35;
    /** Blocks fallen before landing sets it off. */
    public static final double LANDING_FALL = 4;
    /** A reactive waits this many times as long as casting the same relic would. */
    public static final double COOLDOWN_SCALE = 1.5;
    /** And never less than this, ticks. */
    public static final int MIN_COOLDOWN = 60;

    private static final List<Spec> SPECS = List.of(
            new Spec("struck", Aim.SOURCE, MIN_COOLDOWN),
            new Spec("low_health", Aim.SELF, 600),
            new Spec("kill", Aim.VICTIM, MIN_COOLDOWN),
            new Spec("block", Aim.SOURCE, MIN_COOLDOWN),
            new Spec("landing", Aim.SELF, MIN_COOLDOWN),
            new Spec("sprint_start", Aim.AHEAD, 100),
            new Spec("element_hit", Aim.SOURCE, MIN_COOLDOWN));

    public static Optional<Spec> get(String id) {
        return SPECS.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    public static List<String> ids() {
        return SPECS.stream().map(Spec::id).toList();
    }

    public static Spec fallback(String id) {
        return new Spec(id, Aim.SOURCE, MIN_COOLDOWN);
    }
}
