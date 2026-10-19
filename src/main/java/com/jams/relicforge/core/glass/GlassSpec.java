package com.jams.relicforge.core.glass;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

/**
 * What a Looking-Glass relic can do (core.rite.LookingGlassRite), read from its rite with the relic's rarity
 * filling in anything a rite leaves out.
 *
 * <ul>
 *   <li><b>Rare</b>: step into a mirror surface and out of another; anchors (shards left in mirrors, set on
 *       the panel) you can always step out at.</li>
 *   <li><b>Fabled</b>: pull a creature in with you to fight it alone; what you beat in there leaves its
 *       reflection as a trophy you can send out as a decoy.</li>
 *   <li><b>Mythic</b>: step out with your foe at half health or less and it stays in the glass for good (a
 *       boss leaves a trophy item); anchors in other dimensions.</li>
 * </ul>
 *
 * @param seconds      how long you can stay in the glass
 * @param cooldown     seconds after you step out before you can step in again
 * @param speed        how much faster you move in the glass (0.2: a fifth)
 * @param pull         you can pull a creature in with you (Fabled)
 * @param trap         a foe at half health or less stays in for good when you step out (Mythic)
 * @param anchors      how many anchors the relic keeps
 * @param trophies     how many trophies it keeps (0 below Fabled)
 * @param decoySeconds how long a trophy sent out as a decoy stands
 * @param far          anchors in another dimension take you there (Mythic)
 * @param through      the through_the_glass motif: your casts reach out of the glass
 */
public record GlassSpec(int seconds, int cooldown, double speed, boolean pull, boolean trap, int anchors, int trophies,
                        int decoySeconds, boolean far, boolean through) {
    /** Blocks a pull reaches: a creature you aim at this near, or (half in the glass already) {@link #HALF_REACH}. */
    public static final double PULL_REACH = 6;
    public static final double HALF_REACH = 16;
    /** At or under this share of its health a foe can be trapped (Mythic). */
    public static final double TRAP_HEALTH = 0.5;
    /** The most anchors or trophies any relic keeps. */
    public static final int MAX_ANCHORS = 10, MAX_TROPHIES = 10;
    /** Seconds a trapped reflection (the Mythic trophy item) rests between decoys. */
    public static final int ITEM_REST = 60;
    /** A trophy sent out rests the relic's decoy this many times its standing time. */
    public static final double DECOY_REST = 2;

    public static GlassSpec of(Rite rite, Rarity rarity) {
        int t = Math.max(0, Math.min(2, rarity.ordinal() - Rarity.RARE.ordinal()));
        return new GlassSpec(Math.max(3, rite.integer("seconds", 12)), Math.max(0, rite.integer("cooldown", 20)),
                Math.max(0, rite.num("speed", 0.2)), rite.integer("pull", t >= 1 ? 1 : 0) > 0, rite.integer("trap", t >= 2 ? 1 : 0) > 0,
                Math.max(0, Math.min(MAX_ANCHORS, rite.integer("anchors", 2))), Math.max(0, Math.min(MAX_TROPHIES, rite.integer("trophies", 0))),
                Math.max(0, rite.integer("decoy", 0)), rite.integer("far", t >= 2 ? 1 : 0) > 0, rite.flag("through"));
    }

    /** Whether it keeps trophies (and so can send decoys). */
    public boolean keepsTrophies() {
        return trophies > 0 && decoySeconds > 0;
    }

    /** Whether a foe with this much health left can be trapped as you step out. */
    public boolean traps(double health, double maxHealth) {
        return trap && maxHealth > 0 && health > 0 && health <= maxHealth * TRAP_HEALTH;
    }
}
