package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.gate.GateSpec;
import com.jams.relicforge.core.gate.GateTurn;
import com.jams.relicforge.core.gate.GatesPanel;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.WaygateRite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The rf118 waygate: tiers, motifs, cast bindings, the gates page and the turn through a gate. */
class WaygateTest {
    private static final PanelLayout.Sizer SIZER = (t, w) -> {
        int chars = Math.max(1, Txt.plain(t).length());
        return 10 * Math.max(1, (int) Math.ceil(chars * 6.0 / Math.max(6, w)));
    };

    private static final AxisPool POOL = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> motifs) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", List.of("haste"), motifs, List.of(), List.of("spatial"), List.of(),
                List.of(), "Test", List.of("active"), "", "");
    }

    private static Rite gate(Rarity r, Object... extra) {
        Object[] kv = new Object[6 + extra.length];
        System.arraycopy(new Object[] {"range", 30, "seconds", 25, "passage", WaygateRite.ALLIES}, 0, kv, 0, 6);
        System.arraycopy(extra, 0, kv, 6, extra.length);
        return Rite.of(WaygateRite.ID, Rite.CAST, kv);
    }

    private static List<GatesPanel.Point> points() {
        return List.of(
                new GatesPanel.Point("c0", "Home", "overworld", 0, 64, 0, 12, "c1", true),
                new GatesPanel.Point("c1", "", "overworld", 300, 70, -40, 290, "c0", true),
                new GatesPanel.Point("c2", "Fortress", "the_nether", 10, 40, 10, -1, "", false));
    }

    private static Panel panelOf(Page page) {
        return new Panel("relic:7", Txt.lit("Gate"), 0x66CCFF, List.of(page));
    }

    @Test
    void tiersGiveTheAskedForPowers() {
        // Old relics carry no checkpoints param: the rarity fills it in.
        GateSpec rare = GateSpec.of(gate(Rarity.RARE), Rarity.RARE);
        assertEquals(0, rare.checkpoints());
        assertFalse(rare.homeGates() || rare.network());
        GateSpec fabled = GateSpec.of(gate(Rarity.FABLED), Rarity.FABLED);
        assertEquals(1, fabled.checkpoints());
        assertTrue(fabled.homeGates());
        assertFalse(fabled.network());
        GateSpec mythic = GateSpec.of(gate(Rarity.MYTHIC), Rarity.MYTHIC);
        assertTrue(mythic.checkpoints() > 1 && mythic.network());
        // Composed relics carry it, and a lone Mythic rite keeps more.
        Set<Integer> mythicCounts = new TreeSet<>();
        for (long seed = 0; seed < 300; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                var g = relic(seed, r, "waygate", List.of());
                GateSpec s = GateSpec.of(g.signature().rite(), r);
                switch (r) {
                    case RARE -> assertEquals(0, s.checkpoints());
                    case FABLED -> assertEquals(1, s.checkpoints());
                    default -> {
                        assertTrue(s.network());
                        mythicCounts.add(s.checkpoints());
                    }
                }
                assertTrue(s.checkpoints() <= GateSpec.MAX_CHECKPOINTS);
            }
        }
        assertEquals(Set.of(GateSpec.CHECKPOINTS[2], GateSpec.CHECKPOINTS[2] + GateSpec.ALONE_CHECKPOINTS), mythicCounts);
    }

    @Test
    void motifsRollOnlyOnWaygatesAndTurnOnTheirParams() {
        for (String id : List.of(WaygateRite.SLINGSHOT, WaygateRite.FAR_SHORE, WaygateRite.WAYSTATION)) {
            AxisEntry e = POOL.require(AxisType.MOTIF, id);
            assertEquals(Set.of("rite:waygate"), e.requiresAny(), id);
        }
        assertEquals(Rarity.RARE, POOL.require(AxisType.MOTIF, WaygateRite.SLINGSHOT).minRarity());
        assertTrue(POOL.require(AxisType.MOTIF, WaygateRite.FAR_SHORE).minRarity().atLeast(Rarity.FABLED));
        // Each motif sets its param.
        for (String m : List.of(WaygateRite.SLINGSHOT, WaygateRite.FAR_SHORE, WaygateRite.WAYSTATION)) {
            GateSpec s = GateSpec.of(relic(3, Rarity.MYTHIC, "waygate", List.of(m)).signature().rite(), Rarity.MYTHIC);
            assertEquals(m.equals(WaygateRite.SLINGSHOT), s.fling() > 0, m);
            assertEquals(m.equals(WaygateRite.FAR_SHORE), s.far(), m);
            assertEquals(m.equals(WaygateRite.WAYSTATION), s.rest() > 0, m);
        }
        // Generated relics: only waygates roll them, and waygates do.
        RelicGenerator gen = new RelicGenerator(POOL);
        Set<String> ours = Set.of(WaygateRite.SLINGSHOT, WaygateRite.FAR_SHORE, WaygateRite.WAYSTATION);
        Set<String> seen = new TreeSet<>();
        int gates = 0;
        for (long seed = 0; seed < 20000 && gates < 300; seed++) {
            RelicGenome g = gen.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            boolean gate = g.delivery().equals("waygate");
            for (String m : g.motifs()) if (ours.contains(m)) assertTrue(gate, g.delivery() + " rolled " + m);
            if (!gate) continue;
            gates++;
            seen.addAll(g.motifs());
        }
        assertTrue(gates > 20, "waygates generated: " + gates);
        assertTrue(seen.containsAll(ours), seen.toString());
    }

    @Test
    void sneakCastGoesHomeOnlyWithACheckpoint() {
        var cast = CastBindings.Input.CAST;
        var sneak = CastBindings.Input.SNEAK_CAST;
        for (boolean home : List.of(false, true)) {
            for (boolean secondary : List.of(false, true)) {
                List<CastBindings.Action> acts = new ArrayList<>(WaygateRite.actions(home));
                if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, sneak));
                var b = CastBindings.assign(acts);
                assertEquals(WaygateRite.OPEN, b.idFor(cast));
                if (home) assertEquals(WaygateRite.HOME, b.idFor(sneak));
                else assertEquals(secondary ? CastBindings.SECONDARY : null, b.idFor(sneak), "no checkpoint: the secondary keeps sneak");
            }
        }
    }

    @Test
    void walkingThroughTurnsYouOutOfTheFarGate() {
        // South-facing gate to a west-facing one: walking south, you come out walking west.
        double deg = GateTurn.degrees(0, 1, -1, 0);
        double[] v = GateTurn.exit(0, 0, 0.3, deg, -1, 0, 0);
        assertEquals(-0.3, v[0], 1e-9);
        assertEquals(0, v[2], 1e-9);
        // Same facing: nothing turns.
        assertEquals(0, GateTurn.degrees(1, 0, 1, 0), 1e-9);
        // A fling throws you out at least its speed, upward, the way you were going.
        double[] f = GateTurn.exit(0, 0, 0.1, deg, -1, 0, GateSpec.FLING);
        assertTrue(f[0] <= -GateSpec.FLING + 1e-9 && f[1] > 0);
        double[] back = GateTurn.exit(0, 0, -0.2, deg, -1, 0, GateSpec.FLING);
        assertTrue(back[0] > 0, "walked in backwards, thrown back out");
        double[] c = GateTurn.clamp(3, -3, 0.5);
        assertArrayEquals(new double[] {0.5, -0.5}, c, 1e-9);
    }

    @Test
    void gatesPageOffersOnlyWhatTheTierAllows() {
        Map<String, String> view = new HashMap<>();
        GateSpec rare = GateSpec.of(gate(Rarity.RARE), Rarity.RARE);
        Panel p = panelOf(GatesPanel.page(rare, GatesPanel.Open.CLOSED, List.of(), "", null, view));
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.ADD, "").check(p), "a Rare relic keeps no checkpoint");
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.CLOSE, "").check(p), "nothing to close");
        p = panelOf(GatesPanel.page(rare, new GatesPanel.Open(GatesPanel.LINKED, 12), List.of(), "", null, view));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.CLOSE, "").check(p));

        GateSpec fabled = GateSpec.of(gate(Rarity.FABLED), Rarity.FABLED);
        p = panelOf(GatesPanel.page(fabled, GatesPanel.Open.CLOSED, List.of(), "", null, view));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.ADD, "").check(p));
        assertEquals(new GatesPanel.Change(GatesPanel.ADD, "", ""),
                GatesPanel.apply(List.of(), "", new PanelAction(GatesPanel.PAGE, GatesPanel.ADD, ""), view));
        p = panelOf(GatesPanel.page(fabled, GatesPanel.Open.CLOSED, List.of(), "", "panel.relicforge.gates.not_here", view));
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.ADD, "").check(p), "can't set one here");
        List<GatesPanel.Point> one = List.of(points().get(0));
        p = panelOf(GatesPanel.page(fabled, GatesPanel.Open.CLOSED, one, "c0", null, view));
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.ADD, "").check(p), "a Fabled relic keeps one");
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "none").check(p), "no portals below Mythic");
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.OPEN, "").check(p));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.MOVE, "").check(p));

        GateSpec mythic = GateSpec.of(gate(Rarity.MYTHIC), Rarity.MYTHIC);
        view.put(GatesPanel.POINT, "c0");
        p = panelOf(GatesPanel.page(mythic, GatesPanel.Open.CLOSED, points(), "c0", null, view));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "none").check(p));
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "c2").check(p), "the Nether needs far shore");
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "c0").check(p), "not to itself");
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.HOME, "").check(p), "already home");
        assertEquals(new GatesPanel.Change(GatesPanel.TARGET, "c0", ""),
                GatesPanel.apply(points(), "c0", new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "none"), view));
        assertNull(GatesPanel.apply(points(), "c0", new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "c1"), view), "already leads there");
        GateSpec far = GateSpec.of(gate(Rarity.MYTHIC, "far", 1), Rarity.MYTHIC);
        p = panelOf(GatesPanel.page(far, GatesPanel.Open.CLOSED, points(), "c0", null, view));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.TARGET, "c2").check(p));
        // The Nether checkpoint from the overworld: no gate home without far shore.
        view.put(GatesPanel.POINT, "c2");
        p = panelOf(GatesPanel.page(mythic, GatesPanel.Open.CLOSED, points(), "c0", null, view));
        assertNotNull(new PanelAction(GatesPanel.PAGE, GatesPanel.OPEN, "").check(p));
        assertNull(new PanelAction(GatesPanel.PAGE, GatesPanel.HOME, "").check(p));
        assertEquals(new GatesPanel.Change(GatesPanel.HOME, "c2", ""),
                GatesPanel.apply(points(), "c0", new PanelAction(GatesPanel.PAGE, GatesPanel.HOME, ""), view));
        assertEquals(new GatesPanel.Change(GatesPanel.NAME, "c2", "Hell Gate"),
                GatesPanel.apply(points(), "c0", new PanelAction(GatesPanel.PAGE, GatesPanel.NAME, " Hell   Gate "), view));
        // A home that's gone falls back to the first.
        assertEquals("c0", GatesPanel.home(points(), "c9").key());
    }

    private static List<Page> pages() {
        List<Page> out = new ArrayList<>();
        Map<String, String> view = new HashMap<>();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            GateSpec s = GateSpec.of(gate(r, "far", 1), r);
            for (GatesPanel.Open o : List.of(GatesPanel.Open.CLOSED, new GatesPanel.Open(GatesPanel.WAITING, 20),
                    new GatesPanel.Open(GatesPanel.LINKED, 5), new GatesPanel.Open(GatesPanel.HOMEWARD, 9))) {
                out.add(GatesPanel.page(s, o, List.of(), "", null, view));
                out.add(GatesPanel.page(s, o, List.of(), "", "panel.relicforge.gates.on_foot", view));
            }
            out.add(GatesPanel.page(s, GatesPanel.Open.CLOSED, List.of(points().get(0)), "c0", null, view));
            out.add(GatesPanel.page(s, GatesPanel.Open.CLOSED, points(), "c1", "panel.relicforge.gates.not_here", Map.of(GatesPanel.POINT, "c2")));
        }
        return out;
    }

    @Test
    void gatesPageLaysOutAndIsTranslated() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        for (Page page : pages()) {
            for (int width : new int[] {200, 352}) {
                List<PanelLayout.Placed> placed = PanelLayout.layout(page.body(), 10, 20, width, SIZER);
                PanelLayout.Placed root = placed.get(0);
                for (PanelLayout.Placed q : placed) {
                    assertTrue(q.x() >= root.x() && q.x() + q.w() <= root.x() + root.w(), q.widget().kind() + " spills sideways");
                    assertTrue(q.y() >= root.y() && q.y() + q.h() <= root.y() + root.h(), q.widget().kind() + " spills down");
                }
            }
            // Every action the page offers passes its own check.
            Panel panel = panelOf(page);
            for (Widget w : page.body().flatten()) {
                if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
                if (w.kind().equals(Widgets.BUTTON)) assertNull(new PanelAction(page.id(), w.id(), "").check(panel));
            }
            assertEquals(page.toMap().toString(), Page.fromMap(page.toMap()).toMap().toString());
            collect(page.toMap(), keys);
        }
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
        for (String m : List.of(WaygateRite.SLINGSHOT, WaygateRite.FAR_SHORE, WaygateRite.WAYSTATION)) {
            assertTrue(lang.contains("\"relicforge.motif." + m + "\""), m);
        }
    }

    private static void collect(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collect(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collect(v, out);
        }
    }
}
