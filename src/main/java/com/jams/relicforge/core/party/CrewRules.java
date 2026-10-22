package com.jams.relicforge.core.party;

import java.util.List;
import java.util.UUID;

/**
 * Crews (the party system, design /mnt/project-files/party/party-system-design.md, Jams's answers G1-G14 all A): the
 * numbers and the small decisions, kept out of Minecraft so they can be tested.
 *
 * <p>A Crew is a handful of players who count as one side: their powers never touch each other (G4A), support powers
 * still help strangers outside PvP (G3A), research and Ledger credit split between the Crew rather than whoever stands
 * near (G9A), each Crew-mate rolls their own relic on a shared kill (G10A), and the Backrooms keep one Overtime clock
 * per Crew on a floor (G14A).
 */
public final class CrewRules {
    private CrewRules() {}

    /** Most players in one Crew (G2A); the server config {@code crews.size} overrides it. */
    public static final int DEFAULT_SIZE = 4;
    /** An offer lapses after this long (ticks). */
    public static final int OFFER_TICKS = 30 * 20;
    /** After leaving (or being put out of) a Crew, how long before joining another (minutes; config {@code crews.rejoinLockMinutes}). */
    public static final int DEFAULT_REJOIN_LOCK_MINUTES = 5;
    /** A Crew-mate from this recently (ticks) still counts as one for PvP rewards: killing them pays nothing. */
    public static final long RECENT_MATE_TICKS = 30L * 60 * 20;
    /** A leader away this long (ticks) hands the lead to the next member who is here. */
    public static final long LEADER_AWAY_TICKS = 10L * 60 * 20;
    /** Hurt by, or hurting, a player this recently (ticks): no offers sent or taken (no joining mid-fight). */
    public static final long COMBAT_TICKS = 200;
    /** How far a Crew-mate may be from a kill and still share it (research, Ledger), as the Ledger's party range. */
    public static final double SHARE_RANGE = 48;
    /** Crew status (bars, cells, where they are) goes out this often (ticks): 4 a second. */
    public static final int STATUS_EVERY = 5;
    /** Lasting status cells shown on a Crew frame (G6A). */
    public static final int FRAME_CELLS = 4;
    /** Longest Crew name. */
    public static final int NAME_MAX = 24;

    // --- downed (G8A) ---------------------------------------------------------------------------------------------

    /** A downed player bleeds out after this long (ticks). */
    public static final int DOWNED_TICKS = 20 * 20;
    /** Holding use on a downed Crew-mate this long (ticks) picks them up. */
    public static final int REVIVE_TICKS = 3 * 20;
    /** A gap in the holding longer than this (ticks) starts the count again (holding use repeats every 4 ticks). */
    public static final int REVIVE_GAP = 10;
    /** Health a picked-up player stands with, as a share of their most. */
    public static final double REVIVE_HEALTH = 0.3;
    /** A killing blow only downs a player with a Crew-mate standing this close (blocks) to pick them up. */
    public static final double DOWNED_RANGE = 32;
    /** How close (blocks) a reviver must stay. */
    public static final double REVIVE_REACH = 4;

    // --- cross-casting (G12A) -------------------------------------------------------------------------------------

    /** Two Crew-mates' different elements on one target within this long (ticks) set off a combo. */
    public static final int COMBO_WINDOW = 30;
    /** A target that suffered a combo is spared another this long (ticks). */
    public static final int COMBO_COOLDOWN = 60;
    /** The most a combo deals, as a share of the blow that set it off, before its own power. */
    public static final double COMBO_DAMAGE_CAP = 40;

    // --- the Crew bond (design 5b.2) --------------------------------------------------------------------------------

    /** Crew-mates within this far (blocks) count for a bond's "crew" count. */
    public static final double BOND_RANGE = 16;

    /** Crew colours: the Works palette's strong hues, so frames, name tints and pips read in any light. */
    public static final List<Integer> COLOURS = List.of(0xE0B040, 0x4FB0E8, 0xE0603C, 0x6CC46A, 0xB070E0, 0xE070A8, 0x48C8B8, 0xD8D8D8);

    /** A Crew's colour by its index (wraps). */
    public static int colour(int index) {
        return COLOURS.get(Math.floorMod(index, COLOURS.size()));
    }

    /** Whether one more may join a Crew of {@code size} under {@code cap}. */
    public static boolean room(int size, int cap) {
        return size < Math.max(2, cap);
    }

    /** Whether {@code player}, locked until game time {@code lockedUntil}, may join a Crew at {@code now}. */
    public static boolean unlocked(long lockedUntil, long now) {
        return now >= lockedUntil;
    }

    /** When someone who left at {@code now} may join again, with a lock of {@code minutes}. */
    public static long lockUntil(long now, int minutes) {
        return now + Math.max(0, minutes) * 60L * 20;
    }

    /** Whether a past Crew-mate who parted at {@code parted} still counts as one at {@code now} (PvP rewards). */
    public static boolean recentMate(long parted, long now) {
        return parted > Long.MIN_VALUE && now - parted < RECENT_MATE_TICKS;
    }

    /**
     * Who leads after {@code leaving} goes (or is away too long): the first other member, in joining order, who is
     * here ({@code here}), else the first other member; null if nobody's left.
     */
    public static UUID nextLeader(List<UUID> members, UUID leaving, java.util.function.Predicate<UUID> here) {
        UUID fallback = null;
        for (UUID u : members) {
            if (u.equals(leaving)) continue;
            if (here.test(u)) return u;
            if (fallback == null) fallback = u;
        }
        return fallback;
    }

    /** A Crew name cut to size, with control characters taken out; empty stays empty. */
    public static String cleanName(String name) {
        if (name == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : name.trim().toCharArray()) {
            if (c < 32 || c == 127 || c == '§') continue;
            b.append(c);
            if (b.length() >= NAME_MAX) break;
        }
        return b.toString().trim();
    }

    /**
     * The Backrooms' Overtime clock for a Crew on one floor (G14A): the longest any member present has been inside, so
     * someone fresh joining doesn't reset the floor's danger.
     */
    public static long sharedOvertime(long mine, List<Long> matesHere) {
        long best = mine;
        for (long t : matesHere) best = Math.max(best, t);
        return best;
    }

    /** How a revive is going: its share done, 0 to 1. */
    public static double reviveShare(int heldTicks) {
        return Math.max(0, Math.min(1, heldTicks / (double) REVIVE_TICKS));
    }

    /** A combo's damage: the blow that set it off times the combo's power, capped. */
    public static double comboDamage(double triggerDamage, double power) {
        return Math.min(COMBO_DAMAGE_CAP, Math.max(0, triggerDamage) * Math.max(0, power));
    }
}
