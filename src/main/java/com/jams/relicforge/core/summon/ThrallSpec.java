package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.rite.Rite;

/**
 * A necromancy rite's numbers ({@code core.rite.NecromancyRite}).
 *
 * @param thralls   how many can stand at once (the oldest crumbles when another rises)
 * @param power     share of the original's health and attack a thrall has
 * @param seconds   how long one stays before it crumbles
 * @param chance    for the kill trigger: the chance a kill rises
 * @param ossuary   remains the relic keeps
 * @param grafts    parts a thrall can take from other remains
 * @param perk      "" or tithe (a falling thrall heals you), kin (its blows lay the signature's stacks),
 *                  frenzy (it hits harder while you're under half health)
 * @param perkPower the perk's strength: tithe's share of max health, frenzy's extra damage
 */
public record ThrallSpec(int thralls, double power, int seconds, double chance, int ossuary, int grafts, String perk,
                         double perkPower) {

    /** No thrall is ever more than this share of what it imitates. */
    public static final double MAX_POWER = 0.85;
    /** Bounds on a thrall's numbers, whatever it imitates. */
    public static final double MIN_HEALTH = 4, MAX_HEALTH = 160, MIN_ATTACK = 1, MAX_ATTACK = 20;
    /** Each relic level past the first adds this to a thrall's health and attack. */
    public static final double PER_LEVEL = 0.04;

    public ThrallSpec {
        thralls = Math.max(1, thralls);
        power = Math.max(0.05, Math.min(MAX_POWER, power));
        seconds = Math.max(5, seconds);
        chance = Math.max(0, Math.min(1, chance));
        ossuary = Math.max(0, ossuary);
        grafts = Math.max(0, grafts);
        perk = perk == null ? "" : perk;
    }

    public static ThrallSpec of(Rite r) {
        return new ThrallSpec(r.integer("thralls", 1), r.num("power", 0.4), r.integer("seconds", 30), r.num("chance", 0.3),
                r.integer("ossuary", 0), r.integer("grafts", 0), r.str("perk", ""), r.num("perk_power", 0));
    }

    public int lifetimeTicks() {
        return seconds * 20;
    }

    /** A thrall's health imitating {@code r}, raised by a relic of {@code level} and {@code potency}. */
    public double health(Remains r, int level, double potency) {
        return clamp(r.health() * power * scale(level, potency), MIN_HEALTH, MAX_HEALTH);
    }

    public double attack(Remains r, int level, double potency) {
        return clamp(r.attack() * power * scale(level, potency), MIN_ATTACK, MAX_ATTACK);
    }

    private static double scale(int level, double potency) {
        return (1 + PER_LEVEL * Math.max(0, level - 1)) * potency;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
