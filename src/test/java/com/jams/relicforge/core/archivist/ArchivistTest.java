package com.jams.relicforge.core.archivist;

import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf418: the finale's gate, the journal's clock and look, and reading it on the Ledger board. */
class ArchivistTest {
    private static final String OW = "minecraft:overworld";

    @Test
    void theGateWantsEveryHeadTheDragonAndAnAnnexHegemon() {
        Set<String> heads = new HashSet<>(Gate.HEADS);
        assertTrue(new Gate(heads, true, true).met());
        assertFalse(new Gate(heads, false, true).met());
        assertFalse(new Gate(heads, true, false).met());
        heads.remove("library");
        Gate g = new Gate(heads, true, true);
        assertFalse(g.met());
        assertEquals(List.of("library"), g.headsLeft());
        assertEquals(8, Gate.HEADS.size());
    }

    @Test
    void entriesSurfaceOneADayAndAHalfFromTheFirstAtOnce() {
        assertEquals(0, Journal.surfaced(-1));
        assertEquals(1, Journal.surfaced(0));
        assertEquals(1, Journal.surfaced(Journal.EVERY - 1));
        assertEquals(2, Journal.surfaced(Journal.EVERY));
        assertEquals(Journal.ENTRIES, Journal.surfaced(Journal.surfacesAt(Journal.ENTRIES)));
        assertEquals(Journal.ENTRIES, Journal.surfaced(Long.MAX_VALUE / 2));
        assertEquals(Journal.ENTRIES, Journal.LINES.length);
    }

    @Test
    void laterEntriesAreEatenTheSameWayEveryTimeAndTheOtherHandShouts() {
        String raw = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen";
        assertEquals(raw, JournalText.line(raw, 3, 1), "nothing eaten early on");
        String late = JournalText.line(raw, 12, 2);
        assertEquals(late, JournalText.line(raw, 12, 2), "deterministic");
        assertTrue(late.contains(JournalText.GLYPHS), "something eaten late on");
        assertEquals(JournalText.OTHER_HAND + "THE DISH IS RIPE" + JournalText.RESET, JournalText.line("|the dish is ripe", 10, 2));
        assertFalse(JournalText.misprint(1, 0, 10, 0, 1), "no glitches before the prelude");
    }

    private static final class Blank implements Canvas {
        public void fill(int x0, int y0, int x1, int y1, int argb) {}
        public int text(String key, int x, int y, int argb, Object... args) { return width(key, args); }
        public int width(String key, Object... args) { return key.length() * 6; }
        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {}
        public int paragraph(String key, int x, int y, int w, int argb) { return 30; }
        public void icon(Icon icon, int x, int y, float scale) {}
        public void tip(int x, int y, int w, int h, String key, Object... args) {}
    }

    private static LedgerView.Data book(JournalPage j) {
        Board.HoldFact h = new Board.HoldFact(1, OW, 0, 60, 0, 30, 3, 0, 7, false, false, false, -1);
        List<Board.Offer> os = Board.offers(new Board.Facts(List.of(), List.of(h), List.of(), List.of()));
        return new LedgerView.Data(0, os, List.of(), null, Map.of(), List.of(), OW, 0, 0, "").withJournal(j);
    }

    /** The y of board row {@code i} (rows start under the filter plates). */
    private static int row(int i) {
        return 56 + i * 18 + 5;
    }

    @Test
    void anEntryOnTheBoardIsReadOnlyOnceItHasBeenOnShowAWhile() {
        LedgerView v = new LedgerView(book(new JournalPage(2, List.of(1, 2), 0, false, false)));
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        assertTrue(v.tabs().contains(LedgerView.Tab.JOURNAL), "entries waiting: the journal tab shows");
        v.click(20, row(0)); // entry 1 on show
        v.tick();
        // Put down at once: not read.
        assertNull(v.click(20, row(1)));
        for (int i = 0; i < 45; i++) v.tick();
        // Entry 2 has been on show long enough: choosing the offer puts it down, read.
        LedgerView.Action a = v.click(20, row(2));
        assertNotNull(a);
        assertEquals(LedgerView.Action.Kind.READ, a.kind());
        assertEquals("2", a.key());
        v.draw(new Blank(), 0, 0, -1, -1, 0); // the page burning away draws
        // The server's answer: entry 2 off the board, into the scraps; the offer stays chosen.
        v.update(book(new JournalPage(2, List.of(1), 0b10, false, false)));
        assertTrue(v.tabs().contains(LedgerView.Tab.JOURNAL));
        // Entry 1 again, then the book shuts.
        v.click(20, row(0));
        for (int i = 0; i < 45; i++) v.tick();
        LedgerView.Action c = v.close();
        assertNotNull(c);
        assertEquals("1", c.key());
    }

    @Test
    void theKernelIsSentFromItsRowOnlyWhenCarried() {
        LedgerView v = new LedgerView(book(new JournalPage(0, List.of(), 0, true, false)));
        v.click(20, row(0));
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        assertNull(v.click(200, LedgerView.H - 20));
        v.update(book(new JournalPage(0, List.of(), 0, true, true)));
        LedgerView.Action a = v.click(200, LedgerView.H - 20);
        assertNotNull(a);
        assertEquals(LedgerView.Action.Kind.SEND, a.kind());
        assertFalse(v.tabs().contains(LedgerView.Tab.JOURNAL), "no journal tab before an entry");
    }

    @Test
    void theCracksGoOnTheBoardAsOneRowAboveTheEntries() {
        List<JournalPage.Crack> cracks = List.of(new JournalPage.Crack(14990, 0), new JournalPage.Crack(-300, 14990));
        JournalPage j = new JournalPage(12, List.of(12), 0, false, false, cracks);
        assertEquals(2, j.rows(), "outside. plus the last entry");
        assertEquals(new JournalPage.Crack(-300, 14990), j.nearest(0, 14000));
        LedgerView v = new LedgerView(book(j));
        v.click(20, row(0)); // outside. on show
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        for (int i = 0; i < 45; i++) v.tick();
        // It isn't an entry: putting it down reads nothing, and its panel has nothing to press.
        assertNull(v.click(20, row(1)));
        assertNull(v.click(200, LedgerView.H - 20));
        // Entry 12 is the next row down, read as ever.
        for (int i = 0; i < 45; i++) v.tick();
        LedgerView.Action a = v.click(20, row(0));
        assertNotNull(a);
        assertEquals("12", a.key());
    }

    @Test
    void aCuredWorldTagsDeedsForTheArchivistsOwnResearch() {
        assertTrue(PostDoc.extra(false, true, false, Set.of("blight", PostDoc.HEAD)).isEmpty(), "nothing before the cure");
        assertEquals(Set.of(PostDoc.TAG), PostDoc.extra(true, false, false, Set.of("undead")));
        assertEquals(Set.of(PostDoc.TAG, PostDoc.DORMANT), PostDoc.extra(true, true, false, Set.of("blight")));
        assertEquals(Set.of(PostDoc.TAG, PostDoc.FINISHED_DISH), PostDoc.extra(true, false, true, Set.of("blight")));
        assertTrue(PostDoc.extra(true, false, false, Set.of(PostDoc.HEAD)).contains(PostDoc.MARKED));
    }

    @Test
    void postDoctoralLinesOnlyOpenOnceCured() {
        Set<String> held = new HashSet<>();
        for (com.jams.relicforge.core.research.Inquiry i : com.jams.relicforge.core.research.Inquiry.ALL) held.add(i.id());
        // Every ordinary line held: before the cure nothing is left; after, only its own.
        var r = new com.jams.relicforge.core.random.SeededRandom(7);
        assertNull(com.jams.relicforge.core.research.Inquiry.roll(r, held, Map.of(), false));
        var next = com.jams.relicforge.core.research.Inquiry.roll(r, held, Map.of(), true);
        assertNotNull(next);
        assertTrue(com.jams.relicforge.core.research.Inquiry.postdoc(next.id()));
        assertNotNull(com.jams.relicforge.core.research.Inquiry.byId("marked"));
    }

    @Test
    void theCuredLedgerDrawsInItsNewVoice() {
        JournalPage j = new JournalPage(0, List.of(), 0b1, false, false, List.of(), true);
        LedgerView.Data d = new LedgerView.Data(0, List.of(), List.of(), null, Map.of(), List.of(), OW, 0, 0, "").withJournal(j);
        LedgerView v = new LedgerView(d);
        v.draw(new Blank(), 0, 0, -1, -1, 0); // the empty board, in the margins
        v.tab(LedgerView.Tab.RESEARCH);
        v.draw(new Blank(), 0, 0, -1, -1, 0);
        v.tab(LedgerView.Tab.JOURNAL);
        v.draw(new Blank(), 0, 0, -1, -1, 0);
    }
}
