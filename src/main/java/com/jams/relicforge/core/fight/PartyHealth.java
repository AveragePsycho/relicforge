package com.jams.relicforge.core.fight;

/**
 * Polish audit 2026-10-25 P8 (F29): a Department Head (or the Leviathan) met by a party has more health, so four players
 * don't spend most of the fight against its plating. Health times 1 + {@link #PER_PLAYER} for each player in its room
 * past the first when the fight starts, counting at most {@link #CAP}. Its pace in seconds stays the same, so its fight
 * reader still judges the fight fairly.
 */
public final class PartyHealth {
    private PartyHealth() {}

    public static final double PER_PLAYER = 0.35;
    public static final int CAP = 4;

    /** The health multiplier for {@code players} in the room at the start (1 for one or none). */
    public static double multiplier(int players) {
        int n = Math.max(1, Math.min(CAP, players));
        return 1 + PER_PLAYER * (n - 1);
    }
}
