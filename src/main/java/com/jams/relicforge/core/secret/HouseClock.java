package com.jams.relicforge.core.secret;

/**
 * The building's own clock (audit 2026-11-04 Q3 A, Jams): the hours a Fact keys on (dawn, noon, dusk, midnight) run on
 * game time, which sleeping and a stopped daylight cycle never skip, so one player asleep in the overworld can't take
 * midnight away from a Crew down in the Backrooms. A world's offset lines it up with the sky's day when it is first set
 * (live worlds keep the hour they were at); after that the two drift apart each time someone sleeps. The value reads
 * like a day time: {@code floorMod(t, 24000)} is the hour of the day, {@code floorDiv(t, 24000)} the day. Pure.
 */
public final class HouseClock {
    private HouseClock() {}

    /** The building's time now, from the game time and the world's offset. */
    public static long time(long gameTime, long offset) {
        return gameTime + offset;
    }

    /** The offset that makes the building's time read {@code houseTime} at {@code gameTime}. */
    public static long offsetFor(long gameTime, long houseTime) {
        return houseTime - gameTime;
    }

    /** Client side: the world's offset as the server last sent it (0 until then). */
    public static volatile long clientOffset;
}
