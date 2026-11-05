package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

/**
 * Seal stamps (final review Q1 A, Jams 2026-11-03): each seal of a world's secret has its own mark, a small blocky
 * stamp, printed in the corner of every card its clues make (the Casebook, the boards) and pressed into the plate of
 * its site's panel. Which mark goes to which seal is rolled per secret, so a mark means nothing on the next world; the
 * match is made by eye and the site still has to be found. Pure.
 */
public final class SealStamps {
    private SealStamps() {}

    /** Size of a mark, in cells. */
    public static final int SIZE = 5;

    /** The marks, {@link #SIZE} by {@link #SIZE}, '#' inked, top row first. Every one different under any turn. */
    static final String[][] MARKS = {
            {"#####", "#...#", "#.#.#", "#...#", "#####"},   // a box with a dot
            {"..#..", ".###.", "#####", ".###.", "..#.."},   // a diamond
            {"#...#", ".#.#.", "..#..", ".#.#.", "#...#"},   // a saltire
            {"..#..", "..#..", "#####", "..#..", "..#.."},   // a cross
            {"#####", "....#", "..###", "..#..", "..#.."},   // a hook
            {"..#..", ".#.#.", "#...#", "#####", "....."},   // a gable
            {"#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####"},   // a comb
            {"###..", "#.#..", "#####", "..#.#", "..###"},   // two links
            {".###.", "#...#", "#.#.#", "#...#", ".###."},   // an eye
            {"#....", "##...", "###..", "####.", "#####"},   // a wedge
            {"#####", "#....", "#.###", "#...#", "#####"},   // a spiral
            {"..#..", "..#..", ".###.", "#.#.#", "..#.."},   // an anchor
            {"##.##", "##.##", ".....", "##.##", "##.##"},   // four squares
            {"#.#.#", ".....", "#.#.#", ".....", "#.#.#"},   // nine dots
            {"..###", "..#..", "###..", "#....", "#...."},   // a stair
            {"#####", ".#.#.", ".#.#.", ".#.#.", "#####"},   // a gate
            {"#####", "#...#", "#...#", "#...#", "#####"},   // a frame
            {"#...#", "#...#", "#####", "#...#", "#...#"},   // a rung
            {"#####", "..#..", "..#..", "..#..", "..#.."},   // a post
            {"##...", "##...", ".....", "...##", "...##"},   // two blocks
            {"#....", ".#...", "..#..", "...#.", "....#"},   // a slash
            {"###..", "#.#..", "###..", ".....", "....."},   // a ring in the corner
            {"#.#.#", "#.#.#", ".....", ".....", "#####"},   // a rake
            {"..#..", ".#.#.", "#.#.#", ".#.#.", "..#.."},   // a lozenge
            {"#####", "#####", ".....", ".....", "....."},   // a lintel
    };

    public static int count() {
        return MARKS.length;
    }

    /** The mark of seal {@code seal} under the secret {@code seed}: every seal of one secret has a different one. */
    public static int stamp(long seed, int seal) {
        if (seal < 0) return -1;
        int[] order = new int[MARKS.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("stamps")));
        for (int i = order.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1), t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        return order[seal % order.length];
    }

    /** The stamp of clue {@code clue}'s seal in {@code w}, or -1. */
    public static int ofClue(SecretWeb w, int clue) {
        if (clue < 0 || clue >= w.clues.size()) return -1;
        return stamp(w.seed, w.facts.get(w.clues.get(clue).fact()).seal());
    }

    /** Whether cell (col, row) of mark {@code m} is inked. */
    public static boolean inked(int m, int col, int row) {
        if (m < 0 || m >= MARKS.length || col < 0 || row < 0 || col >= SIZE || row >= SIZE) return false;
        return MARKS[m][row].charAt(col) == '#';
    }
}
