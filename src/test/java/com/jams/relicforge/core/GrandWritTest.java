package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.GrandWrits;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritExample;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.Writs;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Grand writs (design automation/inscriptions/writs-design.md section 7): folios, countersigns, bonds, lost words. */
class GrandWritTest {
    private static final long SEED = 12345L;

    @Test
    void everyGrandWorkHasItsWordsAndCountersign() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = WritTest.shipped();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            WritBook.Grand g = book.grand(k);
            assertNotNull(g, k.id);
            assertTrue(GrandWrits.count(k, book) >= 2, k.id);
            List<String> all = new ArrayList<>(g.crown());
            g.folios().forEach(all::addAll);
            for (String w : all) {
                RuneDef r = runes.get(w);
                assertNotNull(r, k.id + " word " + w);
                assertNull(ModuleKind.byId(r.type()), k.id + " word " + w + " is a module's rune");
            }
            // A relic core reads its countersign off the relic; every other core has one in data.
            boolean relic = com.jams.relicforge.core.rune.works.GrandRules.coreRarity(k) >= 0;
            assertEquals(relic, g.countersign() == null, k.id);
            if (!relic) for (String w : g.countersign()) assertNotNull(book.shape(w, runes), k.id + " countersign " + w);
        }
    }

    @Test
    void lostWordsComeFromTheSeedAndNeverTheMatterMark() throws Exception {
        WritBook book = WritTest.shipped();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            List<GrandWrits.Lost> lost = GrandWrits.lost(k, SEED, book);
            assertEquals(GrandWrits.lostCount(k), lost.size(), k.id);
            assertEquals(lost, GrandWrits.lost(k, SEED, book), "the same world loses the same words");
            Set<String> at = new HashSet<>();
            for (GrandWrits.Lost l : lost) {
                assertFalse(l.writ() == 0 && l.chamber() == 0, k.id);
                assertTrue(at.add(l.writ() + ":" + l.chamber()), k.id);
                assertEquals(l.word(), GrandWrits.words(k, l.writ(), 2, lost, book).get(l.chamber()));
            }
        }
        assertNotEquals(GrandWrits.lost(ModuleKind.REACTOR, 1, book), GrandWrits.lost(ModuleKind.REACTOR, 2, book));
    }

    @Test
    void countersignReadsTheRelic() throws Exception {
        WritBook book = WritTest.shipped();
        assertEquals(List.of(book.mark("element", "fire"), book.mark("rank", "fabled"), "wounded"),
                GrandWrits.countersign("fire", "FABLED", "last_breath", book));
        assertEquals("casting", GrandWrits.whenOf(""));
        assertEquals(GrandWrits.whenOf("some_new_trigger"), GrandWrits.whenOf("some_new_trigger"));
    }

    @Test
    void everyFolioOfEveryGrandWorkReadsWhole() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = WritTest.shipped();
        Set<WritLattice.Spot> wall = WritTest.square(3);
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            List<GrandWrits.Lost> lost = GrandWrits.lost(k, SEED, book);
            List<String> cs = GrandWrits.countersign(k, book);
            if (cs == null) cs = GrandWrits.countersign("fire", "MYTHIC", "", book);
            for (int w = 0; w < GrandWrits.count(k, book); w++) {
                for (boolean eye : w == 0 ? new boolean[] {false} : new boolean[] {false, true}) {
                    Writs.Spec spec = GrandWrits.spec(k, w, 2, eye, cs, lost, book, runes);
                    List<Stroke> cut = WritExample.of(spec, book, runes, 4);
                    Writs.Reading r = Writs.read(cut, wall, spec, book, runes);
                    assertTrue(r.whole(), k.id + " writ " + w + (eye ? " eye" : "") + ": " + r);
                    assertEquals(0, r.blots(), k.id + " writ " + w);
                    if (w > 0) {
                        // Without its bond (or with the bond stopping short of the edge) a folio isn't whole.
                        List<Stroke> unbound = new ArrayList<>(cut.subList(0, cut.size() - 1));
                        assertFalse(Writs.read(unbound, wall, spec, book, runes).whole(), k.id + " unbound " + w);
                        unbound.add(WritExample.spoke(0, 9, 11));
                        assertFalse(Writs.read(unbound, wall, spec, book, runes).whole(), k.id + " short bond " + w);
                    }
                }
            }
        }
    }

    @Test
    void theWrongCountersignOrALostWordFromTheGuideCracks() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = WritTest.shipped();
        Set<WritLattice.Spot> wall = WritTest.square(3);
        ModuleKind k = ModuleKind.CHOIR;
        List<String> mine = GrandWrits.countersign("fire", "FABLED", "", book);
        List<String> theirs = GrandWrits.countersign("ice", "FABLED", "", book);
        List<GrandWrits.Lost> lost = GrandWrits.lost(k, SEED, book);
        Writs.Spec spec = GrandWrits.spec(k, 0, 2, false, mine, lost, book, runes);
        List<Stroke> copied = WritExample.of(GrandWrits.spec(k, 0, 2, false, theirs, lost, book, runes), book, runes, 4);
        Writs.Reading r = Writs.read(copied, wall, spec, book, runes);
        assertFalse(r.whole());
        boolean cracked = false;
        for (byte m : r.marks()) cracked |= m == Writs.CRACKED;
        assertTrue(cracked, "another relic's element bead cracks");

        // The guide's words (the data's, nothing lost) leave the lost chambers cracked.
        GrandWrits.Lost l = lost.get(0);
        Writs.Spec world = GrandWrits.spec(k, l.writ(), 2, false, mine, lost, book, runes);
        List<Stroke> guide = WritExample.of(GrandWrits.spec(k, l.writ(), 2, false, mine, List.of(), book, runes), book, runes, 4);
        Writs.Reading g = Writs.read(guide, wall, world, book, runes);
        assertFalse(g.whole());
        assertEquals(Writs.CRACKED, g.marks()[g.chamber(l.chamber())]);
    }

    @Test
    void aGutteringWordIsJudgedAtOnceNotPencilled() throws Exception {
        var panel = com.jams.relicforge.core.rune.works.WritPanel.class;
        var s = new com.jams.relicforge.core.rune.works.WritPanel.State("minecraft:stone", WritTest.square(3), List.of(), new byte[0], false, false,
                true, 0, List.of(WritExample.hexagon(3)), true);
        java.util.Map<String, String> view = new java.util.HashMap<>();
        String line = WritExample.hexagon(3).encode();
        var action = new com.jams.relicforge.core.ui.panel.PanelAction(com.jams.relicforge.core.rune.works.WritPanel.PAGE,
                com.jams.relicforge.core.rune.works.WritPanel.WRIT, line);
        // Anyone at the folio may retrace, awl or not, theirs or not: the page lets them draw.
        var page = com.jams.relicforge.core.rune.works.WritPanel.page(s, view);
        assertNull(action.check(new com.jams.relicforge.core.ui.panel.Panel("x", com.jams.relicforge.core.ui.panel.Txt.lit("x"), 0, List.of(page))));
        var c = com.jams.relicforge.core.rune.works.WritPanel.apply(s, action, view);
        assertEquals(com.jams.relicforge.core.rune.works.WritPanel.RETRACE, c.what());
        assertEquals(line, c.value());
        assertTrue(com.jams.relicforge.core.rune.works.WritPanel.draft(view).isEmpty());
        assertNotNull(panel);
    }
}
