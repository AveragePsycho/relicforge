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

    /** Jams 2026-11-03: a board holds each card once, and the drawer can be emptied. */
    @Test
    void eachCardOnceAndTheDrawerEmpties() {
        SecretWeb w = SecretWeb.roll(3, Tuning.STANDARD);
        Board b = new Board();
        Evidence e = clue(w, 0);
        Board.Pin a = b.pin(e, null, "a", 0.1f, 0.1f);
        assertNotNull(a);
        assertNull(b.pin(e.secondhand(), null, "b", 0.4f, 0.4f), "the same card twice");
        assertTrue(b.unpin(a.id, 0));
        assertNotNull(b.pin(e, null, "a", 0.2f, 0.2f), "pinned again from someone's Casebook");
        assertTrue(b.drawer.isEmpty(), "its drawer copy came out");
        Board.Pin again = b.find(b.pins.get(0).id);
        assertTrue(b.unpin(again.id, 0));
        b.pins.add(new Board.Pin(99, e, "", "x", 0.5f, 0.5f));   // pinned again some other way
        assertTrue(b.restore(0), "restoring a card that's up again just empties the slot");
        assertEquals(1, b.pins.size());
        assertTrue(b.drawer.isEmpty());
        assertTrue(b.unpin(99, 0));
        assertNotNull(b.take(0));
        assertTrue(b.drawer.isEmpty());
        assertNull(b.take(0));
        // Boards saved with doubles keep each card once.
        b.pins.add(new Board.Pin(1, e, "", "x", 0.1f, 0.1f));
        b.pins.add(new Board.Pin(2, e, "", "x", 0.2f, 0.2f));
        b.drawer.add(new Board.Drawn(new Board.Pin(3, e, "", "x", 0f, 0f), 0));
        b.threads.add(new int[] {1, 2});
        assertTrue(b.tidy());
        assertEquals(1, b.pins.size());
        assertTrue(b.drawer.isEmpty());
        assertTrue(b.threads.isEmpty());
    }

    /** Jams 2026-11-03: a sheet stuffed with guesses never inks, so sweeping the script cyclically finds nothing. */
    @Test
    void aSweptSheetNeverInks() {
        SecretWeb w = SecretWeb.roll(5, Tuning.STANDARD);
        Board b = new Board();
        int n = Word.values().length;
        for (int shift = 0; shift < n; shift++)
            for (int g = 0; g < b.guess.length; g++) assertEquals(0, b.guess(g, (g + shift) % n, w.script), "shift " + shift);
        for (boolean ink : b.inked) assertFalse(ink);
        // Rubbed back to a few, the right ones ink.
        java.util.Arrays.fill(b.guess, -1);
        int[] right = new int[3];
        for (int i = 0; i < 3; i++) right[i] = i;
        b.guess(right[0], w.script.word(right[0]).ordinal(), w.script);
        b.guess(right[1], w.script.word(right[1]).ordinal(), w.script);
        int wrongWord = (w.script.word(10).ordinal() + 1) % n, wrongWord2 = (w.script.word(11).ordinal() + 1) % n;
        b.guess(10, wrongWord, w.script);
        b.guess(11, wrongWord2, w.script);
        assertEquals(3, b.guess(right[2], w.script.word(right[2]).ordinal(), w.script), "three right, two wrong: inks");
    }
}
