package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.SlateLayout;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.TrapBlueprint;
import com.jams.relicforge.core.rune.TrapData;
import com.jams.relicforge.core.rune.TrapPlanner;
import com.jams.relicforge.core.rune.TrapSite;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Wild rune traps (rf148): the shipped blueprints and sites, planning, and laying runes out on a slate. */
class RuneTrapTest {
    private static final Path DATA = Path.of("src/main/resources/data/relicforge/relicforge");
    /** A relic that can carry anything a trap asks of one: a bolt with a projectile. */
    private static final Focus BOLT = new Focus(Set.of("relic", "bolt", "projectile", "element:fire"), 20);
    private static final Focus ERUPTION = new Focus(Set.of("relic", "ground_eruption", "element:earth"), 15);

    static TrapData.Result shipped() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        for (String folder : List.of("rune_trap", "rune_trap_site")) {
            try (var list = Files.list(DATA.resolve(folder))) {
                for (Path f : list.sorted().toList()) {
                    files.add(new PoolLoader.RawFile("relicforge", folder + "/" + f.getFileName(), Files.readString(f)));
                }
            }
        }
        return TrapData.load(files);
    }

    @Test
    void shippedTrapsAndSitesLoad() throws Exception {
        TrapData.Result r = shipped();
        assertEquals(List.of(), r.errors());
        assertTrue(r.data().traps().size() >= 6);
        assertTrue(r.data().sites().stream().anyMatch(TrapSite::backrooms));
        assertTrue(r.data().sites().stream().anyMatch(TrapSite::spawners));
        RuneBook book = RuneTest.shipped();
        for (TrapBlueprint b : r.data().traps()) {
            List<TrapBlueprint.Part> parts = new ArrayList<>(List.of(b.main()));
            b.links().forEach(l -> parts.add(l.part()));
            for (TrapBlueprint.Part p : parts) {
                for (String slot : p.runes()) {
                    for (String id : TrapBlueprint.Slot.parse(slot).options()) assertNotNull(book.get(id), b.id() + " names " + id);
                }
            }
        }
        // Every site can carve something at its danger.
        for (TrapSite s : r.data().sites()) assertNotNull(s.pick(r.data().traps(), new SeededRandom(1)), s.id());
    }

    @Test
    void everyTrapPlansAtEveryDangerItTurnsUpAt() throws Exception {
        TrapData data = shipped().data();
        RuneBook book = RuneTest.shipped();
        for (TrapBlueprint b : data.traps()) {
            List<TrapBlueprint.Part> parts = new ArrayList<>(List.of(b.main()));
            b.links().forEach(l -> parts.add(l.part()));
            for (int danger = b.minDanger(); danger <= b.maxDanger(); danger++) {
                for (TrapBlueprint.Part part : parts) {
                    Focus focus = TrapPlanner.wantsFocus(part, book) ? BOLT : null;
                    for (long seed = 0; seed < 40; seed++) {
                        TrapPlanner.Carving c = TrapPlanner.plan(part, book, danger, focus, new SeededRandom(seed * 31 + danger));
                        assertNotNull(c, b.id() + " at danger " + danger + " seed " + seed);
                        assertTrue(c.awl().rank() >= danger);
                        assertTrue(c.charge() > 0 && c.charge() >= c.program().cost(), b.id());
                        // It reads back exactly as a player's carving would.
                        assertTrue(ArrayCompiler.compile(c.strokes(), book, c.awl(), focus).ok());
                        assertEquals(c.runes().size(), c.strokes().size());
                        assertGroovesApart(c.strokes());
                    }
                }
            }
        }
    }

    @Test
    void aFocusThatCantShootGetsNoBoltTrap() throws Exception {
        TrapData data = shipped().data();
        RuneBook book = RuneTest.shipped();
        TrapBlueprint tripwire = data.trap("tripwire_bolt");
        assertNull(TrapPlanner.plan(tripwire.main(), book, 1, ERUPTION, new SeededRandom(3)));
        assertNull(TrapPlanner.plan(tripwire.main(), book, 1, null, new SeededRandom(3)));
        // The plate takes whichever of spike or emit it can: an eruption serves both.
        TrapPlanner.Carving c = TrapPlanner.plan(data.trap("plate_burst").main(), book, 0, ERUPTION, new SeededRandom(3));
        assertNotNull(c);
        assertTrue(c.runes().contains("spike") || c.runes().contains("emit"));
        // A plate that only signals needs no relic set in it.
        assertFalse(TrapPlanner.wantsFocus(data.trap("alarm_plate").main(), book));
        assertTrue(TrapPlanner.wantsFocus(data.trap("alarm_plate").links().get(0).part(), book));
    }

    @Test
    void slotsParseAlternativesAndChances() {
        TrapBlueprint.Slot s = TrapBlueprint.Slot.parse("emit|spike?0.3");
        assertEquals(List.of("emit", "spike"), s.options());
        assertEquals(0.3, s.chance(), 1e-9);
        assertEquals(0.5, TrapBlueprint.Slot.parse("hidden?").chance(), 1e-9);
        assertEquals(1, TrapBlueprint.Slot.parse("ward").chance(), 1e-9);
        assertThrows(IllegalArgumentException.class, () -> TrapBlueprint.read("x", java.util.Map.of("spot", "roof", "runes", List.of("ward"))));
    }

    @Test
    void aFullSlateStillLaysOut() throws Exception {
        RuneBook book = RuneTest.shipped();
        List<String> shapes = new ArrayList<>();
        for (String id : List.of("ward", "pressure", "enemies", "all", "emit", "spike", "snare", "slow", "repeat", "amplify", "hidden", "lead")) {
            shapes.add(book.get(id).shape());
        }
        for (long seed = 0; seed < 20; seed++) {
            List<Stroke> laid = SlateLayout.lay(shapes, new SeededRandom(seed));
            assertNotNull(laid);
            assertGroovesApart(laid);
            for (int i = 0; i < shapes.size(); i++) assertEquals(Stroke.canonical(shapes.get(i)), laid.get(i).canonical());
        }
    }

    @Test
    void sitesCountTheirTraps() {
        TrapSite s = new TrapSite("t", List.of("minecraft:stronghold"), false, false, 1.5, 2, 2, List.of());
        int total = 0;
        SeededRandom rng = new SeededRandom(9);
        for (int i = 0; i < 1000; i++) {
            int n = s.count(rng);
            assertTrue(n == 1 || n == 2);
            total += n;
        }
        assertEquals(1500, total, 80);
        assertEquals(0, new TrapSite("t", List.of("a"), false, false, 3, 0, 0, List.of()).count(rng));
    }

    /** Every stroke on the slate, none sharing a groove with another. */
    private static void assertGroovesApart(List<Stroke> strokes) {
        Set<String> edges = new HashSet<>();
        for (Stroke s : strokes) {
            assertTrue(Slate.fits(s));
            assertNull(s.problem());
            for (int i = 1; i < s.points().size(); i++) {
                var a = s.points().get(i - 1);
                var b = s.points().get(i);
                String e = a.q() < b.q() || (a.q() == b.q() && a.r() < b.r()) ? a + ">" + b : b + ">" + a;
                assertTrue(edges.add(e), "shared groove " + e);
            }
        }
    }
}
