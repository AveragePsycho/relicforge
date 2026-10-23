package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Set;

/**
 * Damage that depends on the moment (the damage payloads, 2026-10-23, relic-powers/damage-payloads): a "damage" primitive
 * with {@code scale_by} hits for its {@code share} plus {@code per} times how far the condition goes, up to {@code max}
 * (and, against a boss, up to {@code boss_max}). The runtime gathers the {@link Facts} (effect.Wounds); this is the maths.
 *
 * <pre>
 *   scale_by             what it reads                                              its value
 *   missing_health       the health the target has lost                            0 to 1
 *   unaware              a target at full health that isn't hunting the caster     0 or 1
 *   target_size          how much bigger the target is than the caster             0 to 1 (eight times bigger is 1)
 *   isolation            nothing else within {@code radius} (5) of the target      0 or 1
 *   statuses             its harmful effects, burning counted                      0 to {@code cap} (3), a count
 *   since_last_cast      time since this relic last fired                          0 to 1 (full at {@code full}, 8 s)
 *   same_target_streak   hits in a row on this target, a gap under {@code window}   0 to {@code cap} (5), a count
 * </pre>
 */
public final class DamageScales {
    private DamageScales() {}

    public static final List<String> BY = List.of("missing_health", "unaware", "target_size", "isolation", "statuses",
            "since_last_cast", "same_target_streak");
    /** The conditions read as a count rather than 0 to 1. */
    public static final Set<String> COUNTS = Set.of("statuses", "same_target_streak");

    public static final double ISOLATION_RADIUS = 5;
    public static final int STATUS_CAP = 3;
    public static final double FULL_SECONDS = 8;
    public static final int STREAK_CAP = 5;
    public static final double STREAK_WINDOW_SECONDS = 3;

    /**
     * What the runtime saw on one hit. {@code size} is already 0 to 1 ({@link #size}); {@code sinceLastCast} in seconds
     * (a relic never fired before counts as long ago); {@code streak} the hits on this target before this one.
     */
    public record Facts(double missingHealth, boolean unaware, double size, boolean isolated, int statuses,
                        double sinceLastCast, int streak, boolean boss) {}

    public static boolean scaled(EffectSpec e) {
        return e.type().equals("damage") && !e.str("scale_by", "").isEmpty();
    }

    /** How far the condition goes (see the table). */
    public static double value(EffectSpec e, Facts f) {
        return switch (e.str("scale_by", "")) {
            case "missing_health" -> clamp(f.missingHealth());
            case "unaware" -> f.unaware() ? 1 : 0;
            case "target_size" -> clamp(f.size());
            case "isolation" -> f.isolated() ? 1 : 0;
            case "statuses" -> Math.min(e.integer("cap", STATUS_CAP), Math.max(0, f.statuses()));
            case "since_last_cast" -> clamp(f.sinceLastCast() / Math.max(0.05, e.num("full", FULL_SECONDS)));
            case "same_target_streak" -> Math.min(e.integer("cap", STREAK_CAP), Math.max(0, f.streak()));
            default -> 0;
        };
    }

    /** The share this hit deals: share + per x value, within max (boss_max against a boss). */
    public static double share(EffectSpec e, Facts f) {
        double base = e.num("share", 0);
        if (!scaled(e)) return base;
        double s = base + e.num("per", 0) * value(e, f);
        double max = e.num("max", Double.MAX_VALUE);
        if (f.boss()) max = Math.min(max, e.num("boss_max", max));
        return Math.max(Math.min(base, max), Math.min(s, max));
    }

    /** The most it can deal (for explanations): share + per x the condition at its fullest, within max. */
    public static double ceiling(EffectSpec e) {
        double base = e.num("share", 0);
        if (!scaled(e)) return base;
        String by = e.str("scale_by", "");
        double top = by.equals("statuses") ? e.integer("cap", STATUS_CAP) : by.equals("same_target_streak") ? e.integer("cap", STREAK_CAP) : 1;
        return Math.min(base + e.num("per", 0) * top, e.num("max", Double.MAX_VALUE));
    }

    /**
     * How much bigger a target is than the caster, 0 to 1: the larger of its body (height x width squared) and its
     * health against the caster's, a third of a doubling at a time (eight times is 1).
     */
    public static double size(double targetHeight, double targetWidth, double targetMaxHealth,
                              double casterHeight, double casterWidth, double casterMaxHealth) {
        double body = ratio(targetHeight * targetWidth * targetWidth, casterHeight * casterWidth * casterWidth);
        double health = ratio(targetMaxHealth, casterMaxHealth);
        return clamp(Math.max(body, health));
    }

    private static double ratio(double theirs, double mine) {
        if (theirs <= 0 || mine <= 0) return 0;
        return Math.log(theirs / mine) / Math.log(2) / 3;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
