package com.jams.relicforge.core.archivist.fight;

/**
 * Act 1's clock (archivist finale, section 4): what the Archivist does to the dish, and when. Every time is in ticks
 * of the fight's own clock, which only runs while someone is online (F5), counted from the first blow on the dome.
 *
 * <p>Three blows twenty seconds apart crack, bow and burst the dome; debris rains for minutes after. Then the arms:
 * a taking every few minutes near someone (faster the more are online), one of its own arms putting a hill back
 * wrong way up after every third, a field station dropped now and then, and cracks opening round the wall one by one,
 * each with a Backrooms level bleeding in from it. It keeps striking the dome, a little wider each time. All of it is
 * capped, so a long Act 1 can't eat the world.
 */
public final class Pace {
    private Pace() {}

    public static final int STRIKES = 3;
    public static final long STRIKE_GAP = 400;
    /** The third blow bursts the dome. */
    public static final long BURST = (STRIKES - 1) * STRIKE_GAP;
    /** After the burst it strikes again every so often, the tear spreading. */
    public static final long STRIKE_LATER = 6000;
    /** How long burning debris rains after the burst, and after each later blow. */
    public static final long DEBRIS = 3600, DEBRIS_LATER = 800;

    public static final long FIRST_TAKE = 900, TAKE_GAP = 4200, TAKE_GAP_MIN = 1600;
    public static final int MAX_TAKEN = 24;
    /** After every this many takings, one of its own arms puts a hill back down, wrong way up. */
    public static final int PUT_BACK_EVERY = 3;
    /** One taking in this many leaves a crater with the Backrooms showing in its floor. */
    public static final int POOL_EVERY = 3;

    /** When each crack in the wall opens, after the burst. */
    public static final long[] CRACKS = {1200, 7200, 15000, 24000};

    public static final long FIRST_STATION = 2400, STATION_GAP = 6000, STATION_GAP_MIN = 2400;
    public static final int MAX_STATIONS = 18;

    /** A tongue of the Backrooms grows this many blocks inland every {@link #BLEED_EVERY} ticks; a pool, one. */
    public static final int BLEED_STEP = 2;
    public static final long BLEED_EVERY = 50;

    /** When blow number {@code done} (0 based) lands. */
    public static long strikeAt(int done) {
        if (done < STRIKES) return done * STRIKE_GAP;
        return BURST + (done - STRIKES + 1) * STRIKE_LATER;
    }

    /** How far the dome is torn after {@code strikes} blows: cracked, bowed, burst, then wider each time. */
    public static float tear(int strikes) {
        if (strikes <= 0) return 0;
        if (strikes < STRIKES) return 0.1f * strikes;
        return Math.min(1f, 0.35f + 0.065f * (strikes - STRIKES));
    }

    /** How hard debris is raining at {@code t}, 0 to 1, given when the last blow landed. */
    public static float debris(long t, int strikes, long lastStrike) {
        if (strikes < STRIKES) return 0;
        long since = t - lastStrike;
        long life = strikes == STRIKES ? DEBRIS : DEBRIS_LATER;
        if (since < 0 || since > life) return 0;
        float k = 1 - since / (float) life;
        return strikes == STRIKES ? k : 0.5f * k;
    }

    /** Players online, as the pace sees them (at least one: nobody online, nothing runs at all). */
    static double crowd(int players) {
        return Math.sqrt(Math.max(1, players));
    }

    /** The wait between takings with this many online. */
    public static long takeGap(int players) {
        return Math.max(TAKE_GAP_MIN, (long) (TAKE_GAP / crowd(players)));
    }

    /** Whether a taking is due {@code t} into the fight, the last at {@code last} (Long.MIN_VALUE for none yet). */
    public static boolean takeDue(long t, long last, int taken, int players) {
        if (taken >= MAX_TAKEN || t < BURST + FIRST_TAKE) return false;
        return last == Long.MIN_VALUE || t - last >= takeGap(players);
    }

    /** Whether the taking just done (the {@code taken}th, 1 based) is followed by a hill put back. */
    public static boolean putsBack(int taken) {
        return taken > 0 && taken % PUT_BACK_EVERY == 0;
    }

    /** How many cracks should be open {@code t} into the fight. */
    public static int cracks(long t) {
        int n = 0;
        for (long at : CRACKS) if (t >= BURST + at) n++;
        return n;
    }

    public static long stationGap(int players) {
        return Math.max(STATION_GAP_MIN, (long) (STATION_GAP / crowd(players)));
    }

    /** How many stations may stand at once with this many online. */
    public static int maxStanding(int players) {
        return Math.min(6, 2 + Math.max(1, players));
    }

    public static boolean stationDue(long t, long last, int dropped, int standing, int players) {
        if (dropped >= MAX_STATIONS || standing >= maxStanding(players) || t < BURST + FIRST_STATION) return false;
        return last == Long.MIN_VALUE || t - last >= stationGap(players);
    }
}
