package com.jams.relicforge.core.secret;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The shared hours played (secrets design, "Pacing by hours played", S28 A, Jams 2026-10-31: everyone shares the
 * experience, not one player while the others are offline). Every player online and not idle adds their time to one
 * clock, but at most {@link #DAY_CAP} per real day. A main-path step also needs breadth: at least half the active roster
 * (players seen in the last {@link #ROSTER_DAYS} days) must have added {@link #BREADTH} since the last main seal opened.
 * Times in ticks, days as real epoch days. Pure.
 */
public final class InvestigationClock {
    /** Most one player adds in a real day: three hours. */
    public static final long DAY_CAP = 3 * 72000L;
    /** What a player must add after a main seal to count toward the next one: an hour. */
    public static final long BREADTH = 72000L;
    /** Players seen within this many real days are the roster. */
    public static final int ROSTER_DAYS = 14;
    /**
     * Audit 2026-11-04 Q2 A: only players who have added this much in all count toward the roster, so a visitor who
     * looked in for ten minutes doesn't hold the breadth rule (or the quorum) up for a fortnight. Two hours.
     */
    public static final long ROSTER_MIN = 2 * 72000L;

    /** One player's part. */
    public static final class Hand {
        /** The real day {@link #today} counts, and what they've added on it. */
        public long day, today;
        /** The last real day they added anything. */
        public long seen;
        /** All they've ever added; what since the last main seal. */
        public long total, sinceMain;
    }

    /** The clock itself: all counted hours, in ticks. */
    public long ticks;
    public final Map<UUID, Hand> hands = new HashMap<>();

    /** {@code id} played {@code t} ticks on real day {@code day}; how many of them counted. */
    public long add(UUID id, long t, long day) {
        Hand h = hands.computeIfAbsent(id, k -> new Hand());
        if (h.day != day) {
            h.day = day;
            h.today = 0;
        }
        long counted = Math.max(0, Math.min(t, DAY_CAP - h.today));
        h.today += counted;
        h.total += counted;
        h.sinceMain += counted;
        h.seen = day;
        ticks += counted;
        return counted;
    }

    /** Whether {@code h} is on the roster on {@code day}: seen within {@link #ROSTER_DAYS} and {@link #ROSTER_MIN} played in all. */
    static boolean onRoster(Hand h, long day) {
        return day - h.seen < ROSTER_DAYS && h.total >= ROSTER_MIN;
    }

    /** Players on the roster on {@code day}; never less than one. */
    public int roster(long day) {
        int n = 0;
        for (Hand h : hands.values()) if (onRoster(h, day)) n++;
        return Math.max(1, n);
    }

    /** Roster players who have added {@link #BREADTH} since the last main seal. */
    public int contributors(long day) {
        int n = 0;
        for (Hand h : hands.values()) if (onRoster(h, day) && h.sinceMain >= BREADTH) n++;
        return n;
    }

    /** Whether enough different people have played since the last main seal for the next main-path step. */
    public boolean breadth(long day) {
        return contributors(day) * 2 >= roster(day);
    }

    /** Players who must be present together to open a main-path seal: 1 for a roster of 1-2, 2 for 3-5, 3 for 6 or more. */
    public static int quorum(int roster) {
        return roster <= 2 ? 1 : roster <= 5 ? 2 : 3;
    }

    /** A main seal opened: breadth starts over. */
    public void mainOpened() {
        for (Hand h : hands.values()) h.sinceMain = 0;
    }

    /** Shared hours, for readouts. */
    public double hours() {
        return ticks / 72000.0;
    }
}
