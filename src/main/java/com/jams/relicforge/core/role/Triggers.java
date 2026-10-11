package com.jams.relicforge.core.role;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.MotifRule;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What sets a reactive relic off, and where it aims when it does. A trigger is an axis entry (it
 * rolls, forges and can be reweighted by packs); this is its behaviour: by id for the built-in ones,
 * from its settings block for one written as data (rf241, {@link TriggerSpec}).
 */
public final class Triggers {
    private Triggers() {}

    /** Where the relic goes off: at what triggered it, at you, or ahead of you. */
    public enum Aim { SOURCE, SELF, AHEAD, VICTIM, NEAREST }

    /** rf254: how far a trigger aimed "nearest" looks for a foe. */
    public static final double NEAREST_RANGE = 16;

    /**
     * A trigger as it plays.
     *
     * @param id          the trigger's id
     * @param event       the happening it answers, one of {@link #EVENTS}
     * @param minCooldown fewest ticks between two firings, whatever the relic's own cooldown
     * @param health      for low_health: below this share of health
     * @param fall        for landing: from at least this many blocks
     * @param every       for interval: ticks between pulses
     * @param conditions  rule conditions that must hold as well ({@code "if"}, with its chance)
     * @param cue         rf254: a themed cue layered over its flash (core.compose.ProcCues), "" for none
     */
    public record Spec(String id, String event, Aim aim, int minCooldown, double health, double fall, int every,
                       Map<String, Object> conditions, String cue) {
        public Spec {
            conditions = conditions == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(conditions));
            cue = cue == null ? "" : cue;
        }

        public Spec(String id, String event, Aim aim, int minCooldown, double health, double fall, int every,
                    Map<String, Object> conditions) {
            this(id, event, aim, minCooldown, health, fall, every, conditions, "");
        }

        public Spec(String id, Aim aim, int minCooldown) {
            this(id, id, aim, minCooldown, LOW_HEALTH, LANDING_FALL, EVERY, Map.of());
        }

        /** What the TRIGGER boon cue carries: the happening's index, and its own cue beside it (core.compose.ProcCues#pack). */
        public float cueNumber() {
            return com.jams.relicforge.core.compose.ProcCues.pack(EVENTS.indexOf(event), com.jams.relicforge.core.compose.ProcCues.index(cue));
        }

        /** The conditions as a rule, to check them in a situation like any rule's. */
        public MotifRule rule() {
            return new MotifRule(event, conditions, List.of());
        }

        public boolean conditional() {
            return !conditions.isEmpty();
        }
    }

    public static final double LOW_HEALTH = 0.35;
    /** Blocks fallen before landing sets it off. */
    public static final double LANDING_FALL = 4;
    /** An interval trigger's pulse when it doesn't say: every 10 seconds. */
    public static final int EVERY = 200;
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
            new Spec("element_hit", Aim.SOURCE, MIN_COOLDOWN),
            // rf241: happenings only a trigger written as data answers (no built-in trigger rolls them).
            new Spec("hit", Aim.SOURCE, MIN_COOLDOWN),
            new Spec("interval", Aim.SELF, MIN_COOLDOWN),
            // rf254: slipping a blow (the evasion boon's dodge, or a dash), aimed at whoever swung.
            new Spec("dodge", Aim.SOURCE, MIN_COOLDOWN));

    /** Every happening a trigger can answer. */
    public static final List<String> EVENTS = SPECS.stream().map(Spec::id).toList();
    /** The happenings that are about a creature (who struck you, what you hit or killed). */
    public static final Set<String> HAS_TARGET = Set.of("struck", "kill", "block", "element_hit", "hit");
    /** Happenings a creature never has: it doesn't sprint, raise a shield or dodge (rf254) like a player does. */
    public static final Set<String> PLAYER_ONLY = Set.of("sprint_start", "block", "dodge");

    /** A built-in trigger, or a happening's defaults. */
    public static Optional<Spec> get(String id) {
        return SPECS.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    /** The trigger {@code id} as it plays: its settings when it has any, else the built-in one, else a struck-like default. */
    public static Spec of(String id, AxisPool pool) {
        TriggerSpec set = pool == null ? TriggerSpec.NONE
                : pool.get(AxisType.TRIGGER, id).map(AxisEntry::trigger).orElse(TriggerSpec.NONE);
        if (set.isEmpty()) return get(id).orElse(fallback(id));
        String event = set.on().isEmpty() ? id : set.on();
        Spec base = get(event).orElse(fallback(event));
        Aim aim = set.aim().isEmpty() ? base.aim() : Aim.valueOf(set.aim().toUpperCase(java.util.Locale.ROOT));
        int cooldown = set.numbers().containsKey("cooldown") ? (int) Math.round(20 * set.num("cooldown", 3)) : base.minCooldown();
        return new Spec(id, event, aim, cooldown, set.num("health", LOW_HEALTH), set.num("fall", LANDING_FALL),
                (int) Math.round(20 * set.num("every", EVERY / 20.0)), set.conditions(), set.cue());
    }

    public static List<String> ids() {
        return EVENTS;
    }

    public static Spec fallback(String id) {
        return new Spec(id, Aim.SOURCE, MIN_COOLDOWN);
    }
}
