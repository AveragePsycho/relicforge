package com.jams.relicforge.core.gate;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.WaygateRite;

/**
 * What a waygate relic can do (rf118), read from its rite with the relic's rarity filling in whatever
 * a relic forged before rf118 doesn't carry:
 *
 * <ul>
 *   <li><b>Rare</b>: a linked pair, cast and cast again; both gates lead to each other while it lasts.</li>
 *   <li><b>Fabled</b>: also one checkpoint, set from the relic's panel; sneak-cast opens a gate home to it
 *       from any distance.</li>
 *   <li><b>Mythic</b>: several named checkpoints, and permanent portals between them (a network that
 *       stays open with nobody casting).</li>
 * </ul>
 *
 * @param range       most blocks between the two gates of a cast pair
 * @param seconds     how long a cast pair (or a gate home) stays open
 * @param passage     who may pass (WaygateRite SELF, ALLIES or ANYONE)
 * @param checkpoints how many checkpoints the relic keeps (0 at Rare)
 * @param network     whether checkpoints can hold permanent portals to each other (Mythic)
 * @param far         gates home and portals reach other dimensions (the far_shore motif)
 * @param fling       0, or how hard a gate throws whoever steps out (the slingshot motif)
 * @param rest        0, or seconds of regeneration and speed for you and allies stepping out (the waystation motif)
 */
public record GateSpec(int range, int seconds, String passage, int checkpoints, boolean network, boolean far, double fling, int rest) {
    /** Checkpoints by tier from Rare, and the extra a lone Mythic rite keeps. */
    public static final int[] CHECKPOINTS = {0, 1, 4};
    public static final int ALONE_CHECKPOINTS = 2;
    /** The most any relic keeps. */
    public static final int MAX_CHECKPOINTS = 8;
    /** How hard the slingshot motif throws (blocks a tick, before the exit's lift). */
    public static final double FLING = 1.25;
    public static final double FLING_LIFT = 0.42;
    /** Seconds of the waystation motif's regeneration and speed. */
    public static final int REST = 6;

    public static GateSpec of(Rite rite, Rarity rarity) {
        int t = Math.max(0, Math.min(2, rarity.ordinal() - Rarity.RARE.ordinal()));
        int checkpoints = Math.max(0, Math.min(MAX_CHECKPOINTS, rite.integer("checkpoints", CHECKPOINTS[t])));
        boolean network = rite.integer("network", rarity == Rarity.MYTHIC ? 1 : 0) > 0 && checkpoints > 1;
        return new GateSpec(rite.integer("range", 24), rite.integer("seconds", 20), WaygateRite.passage(rite), checkpoints, network,
                rite.integer("far", 0) > 0, Math.max(0, rite.num("fling", 0)), Math.max(0, rite.integer("rest", 0)));
    }

    /** Whether sneak-cast and the panel can open a gate home. */
    public boolean homeGates() {
        return checkpoints > 0;
    }
}
