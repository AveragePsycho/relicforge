package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.BoardJoin;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf655: Incident Boards join up to 4x3, every board of a group agrees on it, and pin holes. */
class BoardJoinTest {
    static BoardJoin.Cells wall(int w, int h) {
        return (i, j) -> i >= 0 && i < w && j >= 0 && j < h;
    }

    static BoardJoin.Cells of(Set<Long> cells) {
        return (i, j) -> cells.contains(((long) i << 32) | (j & 0xFFFFFFFFL));
    }

    @Test
    void wholeWallsJoinUpToFourByThree() {
        for (int w = 1; w <= 9; w++)
            for (int h = 1; h <= 7; h++) {
                BoardJoin.Cells c = wall(w, h);
                for (int i = 0; i < w; i++)
                    for (int j = 0; j < h; j++) {
                        int[] g = BoardJoin.group(c, i, j);
                        assertTrue(g[2] >= 1 && g[2] <= BoardJoin.COLS && g[3] >= 1 && g[3] <= BoardJoin.ROWS);
                        assertTrue(i >= g[0] && i < g[0] + g[2] && j >= g[1] && j < g[1] + g[3]);
                        // every board in the group sees the same group
                        for (int x = 0; x < g[2]; x++)
                            for (int y = 0; y < g[3]; y++) assertArrayEquals(g, BoardJoin.group(c, g[0] + x, g[1] + y), w + "x" + h);
                    }
            }
        assertArrayEquals(new int[] {0, 0, 4, 3}, BoardJoin.group(wall(4, 3), 2, 1));
        assertArrayEquals(new int[] {4, 0, 1, 1}, BoardJoin.group(wall(5, 1), 4, 0));
    }

    @Test
    void oddShapesNeverOverlap() {
        java.util.Random r = new java.util.Random(7);
        for (int t = 0; t < 300; t++) {
            Set<Long> cells = new HashSet<>();
            for (int k = 0; k < 14; k++) cells.add(((long) r.nextInt(6) << 32) | r.nextInt(5));
            BoardJoin.Cells c = of(cells);
            for (long cell : cells) {
                int i = (int) (cell >> 32), j = (int) cell;
                int[] g = BoardJoin.group(c, i, j);
                for (int x = 0; x < g[2]; x++)
                    for (int y = 0; y < g[3]; y++) {
                        assertTrue(c.board(g[0] + x, g[1] + y));
                        assertArrayEquals(g, BoardJoin.group(c, g[0] + x, g[1] + y));
                    }
            }
        }
    }

    @Test
    void absorbKeepsPinsWhereTheyWereOnTheWall() {
        SecretWeb w = SecretWeb.roll(3, Tuning.STANDARD);
        Board a = new Board(), b = new Board();
        Board.Pin p = b.pin(IncidentBoardTest.clue(w, 0), null, "x", 0.5f, 0.5f);
        Board.Pin q = b.pin(null, "note", "x", 0f, 0f);
        b.thread(p.id, q.id);
        a.pin(null, "mine", "y", 0.2f, 0.2f);
        // b sits at the right of a two-wide, one-high board
        a.absorb(b, 1, 0, 2, 1, 0);
        assertEquals(3, a.pins.size());
        assertTrue(b.pins.isEmpty());
        assertEquals(1, a.threads.size());
        Board.Pin moved = a.pins.get(1);
        assertEquals(0.75f, moved.x, 1e-6);
        assertEquals(0.5f, moved.y, 1e-6);
    }

    @Test
    void pinHolesForPlacesNobodyOnTheBoardHasBeen() {
        SecretWeb w = SecretWeb.roll(11, Tuning.STANDARD);
        int clue = -1;
        String level = null;
        for (SecretWeb.Clue c : w.clues) {
            level = SealRules.level(w.facts.get(c.fact()));
            if (level != null) {
                clue = c.id();
                break;
            }
        }
        assertTrue(clue >= 0);
        Board b = new Board();
        Board.Pin p = b.pin(new Evidence(Evidence.Kind.PAGE, clue, 0, w.glyphs(w.clues.get(clue)), "torn_page", true, "Jams"), null, "Ana", 0, 0);
        String l = level;
        assertTrue(b.holes(w, 0, (n, lv) -> false).contains(p.id));
        assertFalse(b.holes(w, 0, (n, lv) -> n.equals("Jams") && lv.equals(l)).contains(p.id), "the finder has been");
        assertFalse(b.holes(w, 0, (n, lv) -> n.equals("Ana") && lv.equals(l)).contains(p.id), "whoever pinned it has been");
        assertTrue(b.holes(SecretWeb.roll(11, Tuning.CRYPTIC), 0, (n, lv) -> false).isEmpty(), "cryptic: no pin holes");
    }
}
