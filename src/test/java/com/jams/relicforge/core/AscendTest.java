package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.leaf.ascend.AscendNode;
import com.jams.relicforge.core.leaf.ascend.AscendTree;
import com.jams.relicforge.core.leaf.ascend.AscendTrees;
import com.jams.relicforge.core.leaf.ascend.Ascends;
import com.jams.relicforge.core.leaf.ascend.Vows;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf's Ascendancies (the Illumination, step 5): tree shape, Marks, trials, and what taken places give. */
class AscendTest {
    private static final AscendTree BLOOD = AscendTrees.tree(Path.BLOODCASTER);

    @Test
    void everyTreeIsThreeRootsAndThreeBranchesOfFive() throws Exception {
        Set<String> lang = new HashSet<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:").matcher(Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json")));
        while (m.find()) lang.add(m.group(1));
        Set<String> ids = new HashSet<>();
        assertFalse(AscendTrees.all().isEmpty());
        for (AscendTree t : AscendTrees.all()) {
            assertEquals(AscendTree.ROOTS, t.roots().size(), t.path().id());
            assertEquals(AscendTree.BRANCHES, t.branches().size());
            assertEquals(AscendTree.TRIALS, t.trials().size());
            for (int b = 0; b < AscendTree.BRANCHES; b++) {
                List<AscendNode> br = t.branch(b);
                assertEquals(AscendTree.BRANCH, br.size());
                assertTrue(br.get(AscendTree.BRANCH - 1).capstone());
                assertTrue(lang.contains("ascend.relicforge.branch." + t.branches().get(b)), t.branches().get(b));
            }
            for (AscendNode n : t.nodes()) {
                assertTrue(ids.add(n.id()), "two places named " + n.id());
                assertTrue(lang.contains("ascend.relicforge.node." + n.id()), n.id());
                assertTrue(lang.contains("ascend.relicforge.node." + n.id() + ".desc"), n.id());
            }
            for (AscendTree.Trial tr : t.trials()) {
                assertTrue(ids.add(tr.id()), "two trials named " + tr.id());
                assertTrue(tr.goal() >= 1);
                assertTrue(lang.contains("ascend.relicforge.trial." + tr.id()), tr.id());
            }
        }
    }

    /** Every rule place (no stats, no proc) and every trial is named somewhere in the game's code, so none is a dud. */
    @Test
    void everyRuleAndTrialIsWired() throws Exception {
        StringBuilder code = new StringBuilder();
        try (var files = Files.walk(java.nio.file.Path.of("src/main/java/com/jams/relicforge"))) {
            for (var f : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String t = Files.readString(f);
                if (t.contains("AscendService") || t.contains("AscendKit") || t.contains(".ascend().has(") || t.contains("public final class Ascends ")) code.append(t);
            }
        }
        String all = code.toString();
        Set<String> missing = new java.util.TreeSet<>();
        for (AscendTree t : AscendTrees.all()) {
            for (AscendNode n : t.nodes())
                if (n.stats().isEmpty() && n.proc() == MarginContent.Proc.NONE && !all.contains("\"" + n.id() + "\"")) missing.add(n.id());
            for (AscendTree.Trial tr : t.trials()) if (!all.contains("\"" + tr.id() + "\"")) missing.add(tr.id());
        }
        assertTrue(missing.isEmpty(), "not wired: " + missing);
    }

    @Test
    void trialsPayMarksAndMarksGildRootsThenBranchesInOrder() {
        AscendBook b = new AscendBook();
        assertEquals(Ascends.Result.NO_MARKS, Ascends.take(BLOOD, b, "vein_tap"));
        assertEquals(Ascends.Result.NOT_JOINED, Ascends.take(BLOOD, b, "open_wound"));
        assertFalse(Ascends.advance(BLOOD, b, "blood_casts", 199));
        assertEquals(199, b.progress("blood_casts"));
        assertTrue(Ascends.advance(BLOOD, b, "blood_casts", 5));
        assertFalse(Ascends.advance(BLOOD, b, "blood_casts", 5)); // cleared once
        assertFalse(Ascends.advance(BLOOD, b, "unknown_trial", 5));
        assertEquals(2, Ascends.marks(b));
        assertEquals(Ascends.Result.NOT_JOINED, Ascends.take(BLOOD, b, "open_wound"));
        assertEquals(Ascends.Result.OK, Ascends.take(BLOOD, b, "thin_blood"));
        assertEquals(Ascends.Result.ALREADY, Ascends.take(BLOOD, b, "thin_blood"));
        assertEquals(Ascends.Result.NOT_JOINED, Ascends.take(BLOOD, b, "clotted_spear"));
        assertEquals(Ascends.Result.OK, Ascends.take(BLOOD, b, "open_wound"));
        assertEquals(Ascends.Result.NO_MARKS, Ascends.take(BLOOD, b, "clotted_spear"));
        assertEquals(0, Ascends.marks(b));
        assertEquals(1.0, Ascends.worn(BLOOD, b, BLOOD.trial("blood_casts")));
        assertEquals(0.0, Ascends.worn(BLOOD, b, BLOOD.trial("blood_keeper")));
    }

    @Test
    void aRunFillsUnderHalfItsTree() {
        assertTrue(AscendTree.TRIALS * Ascends.MARKS_PER_TRIAL < BLOOD.nodes().size() / 2.0 + 1);
    }

    @Test
    void aPageTurnStartsItOverButRemembersCrowns() {
        LeafBook leaf = new LeafBook();
        leaf.turn(Path.BLOODCASTER, null, 0, 1);
        AscendBook b = leaf.ascend();
        for (AscendTree.Trial t : BLOOD.trials()) Ascends.advance(BLOOD, b, t.id(), t.goal());
        assertEquals(8, Ascends.marks(b));
        for (String id : List.of("vein_tap", "scab", "thick_blood", "transfusion", "second_pulse", "clot")) assertEquals(Ascends.Result.OK, Ascends.take(BLOOD, b, id));
        assertEquals(Set.of("clot"), b.capstones());
        leaf.turn(Path.BLOODCASTER, null, 0, 2);
        assertTrue(b.taken().isEmpty());
        assertTrue(b.done().isEmpty());
        assertEquals(0, Ascends.marks(b));
        assertEquals(Set.of("clot"), b.capstones());
        LeafBook copy = new LeafBook();
        copy.copyFrom(leaf);
        assertEquals(Set.of("clot"), copy.ascend().capstones());
    }

    @Test
    void takenPlacesGiveStatsAndHoldWhenTheyShould() {
        AscendBook b = new AscendBook();
        b.restore(List.of("sanguine_crown", "transfusion", "vein_tap"), Map.of(), Set.of("blood_casts", "blood_keeper"), Set.of());
        assertTrue(Ascends.steady(BLOOD, b).isEmpty(), "Sanguine Crown only holds near full health");
        List<MarginContent.Gloss> when = Ascends.conditional(BLOOD, b);
        assertEquals(2, when.size());
        Map<String, Double> high = com.jams.relicforge.core.leaf.margin.Margins.whenStats(when, Set.of(MarginContent.Cond.HIGH_HEALTH), Set.of());
        assertEquals(0.15, high.get(Stats.ELEMENT_POWER), 1e-9);
        assertTrue(com.jams.relicforge.core.leaf.margin.Margins.whenStats(when, Set.of(), Set.of()).isEmpty());
        assertEquals(4, com.jams.relicforge.core.leaf.margin.Margins.proc(when, MarginContent.Proc.OVERHEAL_ABSORB), 1e-9);
    }

    @Test
    void savedProgressNeverHoldsAClearedTrial() {
        AscendBook b = new AscendBook();
        b.restore(List.of(), Map.of("blood_casts", 50, "blood_keeper", 0), Set.of("blood_casts"), Set.of());
        assertTrue(b.progress().isEmpty());
        assertTrue(b.cleared("blood_casts"));
    }

    @Test
    void unboundBorrowsKeptCrownsThatWorkOnAnyPage() {
        AscendTree unbound = AscendTrees.tree(Path.UNBOUND);
        AscendBook b = new AscendBook();
        b.restore(List.of("plain_hand", "worn_paths", "old_habits", "well_read", "borrowed_crown"), Map.of(),
                Set.of("unbound_head", "unbound_boss", "unbound_elites"), Set.of("clot", "red_tithe", "living_steel"));
        assertEquals(1, Ascends.borrowSlots(b));
        assertEquals(Set.of("clot", "living_steel"), new HashSet<>(Ascends.borrowable(b)), "Red Tithe needs a Bloodcaster's pool");
        assertEquals(Ascends.Result.UNKNOWN, Ascends.borrow(unbound, b, "red_tithe"));
        assertEquals(Ascends.Result.UNKNOWN, Ascends.borrow(BLOOD, b, "clot"), "only an Unbound run borrows");
        assertEquals(Ascends.Result.OK, Ascends.borrow(unbound, b, "clot"));
        assertEquals(Ascends.Result.NO_MARKS, Ascends.borrow(unbound, b, "living_steel"), "one slot");
        assertEquals(List.of("clot"), Ascends.borrowing(b));
        assertEquals(Ascends.Result.OK, Ascends.borrow(unbound, b, "clot"));
        assertTrue(Ascends.borrowing(b).isEmpty(), "a second press gives it back");
        assertEquals(Ascends.Result.OK, Ascends.borrow(unbound, b, "living_steel"));
        AscendBook copy = new AscendBook();
        copy.copyFrom(b);
        assertEquals(List.of("living_steel"), Ascends.borrowing(copy));
        b.newRun();
        assertTrue(b.borrowed().isEmpty(), "borrowing is for the run");
        for (String c : Ascends.BORROWABLE) assertNotNull(AscendTrees.holding(c), c);
        for (String c : Ascends.BORROWABLE) assertTrue(AscendTrees.holding(c).node(c).capstone(), c);
    }

    @Test
    void unwrittenHoldsOneMoreRubricAndEveryPageLendsAnEcho() {
        LeafBook leaf = new LeafBook();
        leaf.turn(Path.UNBOUND, null, 0, 1);
        int cap = com.jams.relicforge.core.leaf.margin.Margins.keystones(leaf.margin(), 1);
        leaf.ascend().restore(List.of("plain_hand", "plain_strokes", "even_tempo", "measured", "full_margin", "unwritten", "lesson_learned", "crib_sheet"),
                Map.of(), Set.of(), Set.of(), Map.of(), List.of(), "light_step");
        assertEquals(cap + 1, com.jams.relicforge.core.leaf.margin.Margins.keystones(leaf.margin(), 1));
        assertFalse(leaf.has(com.jams.relicforge.core.leaf.Echo.LIGHT_STEP), "lent only with Every Page");
        leaf.ascend().restore(List.of("plain_hand", "every_page"), Map.of(), Set.of(), Set.of(), Map.of(), List.of(), "light_step");
        assertTrue(leaf.has(com.jams.relicforge.core.leaf.Echo.LIGHT_STEP));
        assertEquals(cap, com.jams.relicforge.core.leaf.margin.Margins.keystones(leaf.margin(), 1));
        leaf.turn(Path.BLOODCASTER, null, 0, 2);
        assertFalse(leaf.has(com.jams.relicforge.core.leaf.Echo.LIGHT_STEP));
    }

    @Test
    void vowsKeepStackAndABrokenOneBarsTheNextDay() {
        AscendBook b = new AscendBook();
        java.util.UUID me = new java.util.UUID(7, 11);
        assertNull(Vows.sworn(b));
        assertEquals(Vows.Swear.OK, Vows.swear(b, me, 10));
        Vows.Kind k = Vows.sworn(b);
        assertEquals(Vows.today(me, 10), k);
        assertEquals(Vows.Swear.ALREADY, Vows.swear(b, me, 10));
        Vows.keep(b, 10);
        assertTrue(Vows.kept(b));
        assertEquals(1, Vows.stacks(b));
        Vows.clearVow(b);
        assertEquals(Vows.Swear.OK, Vows.swear(b, me, 11));
        assertEquals(2, Vows.keep(b, 10), "two days running");
        Vows.clearVow(b);
        assertEquals(Vows.Swear.OK, Vows.swear(b, me, 12));
        Vows.breakVow(b, true);
        assertNull(Vows.sworn(b));
        assertEquals(2, Vows.stacks(b), "a broken vow keeps what was kept");
        assertEquals(Vows.Swear.BARRED, Vows.swear(b, me, 13));
        assertEquals(Vows.Swear.OK, Vows.swear(b, me, 14));
        Vows.Kind hunt = Vows.Kind.HUNT;
        Vows.clearVow(b);
        // A vow to do something keeps the moment it's done; only the vow sworn moves.
        for (long d = 20; d < 80; d++) {
            Vows.clearVow(b);
            Vows.swear(b, me, d);
            if (Vows.sworn(b) != hunt) continue;
            assertFalse(Vows.advance(b, Vows.Kind.ELITES, 99));
            assertFalse(Vows.advance(b, hunt, hunt.goal - 1));
            assertTrue(Vows.advance(b, hunt, 1));
            return;
        }
        fail("no day in sixty asked for a hunt");
    }

    @Test
    void aBondGoesWithThePageButSurvivesACopy() {
        AscendBook b = new AscendBook();
        b.bond("x");
        AscendBook c = new AscendBook();
        c.copyFrom(b);
        assertEquals("x", c.bond());
        b.newRun();
        assertEquals("", b.bond());
    }
}
