package com.jams.relicforge.core.beast;

import com.jams.relicforge.core.rite.Rite;

import java.util.List;

/**
 * A Bound Beast rite's numbers, read from its {@link Rite} (core.rite.BoundBeastRite composes them), and the rules of
 * the cloak: how many tails the bond lets you hold before the beast pulls, how fast it pulls, what a rampage costs.
 *
 * @param maxTails tails the relic can give at most (1 at Rare, 5 at Fabled, 9 at Mythic)
 * @param form     at {@link #FORM_TAILS} tails or more the body takes the beast's form (Fabled)
 * @param partner  the beast can be let out to fight as itself (Mythic)
 * @param tamed    the tamed modifier: trust comes half again as fast and the beast pulls less
 */
public record BeastSpec(int maxTails, boolean form, boolean partner, boolean tamed) {
    /** The beasts a relic can hold, picked by its seed. */
    public static final String FOX = "fox", WOLF = "wolf", BEAR = "bear", RAVAGER = "ravager";
    public static final List<String> KINDS = List.of(FOX, WOLF, BEAR, RAVAGER);

    /** Each tail adds this much speed and melee damage (shares) and this much armour. */
    public static final double SPEED = 0.04, DAMAGE = 0.10, ARMOR = 1;
    /** Every this much trust lets you hold one more tail without strain; one is always safe. */
    public static final double TRUST_PER_TAIL = 12.5;
    /** Strain climbs this much a second for each tail held past the safe ones, falls this much a second otherwise. */
    public static final double STRAIN_RISE = 8, STRAIN_FALL = 12, STRAIN_MAX = 100;
    /** The tamed modifier's pull, as a share. */
    public static final double TAMED_PULL = 0.7, TAMED_TRUST = 1.5;
    /** A rampage lasts this long, and a second more for each tail past the safe ones. */
    public static final int RAMPAGE_SECONDS = 4;
    /** A rampage costs this much trust. */
    public static final double RAMPAGE_TRUST = 8;
    /** The beast's form comes at this many tails. In form, melee sweeps this far round what you hit for this share. */
    public static final int FORM_TAILS = 4;
    public static final double SWEEP = 2.5, SWEEP_SHARE = 0.4;
    /** Trust: food (a few a day, the beast's favourite twice over), kills while cloaked (some a day), the meeting. */
    public static final double FEED = 2, KILL = 1, MEET_SIT = 6, MEET_WIN = 12, MEET_LOSE = 3, TRUST_MAX = 100;
    public static final int FEEDS = 5, KILLS = 10;
    /** The meeting: how long it lasts, how long to sit beside it, how near, and how far it's beaten to count as won. */
    public static final int MEET_SECONDS = 90, SIT_SECONDS = 10;
    public static final double SIT_REACH = 3, BEATEN_BELOW = 0.25;
    /** Mythic: the trust it takes, how long it stays out, how long it rests after it falls. */
    public static final double PARTNER_TRUST = 50;
    public static final int PARTNER_SECONDS = 60, PARTNER_REST = 120;
    /** The rampage looks for something to tear this far off. */
    public static final double RAMPAGE_REACH = 12;
    /** Raw meat and fish it eats. */
    public static final List<String> FOODS = List.of("minecraft:beef", "minecraft:porkchop", "minecraft:mutton", "minecraft:chicken",
            "minecraft:rabbit", "minecraft:cod", "minecraft:salmon");

    public static BeastSpec of(Rite rite) {
        return new BeastSpec(rite.integer("tails", 1), rite.flag("form"), rite.flag("partner"), rite.flag("tamed"));
    }

    /** The beast a relic seeded {@code seed} holds. */
    public static String kindOf(long seed) {
        return KINDS.get((int) Math.floorMod(seed ^ (seed >>> 29), KINDS.size()));
    }

    /** What it likes best of {@link #FOODS}. */
    public static String favourite(String kind) {
        return switch (kind) {
            case FOX -> "minecraft:chicken";
            case BEAR -> "minecraft:salmon";
            case RAVAGER -> "minecraft:beef";
            default -> "minecraft:mutton";
        };
    }

    /** Tails held without strain at this trust. */
    public int safeTails(double trust) {
        return Math.min(maxTails, 1 + (int) Math.floor(trust / TRUST_PER_TAIL));
    }

    /** Strain a second of holding {@code tails} at {@code trust}: up past the safe ones, down otherwise. */
    public double strainPerSecond(int tails, double trust) {
        int over = tails - safeTails(trust);
        if (over <= 0) return -STRAIN_FALL;
        return over * STRAIN_RISE * (tamed ? TAMED_PULL : 1);
    }

    /** How long a rampage at {@code tails} lasts (seconds). */
    public int rampageSeconds(int tails, double trust) {
        return RAMPAGE_SECONDS + Math.max(0, tails - safeTails(trust));
    }

    public boolean inForm(int tails) {
        return form && tails >= FORM_TAILS;
    }

    public double trustGain(double amount) {
        return amount * (tamed ? TAMED_TRUST : 1);
    }
}
