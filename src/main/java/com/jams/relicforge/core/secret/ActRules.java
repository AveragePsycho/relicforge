package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The tactile pass (Jams 2026-10-31: "maximize the in world usage of facts rather than in GUI"): a Fact that says to
 * do something is answered by doing it, where and when it says, never keyed on a panel. Only names, codes and words
 * (things that are only ever written) are still keyed. Pure: each check takes a Fact's line and what was done.
 * <ul>
 *   <li>Bell sequence: ring a bell in that level in that pattern (pauses split the groups, as knocks).</li>
 *   <li>Thin wall: knock on a wall in that level, facing that way, at that time of day.</li>
 *   <li>Place: crouch still at the spot (a bearing from spawn and a distance in tens of blocks; final review Q2 B).</li>
 *   <li>Rite: do the verb that many times in that level (open, ring, knock, burn, sleep, wait).</li>
 *   <li>Hour: crouch still by a door in that level at that time of day.</li>
 *   <li>Sleep spot: lie down in a bed in that level, its head that way, at that time of day.</li>
 *   <li>Wait time: crouch still that many seconds in that level, then stand.</li>
 *   <li>Head tell: be in the Head's room when it lands that move.</li>
 *   <li>Alloy word, brew order: make the recipe.</li>
 *   <li>Lift call (audit Q6 A): call the floors in order on a lift's call plate in that level, up or down as it says.</li>
 *   <li>Knock pattern, forge sequence: knocked or struck at the site, as before.</li>
 * </ul>
 */
public final class ActRules {
    private ActRules() {}

    /** Facts answered by an act out in the world (never on a panel). */
    public static final Set<FactKind> ACTS = EnumSet.of(FactKind.BELL_SEQUENCE, FactKind.THIN_WALL, FactKind.PLACE, FactKind.RITE,
            FactKind.HOUR, FactKind.SLEEP_SPOT, FactKind.WAIT_TIME, FactKind.HEAD_TELL, FactKind.ALLOY_WORD, FactKind.BREW_ORDER,
            FactKind.LIFT_CALL, FactKind.WAY);

    public static boolean act(FactKind k) {
        return ACTS.contains(k);
    }

    /** Blocks from the spot a Place Fact names that still count; seconds of crouching still that make an act. */
    public static final int PLACE_NEAR = 12, STILL = 3;
    /** Seconds of slack past a wait time. */
    public static final int WAIT_SLACK = 3;
    /** Ticks a rite's acts may take, first to last. */
    public static final int RITE_WINDOW = 1200;

    static int digit(int token) {
        return Word.values()[token].ordinal();
    }

    static String level(int token) {
        return Word.LEVEL_IDS[token - Word.LOBBY.ordinal()];
    }

    static int dir(int token) {
        return token - Word.NORTH.ordinal();
    }

    static int time(int token) {
        return token - Word.DAWN.ordinal();
    }

    /** A bell sequence's level and the strikes after BELL RING. */
    public static boolean bell(int[] line, String level, int[] groups) {
        if (!level(line[0]).equals(level) || groups.length != line.length - 3) return false;
        for (int i = 3; i < line.length; i++) if (digit(line[i]) != groups[i - 3]) return false;
        return true;
    }

    /** Knocks on a wall in {@code level}, the knocker facing {@code facing} (0 north .. 3 west), at time {@code time}. */
    public static boolean thinWall(int[] line, String level, int facing, int time, int knocks) {
        return knocks >= 2 && level(line[0]).equals(level) && dir(line[1]) == facing && time(line[3]) == time;
    }

    /**
     * Blocks in one unit of a Place line's distance. Final review Q2 B (Jams 2026-11-03): tens of blocks, the way a
     * player reads "4 0" east as forty-something; it was sixteens, which nothing taught.
     */
    public static final int PLACE_UNIT = 10;

    /** The spot a Place Fact names, as an offset from spawn {x, z}. */
    public static int[] place(int[] line) {
        int d = dir(line[0]), dist = (digit(line[1]) * 10 + digit(line[2])) * PLACE_UNIT;
        return switch (d) {
            case 0 -> new int[] {0, -dist};
            case 1 -> new int[] {dist, 0};
            case 2 -> new int[] {0, dist};
            default -> new int[] {-dist, 0};
        };
    }

    public static boolean atPlace(int[] line, int dx, int dz) {
        int[] p = place(line);
        long ex = dx - p[0], ez = dz - p[1];
        return ex * ex + ez * ez <= (long) PLACE_NEAR * PLACE_NEAR;
    }

    /**
     * Where a way line's bearing starts: after its frame, the words that name the dimension it counts in
     * (core.withheld.Suite#frame). None of those is a bearing, so the first bearing is where it starts.
     */
    public static int wayStart(int[] line) {
        for (int i = 0; i < line.length; i++) {
            if (FactKind.raw(line[i])) continue;
            int d = line[i] - Word.NORTH.ordinal();
            if (d >= 0 && d < 4) return i;
        }
        return 0;
    }

    /** A way line's frame: the words before its bearing. */
    public static List<Word> wayFrame(int[] line) {
        List<Word> out = new ArrayList<>();
        for (int i = 0; i < wayStart(line); i++) if (!FactKind.raw(line[i])) out.add(Word.values()[line[i]]);
        return out;
    }

    /** The spot a way line names, as an offset from its frame's anchor {x, z}: read like a Place line past its frame. */
    public static int[] way(int[] line) {
        int i = wayStart(line);
        if (i + 2 >= line.length) return new int[] {0, 0};
        return place(new int[] {line[i], line[i + 1], line[i + 2]});
    }

    /** Whether a spot {@code (dx, dz)} from the anchor is where a way line says (as near as a Place). */
    public static boolean atWay(int[] line, int dx, int dz) {
        int[] p = way(line);
        long ex = dx - p[0], ez = dz - p[1];
        return ex * ex + ez * ez <= (long) PLACE_NEAR * PLACE_NEAR;
    }

    /** A rite's verb, level and count: {@code done} of {@code verb} in {@code level}. */
    public static boolean rite(int[] line, Word verb, String level, int done) {
        return line[0] == verb.ordinal() && level(line[2]).equals(level) && done >= Math.max(1, digit(line[3]));
    }

    /** A rite's verb. */
    public static Word riteVerb(int[] line) {
        return Word.values()[line[0]];
    }

    /** An hour: crouched by a door in {@code level} at {@code time}. */
    public static boolean hour(int[] line, String level, int time) {
        return level(line[0]).equals(level) && time(line[1]) == time;
    }

    /** A sleep spot: in {@code level}, a bed's head toward {@code facing}, at {@code time}. */
    public static boolean sleep(int[] line, String level, int facing, int time) {
        return level(line[1]).equals(level) && dir(line[2]) == facing && time(line[3]) == time;
    }

    /** A wait: crouched still {@code seconds} in {@code level} (no less, a little more). */
    public static boolean waited(int[] line, String level, int seconds) {
        int want = digit(line[1]) * 10 + digit(line[2]);
        return level(line[3]).equals(level) && seconds >= want && seconds <= want + WAIT_SLACK;
    }

    /**
     * A Head's tell: its level and the move (by index in name order, of {@code moves}) landed. The tell's digit counts
     * round the Head's own moves, as its weakness does (audit rf675: a Head with three moves told "3" was never answerable).
     */
    public static boolean headTell(int[] line, String level, int move, int moves) {
        return moves > 0 && level(line[0]).equals(level) && Math.floorMod(digit(line[1]), moves) == move;
    }

    /** A lift call: in {@code level}, {@code called} keyed on a call plate (UP or DOWN, then floors), as the line says. */
    public static boolean liftCall(int[] line, String level, int[] called) {
        if (!level(line[0]).equals(level) || called.length != line.length - 1) return false;
        for (int i = 1; i < line.length; i++) if (called[i - 1] != line[i]) return false;
        return true;
    }

    /** The Facts of shut seals that an act of {@code kind} might answer, not yet answered. */
    public static List<SecretWeb.Fact> waiting(SecretWeb w, FactKind kind, Set<Integer> answered, Set<Integer> open) {
        List<SecretWeb.Fact> out = new ArrayList<>();
        for (SecretWeb.Fact f : w.facts) if (f.kind() == kind && !answered.contains(f.id()) && !open.contains(f.seal())) out.add(f);
        return out;
    }
}
