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

    /** A wall {@code wide} blocks across and {@code tall} high, the anchor in its middle. */
    static Set<WritLattice.Spot> wall(int wide, int tall) {
        Set<WritLattice.Spot> out = new java.util.LinkedHashSet<>();
        for (int a = -wide / 2; a <= wide / 2; a++) for (int b = -tall / 2; b <= tall / 2; b++) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    @Test
    void everyFolioOfEveryGrandWorkReadsWhole() throws Exception {
        RuneBook runes = RuneTest.shipped();
        WritBook book = WritTest.shipped();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            List<GrandWrits.Lost> lost = GrandWrits.lost(k, SEED, book);
            List<String> cs = GrandWrits.countersign(k, book);
            if (cs == null) cs = GrandWrits.countersign("fire", "MYTHIC", "", book);
            for (int w = 0; w < GrandWrits.count(k, book); w++) {
                for (boolean narrow : new boolean[] {false, true}) {
                    // A crown takes a 7-wide wall (5 narrow), a folio a 5-wide one (3 narrow: a thin frame's).
                    Set<WritLattice.Spot> wall = w == 0 ? (narrow ? wall(5, 9) : wall(7, 7)) : (narrow ? wall(3, 9) : wall(5, 7));
                    for (boolean eye : w == 0 ? new boolean[] {false} : new boolean[] {false, true}) {
                        String at = k.id + " writ " + w + (eye ? " eye" : "") + (narrow ? " narrow" : "");
                        Writs.Spec spec = GrandWrits.spec(k, w, 2, eye, narrow, cs, lost, book, runes);
                        List<Stroke> cut = WritExample.on(spec, book, runes, wall);
                        Writs.Reading r = Writs.read(cut, wall, spec, book, runes);
                        assertTrue(r.whole(), at + ": " + r);
                        assertEquals(0, r.blots(), at);
                        assertEquals(1, r.bondEnds().size(), at);
                        // Without its bond (or with the bond stopping short of the edge) a writ isn't whole.
                        List<Stroke> unbound = new ArrayList<>(cut.subList(0, cut.size() - 1));
                        assertFalse(Writs.read(unbound, wall, spec, book, runes).whole(), at + " unbound");
                        // (On a narrow wall a bond's last dots can all sit by the edge; on a broad one only its last.)
                        Stroke bond = cut.get(cut.size() - 1);
                        unbound.add(new Stroke(bond.points().subList(0, bond.points().size() - 1)));
                        if (!narrow) assertFalse(Writs.read(unbound, wall, spec, book, runes).whole(), at + " short bond");
                    }
                }
            }
        }
    }

    @Test
    void bondsMeetAcrossEdgesAndBindFoliosToTheCrown() {
        // Three writs: the crown's bond end meets folio 1's (a block edge between them), folio 2's meets nobody's.
        List<List<double[]>> ends = List.of(
                List.of(new double[] {0, 0, 0}),
                List.of(new double[] {0.3, 0.2, 0}, new double[] {5, 0, 0}),
                List.of(new double[] {9, 9, 9}));
        assertEquals(List.of(0, 1), GrandWrits.bound(ends));
        // Folio 2 meets folio 1's far bond (one block across a frame's thin side): bound through it.
        List<List<double[]>> chain = List.of(ends.get(0), ends.get(1), List.of(new double[] {5, 1, 0}));
        assertEquals(List.of(0, 1, 2), GrandWrits.bound(chain));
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
        List<Stroke> copied = WritExample.on(GrandWrits.spec(k, 0, 2, false, theirs, lost, book, runes), book, runes, wall);
        Writs.Reading r = Writs.read(copied, wall, spec, book, runes);
        assertFalse(r.whole());
        boolean cracked = false;
        for (byte m : r.marks()) cracked |= m == Writs.CRACKED;
        assertTrue(cracked, "another relic's element bead cracks");

        // The guide's words (the data's, nothing lost) leave the lost chambers cracked.
        GrandWrits.Lost l = lost.get(0);
        Writs.Spec world = GrandWrits.spec(k, l.writ(), 2, false, mine, lost, book, runes);
        List<Stroke> guide = WritExample.on(GrandWrits.spec(k, l.writ(), 2, false, mine, List.of(), book, runes), book, runes, wall);
        Writs.Reading g = Writs.read(guide, wall, world, book, runes);
        assertFalse(g.whole());
        assertEquals(Writs.CRACKED, g.marks()[g.chamber(l.chamber())]);
    }

    @Test
    void aGutteringWordIsJudgedAtOnceNotPencilled() throws Exception {
        var panel = com.jams.relicforge.core.rune.works.WritPanel.class;
        // "mine" is the carver's side (WorksAllies): the carver, their Crew, their team.
        var s = new com.jams.relicforge.core.rune.works.WritPanel.State("minecraft:stone", WritTest.square(3), List.of(), new byte[0], false, true,
                true, 0, List.of(WritExample.hexagon(3)), true);
        java.util.Map<String, String> view = new java.util.HashMap<>();
        String line = WritExample.hexagon(3).encode();
        var action = new com.jams.relicforge.core.ui.panel.PanelAction(com.jams.relicforge.core.rune.works.WritPanel.PAGE,
                com.jams.relicforge.core.rune.works.WritPanel.WRIT, line);
        // The carver's side at the folio may retrace, awl or not: the page lets them draw.
        var page = com.jams.relicforge.core.rune.works.WritPanel.page(s, view);
        assertNull(action.check(new com.jams.relicforge.core.ui.panel.Panel("x", com.jams.relicforge.core.ui.panel.Txt.lit("x"), 0, List.of(page))));
        var c = com.jams.relicforge.core.rune.works.WritPanel.apply(s, action, view);
        assertEquals(com.jams.relicforge.core.rune.works.WritPanel.RETRACE, c.what());
        assertEquals(line, c.value());
        assertTrue(com.jams.relicforge.core.rune.works.WritPanel.draft(view).isEmpty());
        assertNotNull(panel);
    }

    @Test
    void aStrangerAtTheFolioCannotRetrace() {
        // Audit P2: a passer-by can't spoil someone's rite by drawing a wrong word.
        var s = new com.jams.relicforge.core.rune.works.WritPanel.State("minecraft:stone", WritTest.square(3), List.of(), new byte[0], true, false,
                true, 0, List.of(WritExample.hexagon(3)), true);
        java.util.Map<String, String> view = new java.util.HashMap<>();
        var action = new com.jams.relicforge.core.ui.panel.PanelAction(com.jams.relicforge.core.rune.works.WritPanel.PAGE,
                com.jams.relicforge.core.rune.works.WritPanel.WRIT, WritExample.hexagon(3).encode());
        var page = com.jams.relicforge.core.rune.works.WritPanel.page(s, view);
        assertNotNull(action.check(new com.jams.relicforge.core.ui.panel.Panel("x", com.jams.relicforge.core.ui.panel.Txt.lit("x"), 0, List.of(page))));
        var c = com.jams.relicforge.core.rune.works.WritPanel.apply(s, action, view);
        assertTrue(c == null || !com.jams.relicforge.core.rune.works.WritPanel.RETRACE.equals(c.what()));
    }
}
