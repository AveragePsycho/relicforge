package com.jams.relicforge.core.phoenix;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Phoenix rite's numbers (core.rite.PhoenixRite), read from its parameters.
 *
 * @param sleepTicks  how long the relic sleeps after a rebirth, in ticks of its bearer's online play (72000 is three
 *                    in-game days); nothing shortens it
 * @param ashenTicks  how long its bearer is Ashen after a rebirth
 * @param burstRadius how far the fire it rises in reaches
 * @param burstShare  what the fire deals to each foe in it, as a share of the relic's hit
 * @param gifts       whether the ash of each death gives later lives a resistance to what killed them (Fabled up)
 * @param resist      that resistance, per record of the same cause
 * @param allyHeal    share of their health the rebirth gives back to allies near it (Mythic; 0 for none)
 * @param emberHeat   how much hotter each ember stack makes its bearer's fire
 */
public record PhoenixSpec(int sleepTicks, int ashenTicks, double burstRadius, double burstShare, boolean gifts, double resist,
                          double allyHeal, double emberHeat) {

    /** A tick of the in-game day clock: a day is 24000. */
    public static final int DAY = 24000;

    public static PhoenixSpec of(Rite rite) {
        return new PhoenixSpec(Math.max(DAY, rite.integer("sleep", 3 * DAY)), Math.max(20 * 60, rite.integer("ashen", PhoenixRules.ASHEN_TICKS)),
                Math.max(1, rite.num("radius", 4)), Math.max(0, rite.num("burst", 1)), rite.flag("gifts"), rite.num("resist", PhoenixRules.RESIST_PER_ASH),
                rite.num("allies", 0), rite.num("heat", PhoenixRules.EMBER_HEAT));
    }

    /** In-game days it sleeps, for the lines ("3", "2.5"). */
    public double sleepDays() {
        return sleepTicks / (double) DAY;
    }

    /** What incoming damage of a cause with {@code records} in the ash is multiplied by. */
    public double resistMultiplier(int records) {
        if (!gifts || records <= 0) return 1;
        return Math.max(PhoenixRules.RESIST_FLOOR, 1 - resist * records);
    }

    /** What its bearer's fire deals, multiplied, with {@code embers} stacks. */
    public double heat(int embers) {
        return 1 + emberHeat * Math.max(0, embers);
    }
}
