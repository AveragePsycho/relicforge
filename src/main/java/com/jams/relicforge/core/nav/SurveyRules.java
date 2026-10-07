package com.jams.relicforge.core.nav;

import com.jams.relicforge.core.relic.Rarity;

/**
 * The numbers behind a survey relic (rf101, Navigation: Jams chose a cast relic). Casting raises a
 * {@link SandTable} of the land around you, rolls a {@link Clew} toward your waymark, and sends a pulse of dust
 * out across the ground that settles on everyone and everything it reaches. Sneak-casting drives the waymark
 * stake where you look ({@link #WAYMARK_ACTION}, through core.cast.CastBindings).
 */
public final class SurveyRules {
    private SurveyRules() {}

    /** The press action that drives the waymark stake: sneak-cast, above the relic's own secondary. */
    public static final String WAYMARK_ACTION = "waymark";
    public static final int WAYMARK_PRIORITY = 5;
    /** How far you can drive a waymark by looking (blocks); further, it goes where you stand. */
    public static final double WAYMARK_REACH = 96;

    /** How long the map stands, and how long the thread lies there, in ticks. */
    public static final int TABLE_TICKS = 260, CLEW_TICKS = 600;
    /** How long the dust stays on what the pulse found, in ticks. */
    public static final int DUST_TICKS = 200;

    /** The land the map shows and the pulse reaches, in blocks out from you: 32 at Common, +16 a tier. */
    public static double radius(Rarity rarity) {
        return 32 + 16 * rarity.ordinal();
    }
}
