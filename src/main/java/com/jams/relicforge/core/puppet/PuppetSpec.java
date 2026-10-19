package com.jams.relicforge.core.puppet;

import com.jams.relicforge.core.rite.Rite;

/**
 * A puppetry rite's numbers ({@code core.rite.PuppetryRite}).
 *
 * @param fingers     how many puppets the troupe keeps (one per finger, at most {@link #MAX_FINGERS})
 * @param power       share of the frame's health and attack a puppet has
 * @param range       string length, blocks: past it the strings drag a puppet back, past twice it it's reeled in
 * @param workshop    frames the workbench keeps
 * @param parts       grafts a puppet can take from other frames
 * @param rank        the relic's rarity ordinal: which rigs it can fit ({@link Rigs#allowed})
 * @param boss        Mythic: bosses leave frames, and one puppet may be a fallen boss
 * @param hiddenBlade the hidden_blade motif: every puppet strikes a second time from a hidden blade
 */
public record PuppetSpec(int fingers, double power, double range, int workshop, int parts, int rank, boolean boss,
                         boolean hiddenBlade) {

    public static final int MAX_FINGERS = 10;
    /** No puppet is ever more than this share of what its frame was. */
    public static final double MAX_POWER = 0.85;
    /** Bounds on a puppet's numbers, whatever it was built from. */
    public static final double MIN_HEALTH = 6, MAX_HEALTH = 200, MIN_ATTACK = 1, MAX_ATTACK = 24;
    /** Each relic level past the first adds this to a puppet's health and attack. */
    public static final double PER_LEVEL = 0.04;

    public PuppetSpec {
        fingers = Math.max(1, Math.min(MAX_FINGERS, fingers));
        power = Math.max(0.05, Math.min(MAX_POWER, power));
        range = Math.max(6, range);
        workshop = Math.max(1, workshop);
        parts = Math.max(0, parts);
    }

    public static PuppetSpec of(Rite r) {
        return new PuppetSpec(r.integer("fingers", 2), r.num("power", 0.5), r.num("range", 12), r.integer("workshop", 4),
                r.integer("parts", 1), r.integer("rank", 2), r.flag("boss"), r.flag("hidden_blade"));
    }

    /** A puppet's full health built on {@code frame} with {@code rig}, from a relic of {@code level} and {@code potency}. */
    public double health(Frame frame, String rig, int level, double potency) {
        return clamp(frame.health() * power * Rigs.health(rig) * scale(level, potency), MIN_HEALTH, MAX_HEALTH);
    }

    public double attack(Frame frame, String rig, int level, double potency) {
        return clamp(frame.attack() * power * Rigs.attack(rig) * scale(level, potency), MIN_ATTACK, MAX_ATTACK);
    }

    private static double scale(int level, double potency) {
        return (1 + PER_LEVEL * Math.max(0, level - 1)) * potency;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
