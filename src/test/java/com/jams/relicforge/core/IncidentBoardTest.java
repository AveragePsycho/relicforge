package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 3: the Incident Board's pins, threads, drawer, tells and the three-at-once Key. */
class IncidentBoardTest {
    static Evidence clue(SecretWeb w, int c) {
        return new Evidence(Evidence.Kind.PAGE, c, 0, w.glyphs(w.clues.get(c)), "torn_page", true, "Jams");
    }

    @Test
    void tautOnlyBetweenCluesOfOneFactAndBrassWhenAllAreStrung() {
        SecretWeb w = SecretWeb.roll(3, Tuning.STANDARD);
        SecretWeb.Fact f = w.facts.get(0), g = w.facts.get(1);
        Board b = new Board();
        Board.Pin a = b.pin(clue(w, f.clues()[0]), null, "a", 0.1f, 0.1f);
        Board.Pin a2 = b.pin(clue(w, f.clues()[1]), null, "a", 0.2f, 0.1f);
        Board.Pin a3 = b.pin(clue(w, f.clues()[2]), null, "a", 0.3f, 0.1f);
        Board.Pin other = b.pin(clue(w, g.clues()[0]), null, "a", 0.5f, 0.5f);
        Board.Pin note = b.pin(null, "  the bell? ", "a", 0.6f, 0.6f);
        assertEquals("the bell?", note.note);
        assertTrue(b.thread(a.id, other.id));
        assertFalse(b.taut(b.threads.get(0), w, 0), "unrelated cards hang slack");
        assertTrue(b.thread(a.id, a2.id));
        assertTrue(b.taut(b.threads.get(1), w, 0));
        assertFalse(b.taut(b.threads.get(1), w, 1), "an old season's cards are only keepsakes");
        assertFalse(b.thread(a2.id, a.id), "one thread per pair");
        assertTrue(b.brass(w, 0).isEmpty(), "two of three strung isn't brass");
        // the third through a note still counts
        b.thread(a2.id, note.id);
        b.thread(note.id, a3.id);
        assertEquals(java.util.Set.of(a.id, a2.id, a3.id), b.brass(w, 0));
        assertFalse(b.taut(b.threads.get(0), SecretWeb.roll(3, Tuning.CRYPTIC), 0), "cryptic: no taut threads");
    }

    @Test
    void unpinGoesToTheDrawerWithItsThreadsCut() {
        Board b = new Board();
        Board.Pin x = b.pin(null, "x", "a", 0, 0), y = b.pin(null, "y", "a", 1, 1);
        b.thread(x.id, y.id);
        assertTrue(b.unpin(x.id, 1000));
        assertTrue(b.threads.isEmpty());
        assertEquals(1, b.drawer.size());
        assertTrue(b.restore(0));
        assertNotNull(b.find(x.id));
        b.unpin(y.id, 0);
        assertTrue(b.expire(Board.DRAWER_KEEP + 1));
        assertTrue(b.drawer.isEmpty());
        assertNull(b.pin(null, "   ", "a", 0, 0), "an empty note isn't pinned");
        assertEquals(1f, b.pin(null, "far", "a", 7, -3).x);
    }

    @Test
    void threeRightAtOnceInkAndOneAtATimeNever() {
        SecretWeb w = SecretWeb.roll(8, Tuning.STANDARD);
        Board b = new Board();
        int door = w.script.glyph(Word.DOOR), bell = w.script.glyph(Word.BELL), three = w.script.glyph(Word.THREE);
        int wrong = w.script.glyph(Word.SKY);
        assertEquals(0, b.guess(door, Word.DOOR.ordinal(), w.script));
        assertEquals(0, b.guess(bell, Word.BELL.ordinal(), w.script));
        assertEquals(0, b.guess(wrong, Word.WALL.ordinal(), w.script), "two right and one wrong: nothing");
        assertEquals(3, b.guess(three, Word.THREE.ordinal(), w.script));
        assertEquals(Word.DOOR, b.inkedWord(door));
        assertNull(b.inkedWord(wrong));
        assertEquals(0, b.guess(door, Word.SKY.ordinal(), w.script), "inked is for good");
        assertEquals(Word.DOOR, b.inkedWord(door));
        // brute force one glyph at a time against the inked ones: never enough
        List<Integer> inks = new ArrayList<>();
        for (Word guess : Word.values()) inks.add(b.guess(wrong, guess.ordinal(), w.script));
        assertTrue(inks.stream().allMatch(n -> n == 0));
        assertTrue(b.season(1));
        assertNull(b.inkedWord(door), "a new secret, a clean Key");
    }
}
