package com.jams.relicforge.core;

import com.jams.relicforge.core.alchemy.SealGame;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.core.workshop.ResonanceGame;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StageReport;
import com.jams.relicforge.core.workshop.Weave;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.core.axis.SynergyTable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The crafting minigame polish (rf191): the Inscription Table's rune script and its marks, the weave, the stakes,
 * the furnace's flare tells and white heat, the anvil's hammers, the altar's coupled rings, the seal's set, and the
 * results cards.
 */
class MinigamePolishTest {
    private static final ArtifactPool ARTIFACTS = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(ARTIFACTS);

    private static RuneBook book() throws Exception {
        return RuneTest.shipped();
    }

    @Test
    void scriptsGrowWithTheWork() throws Exception {
        RuneBook book = book();
        List<RuneScript.Glyph> common = RuneScript.plan(5, Rarity.COMMON, 1, false, 3, book.all(), Set.of());
        assertEquals(3, common.size(), "one rune a slot for Common work");
        assertTrue(common.stream().allMatch(g -> g.mode() == RuneScript.Mode.GUIDED), "Common work is all guided");
        assertTrue(common.stream().allMatch(g -> g.shape().length() <= 3));

        List<RuneScript.Glyph> mythic = RuneScript.plan(5, Rarity.MYTHIC, 3, true, 3, book.all(), Set.of());
        assertEquals(9, mythic.size(), "three runes a slot for Mythic work");
        long memory = mythic.stream().filter(g -> g.mode() == RuneScript.Mode.MEMORY).count();
        assertEquals(RuneScript.complexity(Rarity.MYTHIC, 3, true), memory, "rank, extra elements and fusion each add a rune from memory");
        Set<String> ids = new HashSet<>();
        for (RuneScript.Glyph g : mythic) assertTrue(ids.add(g.id()), "no rune twice");
        for (int i = 0; i < mythic.size(); i++) assertEquals(i / 3, mythic.get(i).slot());

        List<RuneScript.Glyph> rare = RuneScript.plan(5, Rarity.RARE, 2, false, 2, book.all(), Set.of());
        assertEquals(2 + 1, rare.stream().filter(g -> g.mode() == RuneScript.Mode.MEMORY).count());
        assertEquals(rare, RuneScript.plan(5, Rarity.RARE, 2, false, 2, book.all(), Set.of()), "the same script every time");
        assertTrue(RuneScript.plan(5, Rarity.RARE, 2, false, 2, book.all(), Set.of(rare.get(0).id())).get(0).known());

        // Every rune any script can ask for fits the lattice, and round-trips through the packet.
        for (Rarity r : Rarity.values()) {
            for (RuneScript.Glyph g : RuneScript.plan(r.ordinal() * 31L, r, 3, true, 3, book.all(), Set.of())) {
                Stroke s = RuneScript.place(g.shape());
                assertNotNull(s, g.id());
                assertTrue(Slate.fits(s));
                assertEquals(g, RuneScript.Glyph.decode(g.encode()));
            }
        }
    }

    /** {@code s} turned a sixth and drawn from its other end, somewhere else on the lattice. */
    private static Stroke turnedAndReversed(Stroke s) {
        List<Hex> pts = new ArrayList<>();
        for (Hex h : s.points()) {
            // Axial rotation by 60 degrees: (q, r) -> (-r, q + r).
            pts.add(new Hex(-h.r(), h.q() + h.r()));
        }
        java.util.Collections.reverse(pts);
        return new Stroke(pts);
    }

    @Test
    void runesAreMarkedByShapeAndSpeed() {
        RuneScript.Glyph ward = new RuneScript.Glyph(0, "ward", "when", "qaq", RuneScript.Mode.GUIDED, false);
        Stroke right = RuneScript.place("qaq");
        RuneScript.Mark quick = RuneScript.mark(ward, new RuneScript.Drawn(right, 10, false));
        assertFalse(quick.broken());
        assertEquals(1, quick.strength(), 1e-9);
        assertFalse(quick.over(), "drawn over its guide: no over-inscription");
        assertFalse(RuneScript.mark(ward, new RuneScript.Drawn(turnedAndReversed(right), 10, false)).broken(),
                "a rune reads the same turned and drawn from its other end");
        RuneScript.Mark blind = RuneScript.mark(ward, new RuneScript.Drawn(right, 10, true));
        assertTrue(blind.over(), "drawn blind and quick, it over-inscribes");
        RuneScript.Mark slow = RuneScript.mark(ward, new RuneScript.Drawn(right, RuneScript.par(ward) * 5 / 2, true));
        assertTrue(slow.strength() < 0.9 && slow.strength() > RuneScript.SLOWEST);
        assertFalse(slow.over(), "too slow to over-inscribe");
        assertEquals(RuneScript.SLOWEST, RuneScript.mark(ward, new RuneScript.Drawn(right, 10000, false)).strength(), 1e-9);
        RuneScript.Mark wrong = RuneScript.mark(ward, new RuneScript.Drawn(RuneScript.place("dad"), 10, false));
        assertTrue(wrong.broken());
        assertEquals(RuneScript.BROKEN, wrong.strength(), 1e-9);
        assertTrue(RuneScript.mark(ward, null).broken(), "a rune never drawn is broken");

        RuneScript.Glyph memory = new RuneScript.Glyph(0, "ward", "when", "qaq", RuneScript.Mode.MEMORY, false);
        assertTrue(RuneScript.mark(memory, new RuneScript.Drawn(right, 10, false)).over(), "a memory rune is always drawn blind");

        RuneScript.Drawn d = new RuneScript.Drawn(right, 17, true);
        RuneScript.Drawn back = RuneScript.Drawn.decode(d.encode());
        assertEquals(d.ticks(), back.ticks());
        assertEquals(d.hidden(), back.hidden());
        assertEquals(d.stroke().points(), back.stroke().points());
        assertNull(RuneScript.Drawn.decode("garbage"));

        // A slot's strength is the mean of its runes; it decides the choices.
        List<RuneScript.Glyph> script = List.of(ward, memory, new RuneScript.Glyph(1, "enemies", "who", "dad", RuneScript.Mode.GUIDED, false));
        List<RuneScript.Mark> marks = List.of(quick, wrong, quick);
        List<Double> s = RuneScript.strengths(script, marks, 2);
        assertEquals((1 + RuneScript.BROKEN) / 2, s.get(0), 1e-9);
        assertEquals(1, s.get(1), 1e-9);
        assertEquals(2, RuneScript.choices(s.get(0)), "one clean, one broken: just two");
        assertEquals(3, RuneScript.choices(s.get(1)));
        assertTrue(RuneScript.glimpse(Rarity.MYTHIC, false) < RuneScript.glimpse(Rarity.COMMON, false));
        assertEquals(RuneScript.glimpse(Rarity.RARE, false) / 2, RuneScript.glimpse(Rarity.RARE, true));
        assertEquals(1, RuneScript.guide(Rarity.MYTHIC, -1), 1e-9);
        assertTrue(RuneScript.guide(Rarity.MYTHIC, 10) < RuneScript.guide(Rarity.COMMON, 10), "rarer work fades its guide faster");
    }

    private static ArtifactAffix affix(String id) {
        return ARTIFACTS.affixes().stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void theWeaveLinksNeighbours() {
        assertEquals(Weave.Aspect.MIGHT, Weave.of(affix("mighty")));
        assertEquals(Weave.Aspect.MIGHT, Weave.of(affix("elemental")));
        assertEquals(Weave.Aspect.WARD, Weave.of(affix("hale")));
        assertEquals(Weave.Aspect.WARD, Weave.of(affix("warded")));
        assertEquals(Weave.Aspect.FLOW, Weave.of(affix("of_flow")));
        assertEquals(Weave.Aspect.FLOW, Weave.of(affix("of_mending")));
        assertEquals(Weave.Aspect.RITE, Weave.of(affix("of_cinders")));
        assertEquals(Weave.Aspect.RITE, Weave.of(affix("of_thrift")));
        // Every aspect has one partner, one rival, one it lets be, and sings with itself.
        for (Weave.Aspect a : Weave.Aspect.values()) {
            int sing = 0, clash = 0;
            for (Weave.Aspect b : Weave.Aspect.values()) {
                assertEquals(Weave.link(a, b), Weave.link(b, a));
                if (Weave.link(a, b) > 0) sing++;
                if (Weave.link(a, b) < 0) clash++;
            }
            assertEquals(2, sing);
            assertEquals(1, clash);
        }
        List<Double> w = Weave.weave(List.of(Weave.Aspect.MIGHT, Weave.Aspect.RITE, Weave.Aspect.WARD));
        // might: rite +1, ward -1; rite: might +1, ward 0; ward: rite 0, might -1.
        assertEquals(0, w.get(0), 1e-9);
        assertEquals(Weave.LINK, w.get(1), 1e-9);
        assertEquals(-Weave.LINK, w.get(2), 1e-9);
        assertEquals(List.of(Weave.LINK, Weave.LINK), Weave.weave(List.of(Weave.Aspect.FLOW, Weave.Aspect.FLOW)), "two slots link once each");
        assertEquals(List.of(0.0), Weave.weave(List.of(Weave.Aspect.MIGHT)), "one slot has no neighbours");
        assertEquals(0.5 + 0.5 * 0.16, Weave.apply(0.5, 0.16), 1e-3);
        assertEquals(0.5 * 0.84, Weave.apply(0.5, -0.16), 1e-3);
    }

    @Test
    void overInscriptionAndTheWeaveMoveRolls() {
        ArtifactGenome g = GEN.generate(77, ArtifactGenerator.Request.of(Rarity.FABLED, ArtifactGenerator.Source.FORGE).quality(Quality.FINE))
                .orElseThrow();
        assertTrue(g.affixes().size() >= 2);
        List<Double> flat = List.of(0.5, 0.5, 0.5);
        ArtifactGenome plain = GEN.forge(g, List.of(), flat, 0);
        ArtifactGenome over = GEN.forge(g, List.of(), flat, List.of(), List.of(3, 3, 3), 0);
        ArtifactGenome sung = GEN.forge(g, List.of(), flat, List.of(0.16, 0.16, 0.16), List.of(), 0);
        ArtifactGenome clashed = GEN.forge(g, List.of(), flat, List.of(-0.16, -0.16, -0.16), List.of(), 0);
        for (int i = 0; i < plain.affixes().size(); i++) {
            List<Double> p = plain.affixes().get(i).rolls();
            for (int k = 0; k < p.size(); k++) {
                assertTrue(over.affixes().get(i).rolls().get(k) >= p.get(k), "a second chance never lowers a roll");
                assertTrue(sung.affixes().get(i).rolls().get(k) >= p.get(k));
                assertTrue(clashed.affixes().get(i).rolls().get(k) <= p.get(k));
            }
        }
        assertEquals(plain, GEN.forge(g, List.of(), flat, List.of(), List.of(), 0), "no weave, no overs: as before");
    }

    private static WorkState work(Rarity r) {
        WorkState w = new WorkState();
        w.rarity = r;
        w.tier = WorkshopTier.RESONANT;
        w.elements = List.of("fire", "earth");
        for (Stage st : Stage.values()) w.scores.put(st, 0.75);
        w.hardness = 0.7;
        return w;
    }

    @Test
    void brokenRunesFlawOnlyFabledAndMythicWork() {
        WorkState rare = work(Rarity.RARE);
        rare.broken = 2;
        assertEquals(0, Grading.grade(rare).flaws());
        WorkState fabled = work(Rarity.FABLED);
        fabled.broken = 1;
        assertEquals(1, Grading.grade(fabled).flaws());
        fabled.broken = 5;
        assertEquals(2, Grading.grade(fabled).flaws(), "two flaws at most");
        WorkState relic = work(Rarity.FABLED);
        relic.kind = com.jams.relicforge.core.workshop.JobKind.SHARDS;
        double base = Grading.grade(relic).potencyScale();
        relic.overs = new ArrayList<>(List.of(2, 0));
        assertEquals(base * (1 + 2 * Grading.OVER_POTENCY), Grading.grade(relic).potencyScale(), 1e-9, "over-inscribed relics are more potent");
    }

    @Test
    void flaresGiveWarningAndWhiteHeatCountsExtra() {
        HeatGame g = new HeatGame(1.0, 1.0, 3);
        int warned = 0, landed = 0;
        int prev = -1;
        for (int t = 0; t < HeatGame.DURATION; t++) {
            if (g.flareIn() == HeatGame.TELL) warned++;
            if (prev == 0 && g.flareIn() == -1) landed++;
            prev = g.flareIn();
            g.tick();
        }
        assertTrue(warned > 0, "a volatile fire flares");
        assertTrue(landed >= warned - 1, "each warning is followed by its flare");

        // A smith who holds the core does better than one who only holds the band.
        HeatGame core = steer(0), edge = steer(0.8);
        assertTrue(core.purity() > edge.purity(), core.purity() + " vs " + edge.purity());
        assertTrue(core.purity() > 0.9);
        StageReport r = core.report();
        assertEquals(core.purity(), r.score(), 1e-9);
        assertEquals("heat.band", r.lines().get(0).key());
    }

    /** Steers the needle to {@code offset} of the band's half above its centre. */
    private static HeatGame steer(double offset) {
        HeatGame g = new HeatGame(0.0, 1.0, 11);
        while (!g.done()) {
            double want = g.centreAt(g.ticks() + 3) + offset * g.half;
            if (g.temperature() < want - 0.01) g.pump();
            g.tick();
        }
        return g;
    }

    @Test
    void theAnvilWantsTheRightHammer() {
        AnvilGame g = new AnvilGame(1.0, 7);
        boolean sawHeavy = false;
        while (!g.done()) {
            for (int i = 0; i < 4000; i++) {
                if (Math.abs(g.marker() - g.mark()) < 0.01) break;
                g.advance(0.05);
            }
            sawHeavy |= g.heavy();
            AnvilGame.Hit h = g.strike(!g.heavy());
            if (g.struck() > 2) assertNotEquals(AnvilGame.Hit.PERFECT, h, "the wrong hammer is never perfect");
        }
        assertTrue(sawHeavy, "some marks call for the heavy hammer");
        assertTrue(g.form() < 0.8, "the wrong hammer every time costs a lot: " + g.form());
        assertTrue(g.report().lines().stream().anyMatch(l -> l.key().equals("anvil.wrong")));
    }

    @Test
    void altarRingsAreCoupled() {
        SynergyTable t = new SynergyTable().set("fire", "ice", -3).set("fire", "earth", 2);
        ResonanceGame g = new ResonanceGame(List.of("fire", "earth", "ice"), t, 1.0, 3);
        double earth = g.angle(1), ice = g.angle(2);
        g.turn(0, 10);
        assertEquals(ResonanceGame.COUPLING * 10, wrap(g.angle(1) - earth), 1e-9, "a partner is dragged along");
        assertEquals(-ResonanceGame.COUPLING * 10, wrap(g.angle(2) - ice), 1e-9, "a rival is pushed back");
        // In tune when lined up: the hum's pitch is its chord note.
        for (int pass = 0; pass < 20; pass++) for (int i = 0; i < 3; i++) g.turn(i, -g.angle(i));
        assertTrue(g.pitch(1) > g.pitch(0) && g.pitch(2) > g.pitch(1));
    }

    private static double wrap(double a) {
        a %= 360;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    @Test
    void theSealMustSet() {
        SealGame held = seal(SealGame.SET), tapped = seal(0), forgotten = seal(10 * SealGame.SET);
        assertTrue(held.score() > 0.9, "held while it sets: " + held.score());
        assertTrue(held.ticks() >= SealGame.leastTicks());
        assertTrue(tapped.score() < held.score() - 0.15, "lifted at once it smears: " + tapped.score());
        assertTrue(forgotten.score() < held.score() - 0.1, "held too long it cracks: " + forgotten.score());
        assertTrue(forgotten.held() <= 2 * SealGame.SET, "and lifts on its own");
        assertEquals("seal.set", held.report().lines().get(2).key());
    }

    private static SealGame seal(int hold) {
        SealGame s = new SealGame(1.0, 3);
        while (!s.poured()) {
            s.pour(s.wax() < SealGame.POUR_TARGET - 0.005);
            s.tick();
        }
        while (!s.setting()) {
            if (Math.abs(s.cursor() - SealGame.MARK) < s.pressHalf * 0.3) s.pressDown();
            else s.tick();
        }
        while (!s.done()) {
            if (s.held() >= hold) s.pressUp();
            else s.tick();
        }
        return s;
    }

    @Test
    void gradesFollowTheQualityBands() {
        double[] at = {Grading.PERFECT, Grading.MASTERWORK, Grading.FINE, Grading.PLAIN};
        String[] letters = {"S", "A", "B", "C", "D"};
        for (int i = 0; i < at.length; i++) {
            assertEquals(letters[i], StageReport.grade(at[i]));
            assertEquals(letters[i + 1], StageReport.grade(at[i] - 1e-6), "each band runs up to the next");
        }
        assertEquals("D", StageReport.grade(0));
    }
}
