package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.List;

/**
 * The Rosetta signage (rf667, Jams "Build 1-7"): the building's own signs, put up through the Backrooms, each pairing
 * House Script with something a player can already read, so the script is learnt by looking round, never told.
 * <ul>
 *   <li>{@link Kind#NUMBER}: room and unit numbers, Arabic over the House numerals.</li>
 *   <li>{@link Kind#LEVEL}: a level's directory sign, its name beside its word.</li>
 *   <li>{@link Kind#CLOCK}: a wall clock with the four times of day at their quarters, its hand on the hour now.</li>
 *   <li>{@link Kind#ARROW}: an arrow that points the real way it names (a compass way, or up or down at a lift).</li>
 *   <li>{@link Kind#WORD}: a noun stencilled on its thing (a door over a lift).</li>
 *   <li>{@link Kind#FLOOR}: a Parkade pillar's storey marking, "P" and its number beside FLOOR and the numeral.</li>
 *   <li>{@link Kind#PLACARD}: a safety pictogram over its verb; crossed out, over NOT and the verb.</li>
 * </ul>
 * Signs keep words, not glyphs: the glyphs are written from the world's script when sent, so a season turn rewrites them. Pure.
 */
public final class Signage {
    private Signage() {}

    public enum Kind { NUMBER, LEVEL, CLOCK, ARROW, WORD, FLOOR, PLACARD,
        /** Audit Q6 A: a lift's call plate (up and down), pressed to call floors in order. */
        CALL }

    /** What a call plate keys: up, down and the floors it has (0-7), in the order the script's glyphs fall. */
    public static final Word[] CALL_KEYS = {Word.UP, Word.DOWN, Word.ZERO, Word.ONE, Word.TWO, Word.THREE, Word.FOUR, Word.FIVE, Word.SIX, Word.SEVEN};

    /** A number's digits as numeral words. */
    public static Word[] digits(int n) {
        String s = Integer.toString(Math.abs(n));
        Word[] out = new Word[s.length()];
        for (int i = 0; i < s.length(); i++) out[i] = Word.digit(s.charAt(i) - '0');
        return out;
    }

    /** The word for a Backrooms level id, or null for a level the script has no word for. */
    public static Word level(String id) {
        for (int i = 0; i < Word.LEVEL_IDS.length; i++) if (Word.LEVEL_IDS[i].equals(id)) return Word.level(i);
        return null;
    }

    /** The name a level's directory sign prints. */
    public static String levelName(String id) {
        return id.replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
    }

    /** The clock: its four words, in order round the dial from the top (noon), clockwise. */
    public static final Word[] DIAL = {Word.NOON, Word.DUSK, Word.MIDNIGHT, Word.DAWN};

    /**
     * Where the hand points at {@code dayTime}, in turns clockwise from the top. Each time of day's middle
     * ({@link SealRules#timeOfDay}: dawn 2000, noon 8000, dusk 14000, midnight 20000) sits under its word.
     */
    public static double hand(long dayTime) {
        return Math.floorMod(dayTime - 8000, 24000) / 24000.0;
    }

    /** The verbs a placard can show, each with its pictogram. */
    public static final Word[] VERBS = {Word.KNOCK, Word.WAIT, Word.BURN, Word.SLEEP, Word.OPEN, Word.RING};

    /**
     * Pictograms, 10 by 10, '#' inked, top row first: a fist on a door, an hourglass, a flame, a bed, a door ajar,
     * a bell ringing.
     */
    static final String[][] PICTOGRAMS = {
            {"######....", "#....#....", "#....#.##.", "#....####.", "#...#####.", "#...#####.", "#....####.", "#....#....", "#....#....", "######...."},
            {"##########", ".#......#.", "..#....#..", "...#..#...", "....##....", "....##....", "...#..#...", "..#.##.#..", ".#.####.#.", "##########"},
            {"....#.....", "....##....", "...###....", "...####...", "..#####.#.", "..######..", ".###..###.", ".##....##.", ".##....##.", "..######.."},
            {"..........", "#.........", "#.##......", "#.##......", "#.########", "##########", "#........#", "#........#", "..........", ".........."},
            {"######....", "#....#....", "#...#.#...", "#..#..#...", "#.#...#...", "##..#.#...", "#.#...#...", "#..#..#...", "#...#.#...", "######...."},
            {"....##....", "...####...", "#.######.#", ".#######..", "#.######.#", "..######..", ".########.", "##########", "....##....", ".........."},
    };

    /** Pictogram {@code verb}'s ink, {@code [row][col]}, or null for a verb with none. */
    public static boolean[][] pictogram(Word verb) {
        for (int i = 0; i < VERBS.length; i++) {
            if (VERBS[i] != verb) continue;
            boolean[][] out = new boolean[10][10];
            for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) out[r][c] = PICTOGRAMS[i][r].charAt(c) == '#';
            return out;
        }
        return null;
    }

    /**
     * Which placard a level hangs, from a roll in [0, 1): what's done or not done there. Returns {verb ordinal, crossed 0/1}.
     */
    public static int[] placard(String level, double roll) {
        record P(Word verb, boolean not) {}
        List<P> ps = new ArrayList<>();
        switch (level == null ? "" : level) {
            case "hotel" -> { ps.add(new P(Word.SLEEP, false)); ps.add(new P(Word.KNOCK, false)); ps.add(new P(Word.BURN, true)); }
            case "library" -> { ps.add(new P(Word.BURN, true)); ps.add(new P(Word.WAIT, false)); ps.add(new P(Word.RING, true)); }
            case "school" -> { ps.add(new P(Word.RING, false)); ps.add(new P(Word.SLEEP, true)); ps.add(new P(Word.WAIT, false)); }
            case "boiler_rooms" -> { ps.add(new P(Word.BURN, false)); ps.add(new P(Word.OPEN, true)); ps.add(new P(Word.WAIT, false)); }
            case "pool_rooms" -> { ps.add(new P(Word.SLEEP, true)); ps.add(new P(Word.WAIT, false)); ps.add(new P(Word.BURN, true)); }
            case "mall" -> { ps.add(new P(Word.OPEN, false)); ps.add(new P(Word.WAIT, false)); ps.add(new P(Word.SLEEP, true)); }
            case "parkade" -> { ps.add(new P(Word.WAIT, false)); ps.add(new P(Word.BURN, true)); ps.add(new P(Word.SLEEP, true)); }
            default -> { ps.add(new P(Word.KNOCK, false)); ps.add(new P(Word.OPEN, true)); ps.add(new P(Word.WAIT, false)); ps.add(new P(Word.SLEEP, true)); }
        }
        P p = ps.get(Math.min(ps.size() - 1, (int) (Math.max(0, roll) * ps.size())));
        return new int[] {p.verb.ordinal(), p.not ? 1 : 0};
    }

    /** A placard's words: the verb, or NOT and the verb. */
    public static Word[] placardWords(Word verb, boolean crossed) {
        return crossed ? new Word[] {Word.NOT, verb} : new Word[] {verb};
    }
}
