package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.manifest.StandPanel;
import com.jams.relicforge.core.manifest.StandRules;
import com.jams.relicforge.core.manifest.StandState;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.ManifestRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Manifest cornerstone: its rite, its stat sheet and panel, its abilities and deeds, and its presses. */
class ManifestTest {
    private static RiteContext ctx(Rarity r, String element, String... extra) {
        List<String> comps = new ArrayList<>(List.of(ManifestRite.DELIVERY, "burst_damage"));
        comps.addAll(List.of(extra));
        return Rites.context(7, r, List.of("active"), List.of(element), Signature.Side.AFFLICTION, ManifestRite.DELIVERY, comps);
    }

    private static Rite compose(RiteContext c) {
        return new ManifestRite().compose(c, new SeededRandom(11), 1.75);
    }

    @Test
    void theDeliveryPerformsIt() {
        assertTrue(Rites.get(ManifestRite.ID).isPresent());
        assertTrue(Rites.castBound(ManifestRite.DELIVERY, ManifestRite.ID));
        RiteContext rare = ctx(Rarity.RARE, "force");
        assertEquals(ManifestRite.ID, Rites.pick(rare, new SeededRandom(1)).id());
        assertNull(Rites.pick(ctx(Rarity.UNCOMMON, "force"), new SeededRandom(1)), "it starts at Rare");
    }

    @Test
    void ranksAddTheAbilityThenTheDeed() {
        Rite rare = compose(ctx(Rarity.RARE, "fire"));
        assertEquals("", rare.str("ability", "x"));
        assertEquals("", rare.str("deed", "x"));
        Rite fabled = compose(ctx(Rarity.FABLED, "fire"));
        assertEquals("embers", fabled.str("ability", ""));
        assertEquals("", fabled.str("deed", "x"));
        Rite mythic = compose(ctx(Rarity.MYTHIC, "psychic"));
        assertEquals("time_skip", mythic.str("ability", ""));
        assertTrue(StandRules.DEEDS.stream().anyMatch(d -> d.id().equals(mythic.str("deed", ""))));
        assertTrue(mythic.integer("points", 0) > rare.integer("points", 0));
        // Alone it has the whole signature: more points.
        Rite alone = compose(ctx(Rarity.RARE, "fire").alone());
        assertEquals(rare.integer("points", 0) + StandRules.LONE_POINTS, alone.integer("points", 0));
        // The automatic modifier is read into the rite.
        assertTrue(compose(ctx(Rarity.RARE, "fire", "automatic")).flag("automatic"));
        assertFalse(rare.flag("automatic"));
    }

    @Test
    void stateRoundTripsAndClamps() {
        StandState s = new StandState(List.of(3, 5, 2, 1), 42, 17.5, false);
        assertEquals(s, StandState.decode(s.encode()));
        assertEquals(StandState.FRESH, StandState.decode("garbage;;"));
        assertEquals(StandState.FRESH, StandState.decode(""));
        assertEquals(StandRules.MAX_GRADE, new StandState(List.of(9, 1, 1, 1), 0, 0, false).grade(StandRules.POWER));
        assertEquals(StandRules.EVOLVED_GRADE, new StandState(List.of(9, 1, 1, 1), 0, 0, true).grade(StandRules.POWER));
        assertEquals(1, new StandState(List.of(0, -3, 1, 1), 0, 0, false).grade(StandRules.SPEED));
    }

    @Test
    void pointsComeFromRankLevelAndTraining() {
        Rite rite = compose(ctx(Rarity.RARE, "force"));
        int base = rite.integer("points", 0);
        assertEquals(base, StandRules.points(rite, 1, StandState.FRESH));
        assertEquals(base + 2, StandRules.points(rite, 2 * StandRules.LEVELS_PER_POINT, StandState.FRESH));
        assertEquals(base + 2, StandRules.points(rite, 1, StandState.FRESH.withKills(StandRules.TRAINING.get(1))));
        assertEquals(base + StandRules.EVOLVED_POINTS, StandRules.points(rite, 1, StandState.FRESH.evolve()));
        assertEquals(StandRules.TRAINING.get(0), StandRules.nextTraining(0));
        assertEquals(-1, StandRules.nextTraining(100000));
    }

    @Test
    void thePanelNeverSpendsAPointItHasNot() {
        Rite rite = compose(ctx(Rarity.MYTHIC, "fire"));
        int level = 30;
        StandState s = StandState.FRESH;
        // Click + on every stat until nothing is left; the sheet must stop exactly at its points.
        for (int i = 0; i < 100; i++) {
            for (String stat : StandRules.STATS) s = click(rite, level, s, StandPanel.RAISE + stat);
        }
        assertEquals(0, StandRules.free(rite, level, s));
        for (String stat : StandRules.STATS) assertTrue(s.grade(stat) <= StandRules.MAX_GRADE);
        // Lowering frees a point; reset frees them all.
        StandState lowered = click(rite, level, s, StandPanel.LOWER + StandRules.POWER);
        assertEquals(1, StandRules.free(rite, level, lowered));
        StandState reset = click(rite, level, s, StandPanel.RESET);
        assertEquals(0, reset.spent());
        // A sheet that no longer fits (the relic lost levels) is trimmed, never left overspent.
        StandState rich = s;
        assertTrue(StandRules.free(rite, 1, rich) < 0);
        assertEquals(0, StandRules.free(rite, 1, StandRules.fit(rite, 1, rich)));
        // Evolved, a stat can reach S.
        StandState evolved = StandState.FRESH.evolve();
        for (int i = 0; i < 10; i++) evolved = StandPanel.apply(rite, 60, evolved, new PanelAction(StandPanel.PAGE, StandPanel.RAISE + StandRules.POWER, ""));
        assertEquals(StandRules.EVOLVED_GRADE, evolved.grade(StandRules.POWER));
    }

    /** A click as the server takes it: refused unless the page offers it enabled, then applied. */
    private static StandState click(Rite rite, int level, StandState s, String widget) {
        Page page = StandPanel.page(rite, level, s, "Test");
        Panel panel = new Panel("relic:1", Txt.lit("Test"), 0xFFFFFF, List.of(page));
        PanelAction a = new PanelAction(StandPanel.PAGE, widget, "");
        if (a.check(panel) != null) return s;
        return StandPanel.apply(rite, level, s, a);
    }

    @Test
    void everyEnabledButtonDoesSomething() {
        Rite rite = compose(ctx(Rarity.FABLED, "ice"));
        StandState s = new StandState(List.of(2, 1, 3, 1), 12, 0, false);
        Page page = StandPanel.page(rite, 16, s, "Test");
        List<Widget> buttons = new ArrayList<>();
        collect(page.body(), buttons);
        assertFalse(buttons.isEmpty());
        for (Widget b : buttons) {
            if (!b.enabled()) continue;
            StandState after = StandPanel.apply(rite, 16, s, new PanelAction(StandPanel.PAGE, b.id(), ""));
            assertNotEquals(s, after, b.id());
        }
    }

    private static void collect(Widget w, List<Widget> out) {
        if (Widgets.BUTTON.equals(w.kind())) out.add(w);
        for (Widget c : w.children()) collect(c, out);
    }

    @Test
    void everyElementHasAnAbilityMadeOfRealEffects() {
        for (AxisEntry e : DefaultAxisPool.create().entries(AxisType.ELEMENT)) {
            StandRules.Ability a = StandRules.ability(e.id());
            assertNotEquals("heavy_blow", a.id(), "no ability for " + e.id());
        }
        List<StandRules.Ability> all = new ArrayList<>(StandRules.abilities());
        all.add(StandRules.ability("no_such_element"));
        for (StandRules.Ability a : all) {
            assertFalse(a.finisher().isEmpty() || a.absolute().isEmpty(), a.id());
            for (EffectSpec e : concat(a.finisher(), a.absolute())) known(e);
        }
    }

    private static void known(EffectSpec e) {
        assertTrue(Primitives.EFFECTS.contains(e.type()), e.type());
        for (EffectSpec c : e.children()) known(c);
    }

    private static List<EffectSpec> concat(List<EffectSpec> a, List<EffectSpec> b) {
        List<EffectSpec> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    @Test
    void gradesGrowEveryNumber() {
        for (int g = 1; g < StandRules.EVOLVED_GRADE; g++) {
            assertTrue(StandRules.blowPower(g + 1) > StandRules.blowPower(g));
            assertTrue(StandRules.blows(g + 1) > StandRules.blows(g));
            assertTrue(StandRules.blowGap(g + 1) <= StandRules.blowGap(g));
            assertTrue(StandRules.reach(g + 1, false) > StandRules.reach(g, false));
            assertTrue(StandRules.guard(g + 1) >= StandRules.guard(g));
            assertTrue(StandRules.feedback(g + 1) <= StandRules.feedback(g));
        }
        assertTrue(StandRules.reach(3, true) > StandRules.reach(3, false));
        assertEquals("E", StandRules.letter(1));
        assertEquals("A", StandRules.letter(StandRules.MAX_GRADE));
        assertEquals("S", StandRules.letter(StandRules.EVOLVED_GRADE));
    }

    @Test
    void everyPressIsReachable() {
        // Not out: cast calls it.
        assertEquals(StandRules.SUMMON, StandRules.castAction(false, true, false, true));
        assertNull(StandRules.sneakAction(false, false, true));
        // Out and steered: cast rushes, sends or calls back; sneak guards, then withdraws.
        assertEquals(StandRules.RUSH, StandRules.castAction(true, true, false, true));
        assertEquals(StandRules.SEND, StandRules.castAction(true, false, false, true));
        assertEquals(StandRules.CALL_BACK, StandRules.castAction(true, false, true, true));
        assertEquals(StandRules.GUARD, StandRules.sneakAction(true, false, true));
        assertEquals(StandRules.WITHDRAW, StandRules.sneakAction(true, true, true));
        // Automatic: cast only withdraws it.
        assertEquals(StandRules.WITHDRAW, StandRules.castAction(true, true, false, false));
        // Both presses are bound at once, above the relic's own secondary.
        var b = CastBindings.assign(List.of(
                CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST),
                CastBindings.Action.of(StandRules.RUSH, StandRules.PRIORITY, CastBindings.Input.CAST),
                CastBindings.Action.of(StandRules.GUARD, StandRules.PRIORITY, CastBindings.Input.SNEAK_CAST)));
        assertTrue(b.reachable(StandRules.RUSH) && b.reachable(StandRules.GUARD));
    }

    @Test
    void theEntriesBesideItAreInThePool() {
        var pool = DefaultAxisPool.create();
        assertTrue(pool.get(AxisType.DELIVERY, ManifestRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, "in_sync").isPresent());
        assertTrue(pool.get(AxisType.MOTIF, "remote").isPresent());
        AxisEntry auto = pool.get(AxisType.MODIFIER, "automatic").orElseThrow();
        assertEquals(java.util.Set.of("manifest"), auto.requiresAny(), "automatic only rolls on a Manifest relic");
    }

    @Test
    void everyLineHasWords() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        ManifestRite kind = new ManifestRite();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (String el : List.of("fire", "psychic", "void", "sound")) {
                Rite rite = compose(ctx(r, el, "automatic"));
                for (SignatureText.Line l : kind.explain(rite, "Test", 10)) {
                    assertTrue(lang.contains("\"" + l.key() + "\""), l.key());
                }
            }
        }
        for (StandRules.Ability a : StandRules.abilities()) {
            assertTrue(lang.contains("\"rite.relicforge.manifest.ability." + a.id() + "\""), a.id());
            assertTrue(lang.contains("\"manifest.relicforge.ability." + a.id() + "\""), a.id());
        }
        for (StandRules.Deed d : StandRules.DEEDS) {
            assertTrue(lang.contains("\"rite.relicforge.manifest.deed." + d.id() + "\""), d.id());
            assertTrue(lang.contains("\"panel.relicforge.manifest.deed." + d.id() + "\""), d.id());
        }
    }
}
