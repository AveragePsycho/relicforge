package com.jams.relicforge.core.nav;

import com.jams.relicforge.core.relic.Rarity;

/**
 * The numbers behind a survey relic (rf101, Navigation: Jams chose a cast relic). Casting raises a
 * {@link SandTable} of the land around you, rolls a {@link Clew} toward your waymark, and sends a pulse of dust
 * out across the ground that settles on everyone and everything it reaches. The waymark is its own relic
 * (rf107, Jams): casting rolls the thread to your stake, sneak-casting drives the stake where you look
 * ({@link #WAYMARK_ACTION}, through core.cast.CastBindings).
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

    /**
     * Slices (Jams: still useful in a cave or the Backrooms): underground the map is a floor plan of your level.
     * A column is a wall when two of the three blocks from your feet up are solid. Each column is at most
     * {@link #SLICE_SPAN} blocks, so passages show. {@link #SLICE_STEP} blocks is how far a floor may drop and
     * still read as floor, and how far up or down looking steeply moves the slice; walls are drawn
     * {@link #SLICE_WALL} above your level so they stand clear of the floors.
     */
    public static final double SLICE_SPAN = 1.0;
    public static final int SLICE_STEP = 6, SLICE_WALL = 6, SLICE_DEPTH = 6;
    public static final float SLICE_TILT = 50;

    /** The land the map shows and the pulse reaches, in blocks out from you: 32 at Common, +16 a tier. */
    public static double radius(Rarity rarity) {
        return 32 + 16 * rarity.ordinal();
    }
}
